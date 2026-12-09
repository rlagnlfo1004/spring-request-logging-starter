package io.github.rlagnlfo1004.requestlogging;

import io.github.rlagnlfo1004.requestlogging.async.MdcExecutorPostProcessor;
import io.github.rlagnlfo1004.requestlogging.masking.SensitiveDataMasker;
import io.github.rlagnlfo1004.requestlogging.outbound.OutboundLogInterceptor;
import io.github.rlagnlfo1004.requestlogging.outbound.TraceIdPropagationInterceptor;
import io.github.rlagnlfo1004.requestlogging.trace.TraceIdResolver;
import io.github.rlagnlfo1004.requestlogging.web.AccessLogFieldContributor;
import io.github.rlagnlfo1004.requestlogging.web.RequestLoggingFilter;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.restclient.RestClientCustomizer;
import org.springframework.boot.restclient.RestTemplateCustomizer;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/**
 * 의존성만 추가하면 켜지는 자동 구성이다. platform.request-logging.enabled=false 면 아무 빈도 만들지 않는다.
 *
 * 서비스가 같은 타입의 빈을 직접 등록하면 스타터의 빈은 물러난다(ConditionalOnMissingBean). 서블릿 웹 앱이 아니면 필터를
 * 만들지 않고, RestClient 커스터마이저 클래스가 없으면 나가는 호출에 인터셉터를 붙이지 않는다(ConditionalOnClass).
 */
@AutoConfiguration
@EnableConfigurationProperties(RequestLoggingProperties.class)
@ConditionalOnProperty(prefix = "platform.request-logging", name = "enabled", havingValue = "true", matchIfMissing = true)
public class RequestLoggingAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public TraceIdResolver traceIdResolver(RequestLoggingProperties properties) {
        return new TraceIdResolver(properties.getTraceId().getLength());
    }

    @Bean
    @ConditionalOnMissingBean
    public SensitiveDataMasker sensitiveDataMasker(RequestLoggingProperties properties) {
        return new SensitiveDataMasker(properties.getMasking().getAdditionalKeys());
    }

    /** 스레드 풀 실행기를 감싸는 후처리기. static 으로 두어야 다른 빈보다 먼저 만들어져 모든 실행기에 적용된다. */
    @Bean
    @ConditionalOnProperty(prefix = "platform.request-logging.propagation", name = "async", havingValue = "true",
            matchIfMissing = true)
    public static MdcExecutorPostProcessor mdcExecutorPostProcessor() {
        return new MdcExecutorPostProcessor();
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    static class ServletConfiguration {

        /** 가장 먼저 실행되게 한다. 시큐리티 필터가 남기는 로그에도 요청 ID 가 붙어야 하기 때문이다. */
        @Bean
        @ConditionalOnMissingBean(name = "requestLoggingFilter")
        public FilterRegistrationBean<RequestLoggingFilter> requestLoggingFilter(RequestLoggingProperties properties,
                TraceIdResolver traceIdResolver, SensitiveDataMasker masker,
                ObjectProvider<AccessLogFieldContributor> contributors) {
            RequestLoggingFilter filter = new RequestLoggingFilter(properties, traceIdResolver, masker,
                    contributors.orderedStream().toList());
            FilterRegistrationBean<RequestLoggingFilter> registration = new FilterRegistrationBean<>(filter);
            registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
            return registration;
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "org.springframework.http.client.ClientHttpRequestInterceptor")
    @ConditionalOnProperty(prefix = "platform.request-logging.propagation", name = "outbound", havingValue = "true",
            matchIfMissing = true)
    static class OutboundConfiguration {

        @Bean
        @ConditionalOnMissingBean
        public TraceIdPropagationInterceptor traceIdPropagationInterceptor(RequestLoggingProperties properties) {
            return new TraceIdPropagationInterceptor(properties.getTraceId().getHeader(),
                    properties.getTraceId().getMdcKey(), properties.getPropagation().getOutboundHosts());
        }
    }

    /** 요청 ID 전파(propagation.outbound)와 따로 켜고 끈다. 헤더는 보내지 않고 호출 로그만 남기는 서비스도 있기 때문이다. */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "org.springframework.http.client.ClientHttpRequestInterceptor")
    @ConditionalOnProperty(prefix = "platform.request-logging.outbound-log", name = "enabled", havingValue = "true",
            matchIfMissing = true)
    static class OutboundLogConfiguration {

        @Bean
        @ConditionalOnMissingBean
        public OutboundLogInterceptor outboundLogInterceptor(RequestLoggingProperties properties) {
            return new OutboundLogInterceptor(properties.getOutboundLog().getSlowThreshold());
        }
    }

    /**
     * Spring Boot 4 에서 RestClient.Builder 와 RestTemplateBuilder 에 인터셉터를 붙인다. Boot 4 는 커스터마이저를
     * org.springframework.boot.restclient 패키지에 둔다. Boot 3 는 RequestLoggingBoot3RestClientAutoConfiguration 이 맡는다.
     *
     * 위의 두 설정이 꺼져 있으면 해당 인터셉터 빈이 없으므로 붙이지 않는다. 요청 ID 를 먼저 붙이고 호출 로그를 나중에 감싼다.
     */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "org.springframework.boot.restclient.RestClientCustomizer")
    static class RestClientCustomizerConfiguration {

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
}
