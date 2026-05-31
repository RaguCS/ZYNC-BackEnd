package com.zync.chatservice.config;

import com.zync.common.config.ApiVersionInterceptor;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Registers the {@link ApiVersionInterceptor} for all ChatService API paths.
 * Auth (#1-#5) moved to AuthService.
 * Users/Contacts/Blocks (#6-#13) and Subscriptions (#38-#39) moved to UserService.
 */
@Configuration
@RequiredArgsConstructor
public class WebMvcConfig implements WebMvcConfigurer {

    private final ApiVersionInterceptor apiVersionInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(apiVersionInterceptor)
                .addPathPatterns(
                        "/conversations/**",
                        "/channels/**",
                        "/search/**",
                        "/notifications/**",
                        "/media/**"
                )
                .excludePathPatterns("/ws/**"); // WebSocket endpoint — uses ticket, not version header
    }
}
