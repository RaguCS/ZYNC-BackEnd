package com.zync.streamingservice;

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
    basePackages = {"com.zync.streamingservice", "com.zync.common"},
    excludeFilters = @ComponentScan.Filter(
        type = FilterType.REGEX,
        pattern = "com\\.zync\\.common\\.tracing\\.websocket\\..*"
    )
)
public class StreamingserviceApplication {

    public static void main(String[] args) {
        SpringApplication.run(StreamingserviceApplication.class, args);
    }
}
