package io.github.rlagnlfo1004.requestlogging;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

@ConfigurationProperties(prefix = "platform.request-logging")
public class RequestLoggingProperties {

    /** 이 스타터의 자동 설정을 켤지 정한다. */
    private boolean enabled = true;

    private final TraceId traceId = new TraceId();
    private final AccessLog accessLog = new AccessLog();
    private final Body body = new Body();
    private final Masking masking = new Masking();
    private final Propagation propagation = new Propagation();
    private final OutboundLog outboundLog = new OutboundLog();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public TraceId getTraceId() {
        return traceId;
    }

    public AccessLog getAccessLog() {
        return accessLog;
    }

    public Body getBody() {
        return body;
    }

    public Masking getMasking() {
        return masking;
    }

    public Propagation getPropagation() {
        return propagation;
    }

    public OutboundLog getOutboundLog() {
        return outboundLog;
    }

    public static class TraceId {

        /** RFC 9110 의 token: HTTP 헤더 이름에 쓸 수 있는 문자. */
        private static final Pattern HEADER_NAME = Pattern.compile("[!#$%&'*+.^_`|~0-9A-Za-z-]+");

        /** 요청 ID 를 주고받는 HTTP 헤더. */
        private String header = "X-Correlation-Id";

        /** 요청 ID 를 담는 MDC 키. logback 패턴에서 %X{traceId} 로 꺼낸다. */
        private String mdcKey = "traceId";

        /** 새로 만드는 요청 ID 의 길이(UUID 앞부분). */
        private int length = 8;

        public String getHeader() {
            return header;
        }

        /**
         * 서비스마다 다른 헤더를 쓸 수 있다. 받을 때, 응답할 때, 다른 서버를 부를 때 모두 이 이름을 쓴다.
         * 비어 있거나 HTTP 헤더 이름에 쓸 수 없는 문자가 있으면 시작할 때 실패시킨다. 그대로 두면 요청 ID 를
         * 받지도 보내지도 못한 채 조용히 새 ID 만 만들기 때문이다.
         */
        public void setHeader(String header) {
            String name = header == null ? "" : header.strip();
            if (!HEADER_NAME.matcher(name).matches()) {
                throw new IllegalArgumentException(
                        "platform.request-logging.trace-id.header 는 HTTP 헤더 이름이어야 합니다: '" + header + "'");
            }
            this.header = name;
        }

        public String getMdcKey() {
            return mdcKey;
        }

        public void setMdcKey(String mdcKey) {
            this.mdcKey = mdcKey;
        }

        public int getLength() {
            return length;
        }

        public void setLength(int length) {
            this.length = length;
        }
    }

    public static class AccessLog {

        /** 요청마다 http_request 한 줄을 남길지 정한다. */
        private boolean enabled = true;

        /** 이 접두사로 시작하는 경로는 접근 로그와 요청 ID 처리를 건너뛴다. */
        private List<String> excludePrefixes = new ArrayList<>(List.of("/swagger-ui", "/v3/api-docs", "/actuator"));

        /** 처리 시간이 이 값을 넘으면 접근 로그를 WARN 으로 올린다. */
        private Duration slowThreshold = Duration.ofSeconds(3);

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public List<String> getExcludePrefixes() {
            return excludePrefixes;
        }

        public void setExcludePrefixes(List<String> excludePrefixes) {
            this.excludePrefixes = excludePrefixes;
        }

        public Duration getSlowThreshold() {
            return slowThreshold;
        }

        public void setSlowThreshold(Duration slowThreshold) {
            this.slowThreshold = slowThreshold;
        }
    }

    public static class Body {

        /** 요청·응답 바디를 http_body 로그로 남길지 정한다. 저장 비용과 메모리 때문에 기본은 끈다. */
        private boolean enabled = false;

        /** 바디를 복사해 두는 상한. 이보다 긴 바디는 잘라서 남긴다. */
        private DataSize maxSize = DataSize.ofKilobytes(1);

        /** 바디를 남길 Content-Type. 이 목록과 맞지 않는 바디(파일, 바이너리)는 남기지 않는다. */
        private List<String> contentTypes = new ArrayList<>(
                List.of("application/json", "application/x-www-form-urlencoded", "text/plain"));

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public DataSize getMaxSize() {
            return maxSize;
        }

        public void setMaxSize(DataSize maxSize) {
            this.maxSize = maxSize;
        }

        public List<String> getContentTypes() {
            return contentTypes;
        }

        public void setContentTypes(List<String> contentTypes) {
            this.contentTypes = contentTypes;
        }
    }

    public static class Masking {

        /** 기본 마스킹 키에 더할 키. 기본 키는 빠지지 않는다. */
        private List<String> additionalKeys = new ArrayList<>();

        public List<String> getAdditionalKeys() {
            return additionalKeys;
        }

        public void setAdditionalKeys(List<String> additionalKeys) {
            this.additionalKeys = additionalKeys;
        }
    }

    public static class Propagation {

        /** 비동기 실행기(ThreadPoolTaskExecutor)에 MDC 를 옮기는 데코레이터를 붙일지 정한다. */
        private boolean async = true;

        /** RestClient·RestTemplate 으로 나가는 요청에 요청 ID 헤더를 붙일지 정한다. */
        private boolean outbound = true;

        /**
         * 요청 ID 헤더를 붙일 호스트. 비어 있으면 모든 호스트에 붙인다. 외부 API 에 내부 ID 를 보내지 않으려면 사내 서버
         * 호스트만 적는다.
         */
        private List<String> outboundHosts = new ArrayList<>();

        public boolean isAsync() {
            return async;
        }

        public void setAsync(boolean async) {
            this.async = async;
        }

        public boolean isOutbound() {
            return outbound;
        }

        public void setOutbound(boolean outbound) {
            this.outbound = outbound;
        }

        public List<String> getOutboundHosts() {
            return outboundHosts;
        }

        public void setOutboundHosts(List<String> outboundHosts) {
            this.outboundHosts = outboundHosts;
        }
    }

    public static class OutboundLog {

        /** RestClient·RestTemplate 으로 나가는 호출마다 http_client 한 줄을 남길지 정한다. */
        private boolean enabled = true;

        /** 응답을 받을 때까지 걸린 시간이 이 값을 넘으면 http_client 로그를 WARN 으로 올린다. */
        private Duration slowThreshold = Duration.ofSeconds(3);

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public Duration getSlowThreshold() {
            return slowThreshold;
        }

        public void setSlowThreshold(Duration slowThreshold) {
            this.slowThreshold = slowThreshold;
        }
    }
}
