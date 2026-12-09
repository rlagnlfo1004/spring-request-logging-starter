package io.github.rlagnlfo1004.requestlogging.outbound;

import java.io.IOException;
import java.util.List;
import org.slf4j.MDC;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

/**
 * 다른 서버로 나가는 요청에 지금 요청의 ID 를 헤더로 실어 보낸다.
 *
 * 받는 서버도 이 스타터를 쓰면 같은 ID 를 이어받으므로, 두 서버의 로그를 ID 하나로 검색할 수 있다. 호스트 목록을 정하면 그
 * 호스트에만 붙인다. 결제사나 구글 같은 외부 API 에 내부 ID 를 보내지 않기 위해서다.
 */
public class TraceIdPropagationInterceptor implements ClientHttpRequestInterceptor {

    private final String header;
    private final String mdcKey;
    private final List<String> hosts;

    public TraceIdPropagationInterceptor(String header, String mdcKey, List<String> hosts) {
        this.header = header;
        this.mdcKey = mdcKey;
        this.hosts = List.copyOf(hosts);
    }

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
            throws IOException {
        String traceId = MDC.get(mdcKey);
        // containsHeader 는 Spring Framework 7(Boot 4)에만 있다. Boot 3 에서도 돌아야 하므로 양쪽에 있는 getFirst 로 확인한다.
        if (traceId != null && allowed(request.getURI().getHost()) && request.getHeaders().getFirst(header) == null) {
            request.getHeaders().set(header, traceId);
        }
        return execution.execute(request, body);
    }

    private boolean allowed(String host) {
        return hosts.isEmpty() || (host != null && hosts.contains(host));
    }
}
