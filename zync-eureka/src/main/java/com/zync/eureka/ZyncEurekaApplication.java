package com.zync.eureka;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.netflix.eureka.server.EnableEurekaServer;

/**
 * ZYNC Eureka Service Discovery Server.
 *
 * Single instance — all microservices register here:
 *   • Auth Service       (user-domain)     → ZYNC-AUTH-SERVICE
 *   • User Service       (user-domain)     → ZYNC-USER-SERVICE
 *   • Chat Service       (user-domain)     → ZYNC-CHAT-SERVICE
 *   • Movie Service      (streaming-domain)→ ZYNC-MOVIE-SERVICE
 *   • Streaming Service  (streaming-domain)→ ZYNC-STREAMING-SERVICE
 *   • Watch Party Service(streaming-domain)→ ZYNC-WATCHPARTY-SERVICE
 *   • Notification Service(user-domain)    → ZYNC-NOTIFICATION-SERVICE
 *
 * API Gateway routes by serviceId. Eureka load-balances across instances
 * automatically via Spring Cloud LoadBalancer.
 *
 * Dashboard: http://localhost:8761
 */
@SpringBootApplication
@EnableEurekaServer
public class ZyncEurekaApplication {

    public static void main(String[] args) {
        SpringApplication.run(ZyncEurekaApplication.class, args);
    }
}

