package com.zjl.knowledge.config;

import com.zjl.common.trace.TraceIdHolder;
import com.zjl.knowledge.web.UserContext;
import com.zjl.knowledge.web.UserContextHolder;
import org.slf4j.MDC;
import org.springframework.boot.task.ThreadPoolTaskExecutorCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskDecorator;

/** 传播异步任务的用户上下文和请求追踪标识。 */
@Configuration(proxyBeanMethods = false)
public class ContextPropagatingTaskDecorator implements TaskDecorator {

    /** 为 Spring Boot 自动配置的异步执行器启用上下文传播。 */
    @Bean
    public ThreadPoolTaskExecutorCustomizer contextTaskExecutorCustomizer() {
        return executor -> executor.setTaskDecorator(this);
    }

    @Override
    public Runnable decorate(Runnable runnable) {
        UserContext submittedUser = UserContextHolder.get();
        String submittedTrace = MDC.get(TraceIdHolder.key());
        return () -> {
            UserContext previousUser = UserContextHolder.get();
            String previousTrace = MDC.get(TraceIdHolder.key());
            try {
                setContext(submittedUser, submittedTrace);
                runnable.run();
            } finally {
                setContext(previousUser, previousTrace);
            }
        };
    }

    private static void setContext(UserContext user, String trace) {
        if (user == null) {
            UserContextHolder.clear();
        } else {
            UserContextHolder.set(user);
        }
        if (trace == null) {
            MDC.remove(TraceIdHolder.key());
        } else {
            MDC.put(TraceIdHolder.key(), trace);
        }
    }
}
