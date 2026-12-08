package io.github.rlagnlfo1004.requestlogging.async;

import java.lang.reflect.Field;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.core.task.TaskDecorator;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.util.ReflectionUtils;

/**
 * 컨텍스트의 모든 ThreadPoolTaskExecutor 빈에 MdcTaskDecorator 를 붙인다.
 *
 * Spring Boot 는 TaskDecorator 빈을 자기가 자동 구성한 실행기에만 붙인다. 서비스가 new ThreadPoolTaskExecutor() 로 직접 만든
 * 실행기에는 붙지 않으므로, 그런 실행기의 @Async 로그에는 요청 ID 가 빠진다. 이 후처리기는 빈 초기화 직전에 끼어들어 모든
 * 실행기에 데코레이터를 붙인다.
 *
 * 초기화 직전(postProcessBeforeInitialization)이어야 하는 이유: ThreadPoolTaskExecutor 는 afterPropertiesSet 에서 실제
 * 스레드 풀을 만들고, 그때 데코레이터를 함께 넣는다. 그 뒤에 바꾸면 반영되지 않는다.
 *
 * 서비스가 이미 다른 데코레이터를 붙였으면 덮어쓰지 않고 감싼다. 실행기는 기존 데코레이터 값을 읽는 메서드를 제공하지 않아
 * 리플렉션으로 읽는다. 필드를 찾지 못하면(프레임워크 내부 변경) 아무것도 바꾸지 않는다.
 */
public class MdcExecutorPostProcessor implements BeanPostProcessor {

    private static final Field DECORATOR_FIELD = findDecoratorField();

    private final MdcTaskDecorator mdcTaskDecorator = new MdcTaskDecorator();

    @Override
    public Object postProcessBeforeInitialization(Object bean, String beanName) {
        if (bean instanceof ThreadPoolTaskExecutor executor && DECORATOR_FIELD != null) {
            TaskDecorator existing = (TaskDecorator) ReflectionUtils.getField(DECORATOR_FIELD, executor);
            if (existing == null) {
                executor.setTaskDecorator(mdcTaskDecorator);
            } else if (!(existing instanceof MdcTaskDecorator) && !(existing instanceof Composed)) {
                executor.setTaskDecorator(new Composed(mdcTaskDecorator, existing));
            }
        }
        return bean;
    }

    private static Field findDecoratorField() {
        Field field = ReflectionUtils.findField(ThreadPoolTaskExecutor.class, "taskDecorator", TaskDecorator.class);
        if (field != null) {
            ReflectionUtils.makeAccessible(field);
        }
        return field;
    }

    /** MDC 를 먼저 옮기고, 그 안에서 서비스의 기존 데코레이터를 실행한다. */
    record Composed(TaskDecorator outer, TaskDecorator inner) implements TaskDecorator {

        @Override
        public Runnable decorate(Runnable runnable) {
            return outer.decorate(inner.decorate(runnable));
        }
    }
}
