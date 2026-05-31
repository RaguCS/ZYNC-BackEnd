package com.zync.common.tracing;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a method to be traced by {@link TracedAspect}.
 * Creates a child span under the current trace context.
 *
 * <pre>
 * {@code @Traced("register")}
 * public AuthResponse register(RegisterRequest req) { ... }
 * </pre>
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Traced {
    /** Operation name for the span. Defaults to ClassName.methodName. */
    String value() default "";
}

