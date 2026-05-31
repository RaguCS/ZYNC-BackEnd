package com.zync.movieservice.config;

import com.zync.common.config.ApiVersionInterceptor;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@RequiredArgsConstructor
public class WebMvcConfig implements WebMvcConfigurer {

    private final ApiVersionInterceptor apiVersionInterceptor;
    private final AdminAuthInterceptor adminAuthInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(apiVersionInterceptor)
            .addPathPatterns("/movies/**", "/admin/**", "/graphql");
        // Equivalent of @PreAuthorize("hasRole('ADMIN')") for all admin routes
        registry.addInterceptor(adminAuthInterceptor)
            .addPathPatterns("/admin/**");
    }
}
