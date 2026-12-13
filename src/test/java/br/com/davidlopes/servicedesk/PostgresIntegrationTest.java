package br.com.davidlopes.servicedesk;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

abstract class PostgresIntegrationTest {

    @TestConfiguration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "servicedesk.test.external-postgres", havingValue = "false", matchIfMissing = true)
    static class ContainerDatabase {

        @Bean
        @ServiceConnection
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer("postgres:17.12")
                    .withDatabaseName("servicedesk_e1_test");
        }
    }

    @DynamicPropertySource
    static void nativePostgres(DynamicPropertyRegistry properties) {
        String url = System.getenv("SERVICEDESK_TEST_DB_URL");
        if (url == null) {
            return;
        }
        if (!url.matches("jdbc:postgresql://(127\\.0\\.0\\.1|localhost):[0-9]+/servicedesk_e1_test")) {
            throw new IllegalArgumentException("Use um PostgreSQL local descartável com banco servicedesk_e1_test");
        }
        properties.add("servicedesk.test.external-postgres", () -> "true");
        properties.add("spring.datasource.url", () -> url);
        properties.add("spring.datasource.username", () -> System.getenv("SERVICEDESK_TEST_DB_USER"));
        properties.add("spring.datasource.password", () -> System.getenv("SERVICEDESK_TEST_DB_PASSWORD"));
    }
}
