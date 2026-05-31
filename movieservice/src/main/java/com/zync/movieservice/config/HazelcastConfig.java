package com.zync.movieservice.config;

import com.hazelcast.client.HazelcastClient;
import com.hazelcast.client.config.ClientConfig;
import com.hazelcast.core.HazelcastInstance;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(name = "hazelcast.enabled", havingValue = "true")
public class HazelcastConfig {

    private static final Logger log = LoggerFactory.getLogger(HazelcastConfig.class);

    @Value("${hazelcast.address:localhost:5701}")
    private String address;

    @Value("${hazelcast.cluster-name:zync-dev}")
    private String clusterName;

    @Bean
    public HazelcastInstance hazelcastInstance() {
        ClientConfig config = new ClientConfig();
        config.setClusterName(clusterName);
        config.getNetworkConfig().addAddress(address);
        config.setProperty("hazelcast.logging.type", "slf4j");
        // Give up quickly if cluster is unreachable — service must still start
        config.getConnectionStrategyConfig()
            .getConnectionRetryConfig()
            .setClusterConnectTimeoutMillis(4000)
            .setMaxBackoffMillis(2000);

        HazelcastInstance instance = HazelcastClient.newHazelcastClient(config);
        log.info("Hazelcast client connected to cluster '{}' at {}", clusterName, address);
        return instance;
    }
}
