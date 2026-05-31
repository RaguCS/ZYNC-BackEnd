package com.zync.movieservice;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.scheduling.annotation.EnableAsync;

@SpringBootApplication
@EnableDiscoveryClient
@EnableAsync
@ComponentScan(
    basePackages = {"com.zync.movieservice", "com.zync.common"},
    excludeFilters = @ComponentScan.Filter(
        type = FilterType.REGEX,
        pattern = "com\\.zync\\.common\\.tracing\\.websocket\\..*"
    )
)
public class MovieserviceApplication {

    public static void main(String[] args) {
        SpringApplication.run(MovieserviceApplication.class, args);
    }
}
