package io.github.rlagnlfo1004.requestlogging.outbound;

import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import io.github.rlagnlfo1004.requestlogging.RequestLoggingAutoConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.restclient.autoconfigure.RestClientAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class TraceIdPropagationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(RequestLoggingAutoConfiguration.class,
                    RestClientAutoConfiguration.class));

    @AfterEach
    void clear() {
        MDC.clear();
    }

    @Test
    void RestClient_Builder_로_만든_클라이언트는_요청_ID_헤더를_붙인다() {
        runner.run(context -> {
            RestClient.Builder builder = context.getBean(RestClient.Builder.class);
            MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
            server.expect(requestTo("http://member-api/members/1"))
                    .andExpect(header("X-Correlation-Id", "abc12345"))
                    .andRespond(withSuccess());

            MDC.put("traceId", "abc12345");
            builder.build().get().uri("http://member-api/members/1").retrieve().toBodilessEntity();
            server.verify();
        });
    }

    @Test
    void 헤더_이름을_바꾸면_나가는_요청에도_그_헤더를_붙인다() {
        runner.withPropertyValues("platform.request-logging.trace-id.header=X-Request-Id").run(context -> {
            RestClient.Builder builder = context.getBean(RestClient.Builder.class);
            MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
            server.expect(requestTo("http://member-api/members/1"))
                    .andExpect(header("X-Request-Id", "abc12345"))
                    .andExpect(headerDoesNotExist("X-Correlation-Id"))
                    .andRespond(withSuccess());

            MDC.put("traceId", "abc12345");
            builder.build().get().uri("http://member-api/members/1").retrieve().toBodilessEntity();
            server.verify();
        });
    }

    @Test
    void 호스트를_정하면_다른_호스트에는_붙이지_않는다() {
        runner.withPropertyValues("platform.request-logging.propagation.outbound-hosts=member-api").run(context -> {
            RestClient.Builder builder = context.getBean(RestClient.Builder.class);
            MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
            server.expect(requestTo("https://api.payments.example/v1"))
                    .andExpect(headerDoesNotExist("X-Correlation-Id"))
                    .andRespond(withSuccess());

            MDC.put("traceId", "abc12345");
            builder.build().get().uri("https://api.payments.example/v1").retrieve().toBodilessEntity();
            server.verify();
        });
    }
}
