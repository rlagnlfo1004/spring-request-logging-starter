package io.github.rlagnlfo1004.requestlogging.async;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.rlagnlfo1004.requestlogging.RequestLoggingAutoConfiguration;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskDecorator;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

class MdcExecutorPostProcessorTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(RequestLoggingAutoConfiguration.class))
            .withUserConfiguration(ExecutorConfig.class);

    @AfterEach
    void clear() {
        MDC.clear();
    }

    @Test
    void 직접_만든_실행기에도_요청_ID_가_넘어간다() {
        runner.run(context -> {
            ThreadPoolTaskExecutor executor = context.getBean("plainExecutor", ThreadPoolTaskExecutor.class);
            MDC.put("traceId", "abc12345");
            AtomicReference<String> seen = new AtomicReference<>();
            executor.submit(() -> seen.set(MDC.get("traceId"))).get();
            assertThat(seen.get()).isEqualTo("abc12345");
        });
    }

    @Test
    void 서비스가_붙인_데코레이터는_유지하고_감싼다() {
        runner.run(context -> {
            ThreadPoolTaskExecutor executor = context.getBean("decoratedExecutor", ThreadPoolTaskExecutor.class);
            MDC.put("traceId", "abc12345");
            AtomicReference<String> seen = new AtomicReference<>();
            executor.submit(() -> seen.set(MDC.get("traceId") + "/" + MDC.get("tenant"))).get();
            assertThat(seen.get()).isEqualTo("abc12345/hama");
        });
    }

    @Test
    void 큐가_차서_요청_스레드가_직접_실행해도_요청의_MDC_가_남는다() {
        MDC.put("traceId", "caller01");
        MDC.put("mbNo", "7");
        Runnable task = MdcTaskDecorator.wrap(() -> MDC.put("mbNo", "changed"));
        task.run();
        assertThat(MDC.getCopyOfContextMap()).isEqualTo(Map.of("traceId", "caller01", "mbNo", "7"));
    }

    @Test
    void 공용_풀은_wrap_으로_감싸면_넘어간다() throws Exception {
        MDC.put("traceId", "pool0001");
        String seen = CompletableFuture.supplyAsync(MdcTaskDecorator.wrap(() -> MDC.get("traceId"))).get();
        assertThat(seen).isEqualTo("pool0001");
    }

    @Test
    void 끄면_붙이지_않는다() {
        runner.withPropertyValues("platform.request-logging.propagation.async=false").run(context -> {
            ThreadPoolTaskExecutor executor = context.getBean("plainExecutor", ThreadPoolTaskExecutor.class);
            MDC.put("traceId", "abc12345");
            AtomicReference<String> seen = new AtomicReference<>("unset");
            executor.submit(() -> seen.set(MDC.get("traceId"))).get();
            assertThat(seen.get()).isNull();
        });
    }

    @Configuration(proxyBeanMethods = false)
    static class ExecutorConfig {

        @Bean
        ThreadPoolTaskExecutor plainExecutor() {
            ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
            executor.setCorePoolSize(1);
            executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
            return executor;
        }

        @Bean
        ThreadPoolTaskExecutor decoratedExecutor() {
            ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
            executor.setCorePoolSize(1);
            TaskDecorator tenant = runnable -> () -> {
                MDC.put("tenant", "hama");
                runnable.run();
            };
            executor.setTaskDecorator(tenant);
            return executor;
        }
    }
}
