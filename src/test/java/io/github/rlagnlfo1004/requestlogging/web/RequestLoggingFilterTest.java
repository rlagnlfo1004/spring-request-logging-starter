package io.github.rlagnlfo1004.requestlogging.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.rlagnlfo1004.requestlogging.RequestLoggingProperties;
import io.github.rlagnlfo1004.requestlogging.masking.SensitiveDataMasker;
import io.github.rlagnlfo1004.requestlogging.trace.TraceIdResolver;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.util.unit.DataSize;

@ExtendWith(OutputCaptureExtension.class)
class RequestLoggingFilterTest {

    private final RequestLoggingProperties properties = new RequestLoggingProperties();

    private RequestLoggingFilter filter(AccessLogFieldContributor... contributors) {
        return new RequestLoggingFilter(properties, new TraceIdResolver(8), new SensitiveDataMasker(List.of()),
                List.of(contributors));
    }

    @Test
    void 들어온_요청_ID_를_MDC_와_응답_헤더에_넣고_끝나면_비운다() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/orders/1");
        request.addHeader("X-Correlation-Id", "gw-1234");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> seen = new AtomicReference<>();

        filter().doFilter(request, response, (req, res) -> seen.set(MDC.get("traceId")));

        assertThat(seen.get()).isEqualTo("gw-1234");
        assertThat(response.getHeader("X-Correlation-Id")).isEqualTo("gw-1234");
        assertThat(MDC.getCopyOfContextMap()).isNullOrEmpty();
    }

    @Test
    void 헤더_이름을_바꾸면_그_헤더로_받고_돌려준다() throws Exception {
        properties.getTraceId().setHeader("X-Request-Id");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/orders/1");
        request.addHeader("X-Request-Id", "gw-5678");
        request.addHeader("X-Correlation-Id", "ignored");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> seen = new AtomicReference<>();

        filter().doFilter(request, response, (req, res) -> seen.set(MDC.get("traceId")));

        assertThat(seen.get()).isEqualTo("gw-5678");
        assertThat(response.getHeader("X-Request-Id")).isEqualTo("gw-5678");
        assertThat(response.getHeader("X-Correlation-Id")).isNull();
    }

    @Test
    void 요청_ID_가_없으면_새로_만든다() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter().doFilter(new MockHttpServletRequest("GET", "/"), response, (req, res) -> { });
        assertThat(response.getHeader("X-Correlation-Id")).hasSize(8);
    }

    @Test
    void 요청마다_logfmt_접근_로그_한_줄을_남긴다(CapturedOutput output) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/orders/7");
        request.setAttribute("org.springframework.web.servlet.HandlerMapping.bestMatchingPattern", "/orders/{id}");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter((req, res, fields) -> fields.put("mb", 42))
                .doFilter(request, response, (req, res) -> ((HttpServletResponse) res).setStatus(201));

        assertThat(output).containsPattern(
                "http_request method=POST uri=/orders/7 route=/orders/\\{id} status=201 dur_ms=\\d+ mb=42");
    }

    @Test
    void 예외가_나도_접근_로그를_남기고_MDC_를_비운다(CapturedOutput output) {
        FilterChain failing = (req, res) -> {
            ((HttpServletResponse) res).setStatus(500);
            throw new IllegalStateException("boom");
        };
        try {
            filter().doFilter(new MockHttpServletRequest("GET", "/boom"), new MockHttpServletResponse(), failing);
        } catch (Exception ignored) {
            // 예외는 그대로 전파된다
        }
        assertThat(output).contains("WARN").contains("http_request method=GET uri=/boom");
        assertThat(MDC.getCopyOfContextMap()).isNullOrEmpty();
    }

    @Test
    void 처리되지_않은_예외는_상태가_200_이어도_500_으로_기록한다(CapturedOutput output) {
        FilterChain failing = (req, res) -> {
            throw new IllegalStateException("결제 취소 실패");
        };
        try {
            filter().doFilter(new MockHttpServletRequest("GET", "/orders/1/cancel"), new MockHttpServletResponse(),
                    failing);
        } catch (Exception ignored) {
            // 예외는 그대로 전파된다
        }
        assertThat(output).contains("WARN")
                .contains("http_request method=GET uri=/orders/1/cancel route=- status=500")
                .contains("error=IllegalStateException");
    }

    @Test
    void 남길_바디가_없으면_http_body_줄을_남기지_않는다(CapturedOutput output) throws Exception {
        properties.getBody().setEnabled(true);
        filter().doFilter(new MockHttpServletRequest("GET", "/ping"), new MockHttpServletResponse(), (req, res) -> { });
        assertThat(output).contains("uri=/ping").doesNotContain("http_body");
    }

    @Test
    void 제외_경로는_처리하지_않는다(CapturedOutput output) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter().doFilter(new MockHttpServletRequest("GET", "/actuator/health"), response, (req, res) -> { });
        assertThat(response.getHeader("X-Correlation-Id")).isNull();
        assertThat(output).doesNotContain("uri=/actuator/health");
    }

    @Test
    void 바디_로그는_마스킹하고_상한에서_자른다(CapturedOutput output) throws Exception {
        properties.getBody().setEnabled(true);
        properties.getBody().setMaxSize(DataSize.ofBytes(64));
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/members");
        request.setContentType("application/json");
        String body = "{\"name\":\"kim\",\"password\":\"secret!\",\"phone\":\"010-1234-5678\",\"memo\":\""
                + "x".repeat(10_000) + "\"}";
        request.setContent(body.getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter().doFilter(request, response, (req, res) -> {
            byte[] read = req.getInputStream().readAllBytes();
            assertThat(read).hasSize(body.getBytes(StandardCharsets.UTF_8).length);
            res.setContentType("application/json");
            res.getWriter().write("{\"id\":1,\"accessToken\":\"eyJabc\"}");
        });

        assertThat(response.getContentAsString()).isEqualTo("{\"id\":1,\"accessToken\":\"eyJabc\"}");
        assertThat(output).contains("http_body")
                .contains("\\\"password\\\":\\\"****\\\"")
                .contains("010-****-5678")
                .contains("...(" + body.length() + "B)")
                .contains("\\\"accessToken\\\":\\\"****\\\"")
                .doesNotContain("secret!");
    }

    @Test
    void 바디_캐시는_상한만큼만_메모리를_쓴다() throws Exception {
        var wrapper = new io.github.rlagnlfo1004.requestlogging.body.BoundedCachingRequestWrapper(
                new MockHttpServletRequest() {{
                    setContent(new byte[10 * 1024 * 1024]);
                }}, 1024);
        wrapper.getInputStream().readAllBytes();
        assertThat(wrapper.capturedBody().getBytes(StandardCharsets.UTF_8)).hasSize(1024);
        assertThat(wrapper.totalBytes()).isEqualTo(10 * 1024 * 1024);
        assertThat(wrapper.truncated()).isTrue();
    }

    @Test
    void 확장_필드에서_예외가_나도_요청은_실패하지_않는다() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter((req, res, fields) -> { throw new IllegalStateException("contributor 실패"); })
                .doFilter(new MockHttpServletRequest("GET", "/"), response, (req, res) -> { });
        assertThat(response.getStatus()).isEqualTo(200);
        LoggerFactory.getLogger(getClass()).info("ok");
    }

    @Test
    void 폼_요청은_파라미터로_바디를_다시_만든다() throws Exception {
        var request = new MockHttpServletRequest("POST", "/login");
        request.setContentType("application/x-www-form-urlencoded");
        request.addParameter("id", "kim");
        request.addParameter("password", "1234");
        var wrapper = new io.github.rlagnlfo1004.requestlogging.body.BoundedCachingRequestWrapper(request, 1024);
        assertThat(new SensitiveDataMasker(List.of()).mask(wrapper.capturedBody())).isEqualTo("id=kim&password=****");
        assertThat(((HttpServletRequest) wrapper).getParameter("id")).isEqualTo("kim");
    }
}
