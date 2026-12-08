package io.github.rlagnlfo1004.requestlogging.outbound;

import io.github.rlagnlfo1004.requestlogging.web.Logfmt;
import java.io.IOException;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

/**
 * 다른 서버나 외부 API 를 호출할 때마다 호출한 쪽에 http_client 한 줄을 남긴다.
 *
 * 접근 로그(http_request)는 들어온 요청 전체의 시간만 알려 준다. 이 줄이 있어야 그 시간 중 어느 호출이 느렸는지,
 * 어느 호출이 실패했는지를 호출한 쪽 로그만으로 알 수 있다. 상대가 이 스타터를 쓰지 않는 외부 API 여도 남는다.
 *
 * 1. uri 에는 경로만 남긴다. 쿼리 문자열에는 API 키나 토큰이 들어가는 경우가 있어서 남기지 않는다.
 * 2. dur_ms 는 응답 헤더를 받을 때까지의 시간이다. 응답 바디를 읽는 시간은 포함하지 않는다.
 * 3. 응답이 5xx 이거나, 기준 시간을 넘었거나, 연결 실패·타임아웃으로 예외가 나면 WARN 으로 남긴다.
 */
public class OutboundLogInterceptor implements ClientHttpRequestInterceptor {

    /** 나가는 호출 로그 전용 로거 이름. 서비스는 이 이름으로 레벨을 따로 조절할 수 있다. */
    public static final String CLIENT_LOGGER = "io.github.rlagnlfo1004.requestlogging.client";

    private static final Logger log = LoggerFactory.getLogger(CLIENT_LOGGER);
    private static final Logger internal = LoggerFactory.getLogger(OutboundLogInterceptor.class);

    private final long slowThresholdMs;

    public OutboundLogInterceptor(Duration slowThreshold) {
        this.slowThresholdMs = slowThreshold.toMillis();
    }

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
            throws IOException {
        long startedAt = System.nanoTime();
        ClientHttpResponse response;
        try {
            response = execution.execute(request, body);
        } catch (IOException | RuntimeException e) {
            logSafely(request, null, startedAt, e);
            throw e;
        }
        logSafely(request, response, startedAt, null);
        return response;
    }

    /** 로그를 만들다 실패해도 호출 결과는 그대로 돌려줘야 한다. 로깅 때문에 호출이 실패하지 않게 예외를 삼킨다. */
    private void logSafely(HttpRequest request, ClientHttpResponse response, long startedAt, Exception failure) {
        try {
            long durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);
            int status = response == null ? 0 : response.getStatusCode().value();
            Map<String, Object> fields = new LinkedHashMap<>();
            fields.put("method", request.getMethod().name());
            fields.put("host", request.getURI().getHost() == null ? "-" : request.getURI().getHost());
            fields.put("uri", request.getURI().getRawPath());
            fields.put("status", response == null ? "-" : status);
            fields.put("dur_ms", durationMs);
            if (failure != null) {
                fields.put("error", failure.getClass().getSimpleName());
            }
            String line = Logfmt.line("http_client", fields);
            if (failure != null || status >= 500 || durationMs >= slowThresholdMs) {
                log.warn(line);
            } else {
                log.info(line);
            }
        } catch (IOException | RuntimeException e) {
            internal.warn("나가는 호출 로그를 남기지 못했습니다 error={}", e.toString());
        }
    }
}
