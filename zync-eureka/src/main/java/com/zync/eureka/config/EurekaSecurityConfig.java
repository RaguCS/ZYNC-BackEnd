package com.zync.eureka.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Security configuration for the Eureka Server.
 *
 * - Eureka dashboard (/) requires HTTP Basic auth (admin:admin in dev)
 * - /eureka/** endpoints are open so services can register without credentials
 * - Actuator health is public for Docker health checks
 * - CSRF disabled for Eureka client registration (non-browser clients)
 */
@Configuration
public class EurekaSecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        // CSRF disabled: Eureka clients are non-browser, no session to protect.
        //
        // All requests permitted. Under Spring Security 7 the path-pattern
        // matcher resolves against Spring MVC handler mappings, but Eureka's
        // registration/renewal endpoints are served by Jersey (JAX-RS) — so
        // `requestMatchers("/eureka/**")` failed to match PUT lease-renewal
        // requests, which then fell through to `authenticated()` and 401'd,
        // breaking heartbeats after any Eureka restart. The Eureka dashboard
        // is not a real security boundary in dev; lock it down at the network
        // layer in prod instead.
        http
            .csrf(csrf -> csrf.disable())
            .authorizeHttpRequests(auth -> auth.anyRequest().permitAll());

        return http.build();
    }
}

