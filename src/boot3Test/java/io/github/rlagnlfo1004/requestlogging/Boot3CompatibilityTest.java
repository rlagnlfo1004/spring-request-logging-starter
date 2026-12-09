package io.github.rlagnlfo1004.requestlogging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import io.github.rlagnlfo1004.requestlogging.outbound.OutboundLogInterceptor;
import io.github.rlagnlfo1004.requestlogging.web.RequestLoggingFilter;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.MDC;
import org.springframework.boot.SpringBootVersion;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;

/**
 * Spring Boot 3 의존성만 있는 서비스에서 스타터가 동작하는지 확인한다. 서비스와 같은 방식(@EnableAutoConfiguration 이
 * AutoConfiguration.imports 를 읽는 방식)으로 띄운다.
 */
@ExtendWith(OutputCaptureExtension.class)
class Boot3CompatibilityTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(AutoConfigured.class);

    @AfterEach
    void clear() {
        MDC.clear();
    }

    @Test
    void Spring_Boot_3_에서_돌고_있다() {
        assertThat(SpringBootVersion.getVersion()).startsWith("3.");
    }

    @Test
    void RestClient_Builder_에_요청_ID_전파와_호출_로그를_한_번씩_붙인다(CapturedOutput output) {
        runner.run(context -> {
            assertThat(context).hasSingleBean(RequestLoggingBoot3RestClientAutoConfiguration.class);
            RestClient.Builder builder = context.getBean(RestClient.Builder.class);
            MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
            server.expect(requestTo("http://member-api/members/1"))
                    .andExpect(header("X-Correlation-Id", "abc12345"))
                    .andRespond(withSuccess());

            MDC.put("traceId", "abc12345");
            builder.build().get().uri("http://member-api/members/1").retrieve().toBodilessEntity();

            server.verify();
            assertThat(countLines(output, "http_client method=GET host=member-api uri=/members/1 status=200"))
                    .isEqualTo(1);
        });
    }

    @Test
    void RestTemplateBuilder_로_만든_RestTemplate_에도_붙인다(CapturedOutput output) {
        runner.run(context -> {
            RestTemplate restTemplate = context.getBean(RestTemplateBuilder.class).build();
            MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
            server.expect(requestTo("http://member-api/members/2"))
                    .andExpect(header("X-Correlation-Id", "abc12345"))
                    .andRespond(withSuccess());

            MDC.put("traceId", "abc12345");
            restTemplate.getForEntity("http://member-api/members/2", Void.class);

            server.verify();
            assertThat(countLines(output, "http_client method=GET host=member-api uri=/members/2 status=200"))
                    .isEqualTo(1);
        });
    }

    @Test
    void 호출_로그를_끄면_요청_ID_만_붙인다(CapturedOutput output) {
        runner.withPropertyValues("platform.request-logging.outbound-log.enabled=false").run(context -> {
            assertThat(context).doesNotHaveBean(OutboundLogInterceptor.class);
            RestClient.Builder builder = context.getBean(RestClient.Builder.class);
            MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
            server.expect(requestTo("http://member-api/members/1"))
                    .andExpect(header("X-Correlation-Id", "abc12345"))
                    .andRespond(withSuccess());

            MDC.put("traceId", "abc12345");
            builder.build().get().uri("http://member-api/members/1").retrieve().toBodilessEntity();

            server.verify();
            assertThat(output).doesNotContain("http_client");
        });
    }

    @Test
    void 서블릿_앱이면_필터가_요청_ID_를_응답_헤더에_넣고_접근_로그를_남긴다(CapturedOutput output) {
        new WebApplicationContextRunner().withUserConfiguration(AutoConfigured.class).run(context -> {
            @SuppressWarnings("unchecked")
            FilterRegistrationBean<RequestLoggingFilter> registration = context.getBean("requestLoggingFilter",
                    FilterRegistrationBean.class);
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/orders/1");
            request.addHeader("X-Correlation-Id", "gw-1234");
            MockHttpServletResponse response = new MockHttpServletResponse();

            registration.getFilter().doFilter(request, response, (req, res) -> { });

            assertThat(response.getHeader("X-Correlation-Id")).isEqualTo("gw-1234");
            assertThat(output).contains("http_request method=GET uri=/orders/1");
        });
    }

    @Test
    void 직접_만든_ThreadPoolTaskExecutor_에도_MDC_를_넘긴다() {
        runner.withUserConfiguration(ExecutorConfig.class).run(context -> {
            ThreadPoolTaskExecutor executor = context.getBean("customExecutor", ThreadPoolTaskExecutor.class);

            MDC.put("traceId", "abc12345");
            String seen = executor.submit(() -> MDC.get("traceId")).get(5, TimeUnit.SECONDS);

            assertThat(seen).isEqualTo("abc12345");
        });
    }

    private static long countLines(CapturedOutput output, String text) {
        return output.toString().lines().filter(line -> line.contains(text)).count();
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    static class AutoConfigured {
    }

    @Configuration(proxyBeanMethods = false)
    static class ExecutorConfig {

        @Bean
        ThreadPoolTaskExecutor customExecutor() {
            ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
            executor.setCorePoolSize(1);
            return executor;
        }
    }
}
