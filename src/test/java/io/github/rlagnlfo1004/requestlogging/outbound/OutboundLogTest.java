package io.github.rlagnlfo1004.requestlogging.outbound;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import io.github.rlagnlfo1004.requestlogging.RequestLoggingAutoConfiguration;
import java.net.SocketTimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.restclient.RestTemplateBuilder;
import org.springframework.boot.restclient.autoconfigure.RestClientAutoConfiguration;
import org.springframework.boot.restclient.autoconfigure.RestTemplateAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;

@ExtendWith(OutputCaptureExtension.class)
class OutboundLogTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(RequestLoggingAutoConfiguration.class,
                    RestClientAutoConfiguration.class, RestTemplateAutoConfiguration.class));

    @Test
    void 나가는_호출마다_http_client_한_줄을_남긴다(CapturedOutput output) {
        runner.run(context -> {
            RestClient.Builder builder = context.getBean(RestClient.Builder.class);
            MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
            server.expect(requestTo("https://api.payments.example/v1/cancel")).andRespond(withSuccess());

            builder.build().post().uri("https://api.payments.example/v1/cancel").retrieve().toBodilessEntity();

            assertThat(output).contains(
                    "http_client method=POST host=api.payments.example uri=/v1/cancel status=200 dur_ms=");
        });
    }

    @Test
    void RestTemplateBuilder_로_만든_RestTemplate_도_남긴다(CapturedOutput output) {
        runner.run(context -> {
            RestTemplate restTemplate = context.getBean(RestTemplateBuilder.class).build();
            MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
            server.expect(requestTo("http://member-api/members/2")).andRespond(withSuccess());

            restTemplate.getForEntity("http://member-api/members/2", Void.class);

            assertThat(output).contains("http_client method=GET host=member-api uri=/members/2 status=200 dur_ms=");
        });
    }

    @Test
    void 쿼리_문자열은_남기지_않는다(CapturedOutput output) {
        runner.run(context -> {
            RestClient.Builder builder = context.getBean(RestClient.Builder.class);
            MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
            server.expect(requestTo("https://maps.example/geocode?key=SECRET123")).andRespond(withSuccess());

            builder.build().get().uri("https://maps.example/geocode?key=SECRET123").retrieve().toBodilessEntity();

            assertThat(output).contains("http_client method=GET host=maps.example uri=/geocode status=200");
            assertThat(output).doesNotContain("SECRET123");
        });
    }

    @Test
    void 응답이_5xx_면_WARN_으로_남긴다(CapturedOutput output) {
        runner.run(context -> {
            RestClient.Builder builder = context.getBean(RestClient.Builder.class);
            MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
            server.expect(requestTo("http://member-api/members/1")).andRespond(withServerError());
            RestClient client = builder.build();

            assertThatThrownBy(() -> client.get().uri("http://member-api/members/1").retrieve().toBodilessEntity())
                    .isInstanceOf(RuntimeException.class);

            assertThat(warnLine(output)).contains("host=member-api uri=/members/1 status=500");
        });
    }

    @Test
    void 연결_실패나_타임아웃은_예외_이름과_함께_WARN_으로_남긴다(CapturedOutput output) {
        runner.run(context -> {
            RestClient.Builder builder = context.getBean(RestClient.Builder.class);
            MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
            server.expect(requestTo("http://member-api/members/1"))
                    .andRespond(withException(new SocketTimeoutException("Read timed out")));
            RestClient client = builder.build();

            assertThatThrownBy(() -> client.get().uri("http://member-api/members/1").retrieve().toBodilessEntity())
                    .isInstanceOf(RuntimeException.class);

            assertThat(warnLine(output)).contains("status=- ").contains("error=SocketTimeoutException");
        });
    }

    @Test
    void 기준_시간을_넘으면_WARN_으로_남긴다(CapturedOutput output) {
        runner.withPropertyValues("platform.request-logging.outbound-log.slow-threshold=0ms").run(context -> {
            RestClient.Builder builder = context.getBean(RestClient.Builder.class);
            MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
            server.expect(requestTo("http://member-api/members/1")).andRespond(withSuccess());

            builder.build().get().uri("http://member-api/members/1").retrieve().toBodilessEntity();

            assertThat(warnLine(output)).contains("status=200");
        });
    }

    @Test
    void 끄면_남기지_않는다(CapturedOutput output) {
        runner.withPropertyValues("platform.request-logging.outbound-log.enabled=false").run(context -> {
            RestClient.Builder builder = context.getBean(RestClient.Builder.class);
            MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
            server.expect(requestTo("http://member-api/members/1")).andRespond(withSuccess());

            builder.build().get().uri("http://member-api/members/1").retrieve().toBodilessEntity();

            assertThat(output).doesNotContain("http_client");
            assertThat(context).doesNotHaveBean(OutboundLogInterceptor.class);
        });
    }

    private static String warnLine(CapturedOutput output) {
        return output.toString().lines()
                .filter(line -> line.contains("http_client") && line.contains("WARN"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("WARN 레벨의 http_client 줄이 없습니다:\n" + output));
    }
}
