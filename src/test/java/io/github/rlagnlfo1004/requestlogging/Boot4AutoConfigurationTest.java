package io.github.rlagnlfo1004.requestlogging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.MDC;
import org.springframework.boot.SpringBootVersion;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/**
 * 배포 jar 에는 Boot 3 전용 자동 구성도 들어 있다. 서비스와 같은 방식(@EnableAutoConfiguration)으로 띄웠을 때 Boot 4 에서는
 * 그 자동 구성이 건너뛰어지고, 인터셉터가 두 번 붙지 않는지 확인한다.
 */
@ExtendWith(OutputCaptureExtension.class)
class Boot4AutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(AutoConfigured.class);

    @AfterEach
    void clear() {
        MDC.clear();
    }

    @Test
    void Boot_4_에서는_Boot_3_전용_자동_구성을_건너뛰고_인터셉터를_한_번만_붙인다(CapturedOutput output) {
        assertThat(SpringBootVersion.getVersion()).startsWith("4.");
        runner.run(context -> {
            assertThat(context).doesNotHaveBean("io.github.rlagnlfo1004.requestlogging."
                    + "RequestLoggingBoot3RestClientAutoConfiguration");
            RestClient.Builder builder = context.getBean(RestClient.Builder.class);
            MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
            server.expect(requestTo("http://member-api/members/1"))
                    .andExpect(header("X-Correlation-Id", "abc12345"))
                    .andRespond(withSuccess());

            MDC.put("traceId", "abc12345");
            builder.build().get().uri("http://member-api/members/1").retrieve().toBodilessEntity();

            server.verify();
            assertThat(output.toString().lines()
                    .filter(line -> line.contains("http_client method=GET host=member-api uri=/members/1"))
                    .count()).isEqualTo(1);
        });
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    static class AutoConfigured {
    }
}
