package io.github.rlagnlfo1004.requestlogging.web;

import io.github.rlagnlfo1004.requestlogging.RequestLoggingProperties;
import io.github.rlagnlfo1004.requestlogging.body.BoundedCachingRequestWrapper;
import io.github.rlagnlfo1004.requestlogging.body.BoundedCachingResponseWrapper;
import io.github.rlagnlfo1004.requestlogging.masking.SensitiveDataMasker;
import io.github.rlagnlfo1004.requestlogging.trace.TraceIdResolver;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 요청 하나의 시작과 끝을 맡는 필터다.
 *
 * 1. 요청 ID 를 정해 MDC 와 응답 헤더에 넣는다. 이후 이 스레드의 모든 로그 줄에 요청 ID 가 붙는다.
 * 2. 요청이 끝나면 finally 에서 http_request 한 줄을 남긴다. 예외가 나도 남는다.
 * 3. 바디 로그를 켜면 요청·응답 바디를 상한까지 복사해 두었다가 마스킹한 뒤 http_body 한 줄로 남긴다.
 * 4. 마지막에 MDC 를 비운다. 톰캣은 스레드를 재사용하므로, 비우지 않으면 다음 요청에 이전 요청 ID 가 남는다.
 *
 * OncePerRequestFilter 를 쓰는 이유: 예외가 나서 /error 로 다시 디스패치되면 일반 Filter 는 한 번 더 실행되어
 * 요청 ID 가 바뀌고 접근 로그가 두 줄 남는다. OncePerRequestFilter 는 같은 요청에서 한 번만 실행된다.
 */
public class RequestLoggingFilter extends OncePerRequestFilter {

    /** 접근 로그 전용 로거 이름. 서비스는 이 이름으로 레벨을 따로 조절할 수 있다. */
    public static final String ACCESS_LOGGER = "io.github.rlagnlfo1004.requestlogging.access";

    private static final Logger log = LoggerFactory.getLogger(ACCESS_LOGGER);
    private static final Logger internal = LoggerFactory.getLogger(RequestLoggingFilter.class);
    private static final String BEST_MATCHING_PATTERN =
            "org.springframework.web.servlet.HandlerMapping.bestMatchingPattern";

    private final RequestLoggingProperties properties;
    private final TraceIdResolver traceIdResolver;
    private final SensitiveDataMasker masker;
    private final List<AccessLogFieldContributor> contributors;

    public RequestLoggingFilter(RequestLoggingProperties properties, TraceIdResolver traceIdResolver,
            SensitiveDataMasker masker, List<AccessLogFieldContributor> contributors) {
        this.properties = properties;
        this.traceIdResolver = traceIdResolver;
        this.masker = masker;
        this.contributors = List.copyOf(contributors);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        for (String prefix : properties.getAccessLog().getExcludePrefixes()) {
            if (path.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long startedAt = System.nanoTime();
        RequestLoggingProperties.TraceId trace = properties.getTraceId();
        String traceId = traceIdResolver.resolve(request.getHeader(trace.getHeader()));
        MDC.put(trace.getMdcKey(), traceId);
        // 응답이 커밋된 뒤에 붙인 헤더는 버려진다. 체인에 들어가기 전에 넣는다.
        response.setHeader(trace.getHeader(), traceId);

        boolean captureBody = properties.getBody().isEnabled();
        int limit = (int) properties.getBody().getMaxSize().toBytes();
        HttpServletRequest req = captureBody ? new BoundedCachingRequestWrapper(request, limit) : request;
        HttpServletResponse res = captureBody ? new BoundedCachingResponseWrapper(response, limit) : response;
        Throwable failure = null;
        try {
            chain.doFilter(req, res);
        } catch (IOException | ServletException | RuntimeException | Error e) {
            failure = e;
            throw e;
        } finally {
            if (res instanceof BoundedCachingResponseWrapper wrapper) {
                wrapper.flushWriter();
            }
            logSafely(req, res, startedAt, failure);
            // 이 필터가 가장 바깥에 있으므로, 안쪽 필터가 넣은 값(회원 번호 등)까지 함께 비운다.
            MDC.clear();
        }
    }

    /** 로그를 만들다 실패해도 응답은 이미 나갔거나 나가는 중이다. 로깅 때문에 요청이 실패하지 않게 예외를 삼킨다. */
    private void logSafely(HttpServletRequest request, HttpServletResponse response, long startedAt,
            Throwable failure) {
        try {
            if (properties.getAccessLog().isEnabled()) {
                writeAccessLog(request, response, startedAt, failure);
            }
            if (request instanceof BoundedCachingRequestWrapper req
                    && response instanceof BoundedCachingResponseWrapper res) {
                writeBodyLog(req, res);
            }
        } catch (RuntimeException e) {
            internal.warn("요청 로그를 남기지 못했습니다 error={}", e.toString());
        }
    }

    private void writeAccessLog(HttpServletRequest request, HttpServletResponse response, long startedAt,
            Throwable failure) {
        long durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);
        int status = status(response, failure);
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("method", request.getMethod());
        fields.put("uri", request.getRequestURI());
        fields.put("route", route(request));
        fields.put("status", status);
        fields.put("dur_ms", durationMs);
        if (failure != null) {
            fields.put("error", failure.getClass().getSimpleName());
        }
        for (AccessLogFieldContributor contributor : contributors) {
            contributor.contribute(request, response, fields);
        }
        String line = Logfmt.line("http_request", fields);
        boolean slow = durationMs >= properties.getAccessLog().getSlowThreshold().toMillis();
        if (status >= 500 || slow) {
            log.warn(line);
        } else {
            log.info(line);
        }
    }

    private void writeBodyLog(BoundedCachingRequestWrapper request, BoundedCachingResponseWrapper response) {
        Map<String, Object> fields = new LinkedHashMap<>();
        String query = request.getQueryString();
        if (query != null) {
            fields.put("query", masker.mask(query));
        }
        if (loggable(request.getContentType())) {
            fields.put("req", body(request.capturedBody(), request.truncated(), request.totalBytes()));
        }
        if (loggable(response.getContentType())) {
            fields.put("res", body(response.capturedBody(), response.truncated(), response.totalBytes()));
        }
        if (!fields.isEmpty()) {
            log.info(Logfmt.line("http_body", fields));
        }
    }

    /**
     * 처리되지 않은 예외가 필터 밖으로 나가면, 컨테이너는 필터가 끝난 뒤에야 500 을 정한다. 그래서 finally 시점의 상태 코드는
     * 아직 200 이다. 예외가 있었고 아직 오류 상태가 아니면 500 으로 기록한다.
     */
    private static int status(HttpServletResponse response, Throwable failure) {
        int status = response.getStatus();
        return failure != null && status < 400 ? 500 : status;
    }

    private String body(String captured, boolean truncated, long totalBytes) {
        String masked = masker.mask(captured);
        return truncated ? masked + "...(" + totalBytes + "B)" : masked;
    }

    private boolean loggable(String contentType) {
        if (contentType == null) {
            return false;
        }
        for (String allowed : properties.getBody().getContentTypes()) {
            if (contentType.startsWith(allowed)) {
                return true;
            }
        }
        return false;
    }

    /** 핸들러 매핑이 고른 경로 템플릿(/members/{id}). 매핑 전에 끝난 요청(404, 인증 실패)은 "-" 이다. */
    private static String route(HttpServletRequest request) {
        Object pattern = request.getAttribute(BEST_MATCHING_PATTERN);
        return pattern == null ? "-" : pattern.toString();
    }
}
