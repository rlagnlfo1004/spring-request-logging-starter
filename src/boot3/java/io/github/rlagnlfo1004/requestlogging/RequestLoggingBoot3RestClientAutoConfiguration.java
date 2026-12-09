package io.github.rlagnlfo1004.requestlogging;

import io.github.rlagnlfo1004.requestlogging.outbound.OutboundLogInterceptor;
import io.github.rlagnlfo1004.requestlogging.outbound.TraceIdPropagationInterceptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingClass;
import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.boot.web.client.RestTemplateCustomizer;
import org.springframework.context.annotation.Bean;

/**
 * Spring Boot 3 에서 RestClient.Builder 와 RestTemplateBuilder 에 인터셉터를 붙인다.
 *
 * Boot 3 는 커스터마이저를 org.springframework.boot.web.client 패키지에 두고, Boot 4 는 org.springframework.boot.restclient
 * 로 옮겼다. 이 클래스는 Boot 3 의존성으로 따로 컴파일해 같은 jar 에 넣는다. 조건은 클래스 이름으로만 걸어서 Boot 4 에서는
 * 이 클래스를 읽지 않고 건너뛴다. Boot 4 쪽은 RequestLoggingAutoConfiguration 이 맡는다.
 */
@AutoConfiguration(after = RequestLoggingAutoConfiguration.class)
@ConditionalOnClass(name = "org.springframework.boot.web.client.RestClientCustomizer")
@ConditionalOnMissingClass("org.springframework.boot.restclient.RestClientCustomizer")
public class RequestLoggingBoot3RestClientAutoConfiguration {

    /** RestClient.Builder 로 만든 클라이언트에만 적용된다. RestClient.create() 로 만든 클라이언트는 직접 붙여야 한다. */
    @Bean
    public RestClientCustomizer requestLoggingRestClientCustomizer(
            ObjectProvider<TraceIdPropagationInterceptor> traceIdPropagation,
            ObjectProvider<OutboundLogInterceptor> outboundLog) {
        return builder -> {
            traceIdPropagation.ifAvailable(builder::requestInterceptor);
            outboundLog.ifAvailable(builder::requestInterceptor);
        };
    }

    /** RestTemplateBuilder 로 만든 RestTemplate 에만 적용된다. new RestTemplate() 은 직접 붙여야 한다. */
    @Bean
    public RestTemplateCustomizer requestLoggingRestTemplateCustomizer(
            ObjectProvider<TraceIdPropagationInterceptor> traceIdPropagation,
            ObjectProvider<OutboundLogInterceptor> outboundLog) {
        return restTemplate -> {
            traceIdPropagation.ifAvailable(restTemplate.getInterceptors()::add);
            outboundLog.ifAvailable(restTemplate.getInterceptors()::add);
        };
    }
}
