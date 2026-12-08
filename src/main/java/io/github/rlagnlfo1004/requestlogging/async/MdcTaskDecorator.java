package io.github.rlagnlfo1004.requestlogging.async;

import java.util.Map;
import java.util.function.Supplier;
import org.slf4j.MDC;
import org.springframework.core.task.TaskDecorator;

/**
 * 작업을 제출하는 스레드의 MDC 를 작업을 실행하는 스레드로 옮긴다.
 *
 * decorate 는 제출하는 순간(요청 스레드)에 불린다. 이때 MDC 를 복사해 두고, 돌려준 Runnable 이 실행기 스레드에서 돌 때 그
 * 복사본을 넣는다. 끝나면 실행 전의 MDC 로 되돌린다. 큐가 가득 차서 CallerRunsPolicy 로 요청 스레드가 직접 실행하는
 * 경우에도 요청 스레드의 MDC 가 지워지지 않게 하기 위해서다.
 *
 * 실행기를 거치지 않는 CompletableFuture.supplyAsync(공용 ForkJoinPool) 는 자동으로 감쌀 수 없으므로 wrap 을 직접 쓴다.
 */
public class MdcTaskDecorator implements TaskDecorator {

    @Override
    public Runnable decorate(Runnable runnable) {
        return wrap(runnable);
    }

    public static Runnable wrap(Runnable task) {
        Map<String, String> submitted = MDC.getCopyOfContextMap();
        return () -> {
            Map<String, String> previous = MDC.getCopyOfContextMap();
            set(submitted);
            try {
                task.run();
            } finally {
                set(previous);
            }
        };
    }

    public static <T> Supplier<T> wrap(Supplier<T> task) {
        Map<String, String> submitted = MDC.getCopyOfContextMap();
        return () -> {
            Map<String, String> previous = MDC.getCopyOfContextMap();
            set(submitted);
            try {
                return task.get();
            } finally {
                set(previous);
            }
        };
    }

    private static void set(Map<String, String> context) {
        if (context == null) {
            MDC.clear();
        } else {
            MDC.setContextMap(context);
        }
    }
}
