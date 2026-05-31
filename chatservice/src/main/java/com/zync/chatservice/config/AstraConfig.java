package com.zync.chatservice.config;

import com.datastax.oss.driver.api.core.CqlSession;
import com.datastax.oss.driver.api.core.CqlSessionBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.data.cassandra.core.CassandraTemplate;
import org.springframework.data.cassandra.repository.config.EnableCassandraRepositories;

import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Astra DB (Cassandra) configuration for Chat Service.
 *
 * Active only when NOT running the "dev" profile AND cassandra-enabled=true.
 * Toggle zync.features.database.cassandra-enabled=false to disable without switching profiles.
 */
@Configuration
@Profile("!dev")
@ConditionalOnProperty(name = "zync.features.database.cassandra-enabled", havingValue = "true")
@EnableCassandraRepositories(basePackages = "com.zync.chatservice.repository.cassandra")
public class AstraConfig {

    private static final Logger log = LoggerFactory.getLogger(AstraConfig.class);

    @Value("${datastax.astra.secure-connect-bundle}")
    private String secureConnectBundle;

    @Value("${datastax.astra.client-id}")
    private String clientId;

    @Value("${datastax.astra.client-secret}")
    private String clientSecret;

    @Value("${spring.cassandra.keyspace-name}")
    private String keyspace;

    @Bean
    public CqlSession cqlSession() {
        Path bundlePath = resolveBundlePath();
        log.info("Connecting to Astra DB — keyspace: {}, bundle: {}", keyspace, bundlePath);

        // Astra Serverless does NOT allow CREATE KEYSPACE via CQL.
        // The keyspace must be created manually in the Astra Console:
        //   astra.datastax.com → your DB → Settings → Add Keyspace → "zync_chat"
        try {
            CqlSession session = buildSession(bundlePath, keyspace);
            log.info("✅ Astra DB CqlSession established — keyspace: {}", keyspace);
            return session;
        } catch (com.datastax.oss.driver.api.core.InvalidKeyspaceException e) {
            throw new IllegalStateException(
                "Keyspace '" + keyspace + "' does not exist in Astra DB. " +
                "Create it manually: Astra Console → your database → Settings → Add Keyspace → '" + keyspace + "'", e);
        }
    }

    @Bean
    public CassandraTemplate cassandraTemplate(CqlSession cqlSession) {
        return new CassandraTemplate(cqlSession);
    }

    private CqlSession buildSession(Path bundlePath, String ks) {
        CqlSessionBuilder builder = CqlSession.builder()
                .withCloudSecureConnectBundle(bundlePath)
                .withAuthCredentials(clientId, clientSecret);
        if (ks != null) {
            builder.withKeyspace(ks);
        }
        return builder.build();
    }

    private Path resolveBundlePath() {
        Path bundlePath = Paths.get(secureConnectBundle);
        if (!bundlePath.isAbsolute()) {
            // Try project root (one level up from module dir)
            Path projectRoot = Paths.get(System.getProperty("user.dir")).getParent();
            if (projectRoot != null) {
                Path candidate = projectRoot.resolve(bundlePath);
                if (candidate.toFile().exists()) return candidate;
            }
            // Fallback: resolve from current working dir
            bundlePath = Paths.get(System.getProperty("user.dir")).resolve(secureConnectBundle);
        }
        return bundlePath;
    }
}
