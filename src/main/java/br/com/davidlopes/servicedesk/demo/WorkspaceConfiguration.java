package br.com.davidlopes.servicedesk.demo;

import java.sql.Connection;
import java.sql.SQLException;
import javax.sql.DataSource;

import org.hibernate.context.spi.CurrentTenantIdentifierResolver;
import org.hibernate.engine.jdbc.connections.spi.MultiTenantConnectionProvider;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration(proxyBeanMethods = false)
@Profile("workspace-demo")
@EnableScheduling
class WorkspaceConfiguration {
    @Bean
    FlywayMigrationStrategy dedicatedDatabase(DataSource source, Environment environment) {
        return flyway -> {
            if (!environment.acceptsProfiles(Profiles.of("public-demo & !local & !demo-local & !provision-user")))
                throw new IllegalStateException("Workspace demo requires only the public demo runtime profiles");
            try (var connection = source.getConnection();
                    var statement = connection.createStatement();
                    var result = statement.executeQuery("SELECT current_database()")) {
                if (!result.next() || !result.getString(1).equals("servicedesk_public_demo")) {
                    throw new IllegalStateException("Workspace demo requires the dedicated servicedesk_public_demo database");
                }
            } catch (SQLException error) {
                throw new IllegalStateException("Cannot verify demo database", error);
            }
            flyway.migrate();
        };
    }

    @Bean
    HibernatePropertiesCustomizer workspaceTenancy(DataSource source) {
        return properties -> {
            properties.put("hibernate.multi_tenant_connection_provider", new SchemaConnections(source));
            properties.put("hibernate.tenant_identifier_resolver", new CurrentTenantIdentifierResolver<String>() {
                public String resolveCurrentTenantIdentifier() { return WorkspaceScope.schema(); }
                public boolean validateExistingCurrentSessions() { return true; }
            });
        };
    }

    private record SchemaConnections(DataSource source) implements MultiTenantConnectionProvider<String> {
        public Connection getAnyConnection() throws SQLException { return getConnection(WorkspaceScope.BASE); }
        public void releaseAnyConnection(Connection connection) throws SQLException { connection.close(); }
        public Connection getConnection(String schema) throws SQLException {
            if (!schema.equals(WorkspaceScope.BASE) && !schema.matches("sd_ws_[0-9a-f]{32}")) {
                throw new SQLException("Invalid tenant schema");
            }
            Connection connection = source.getConnection();
            try {
                connection.setSchema(schema);
                return connection;
            } catch (SQLException failure) {
                connection.close();
                throw failure;
            }
        }
        public void releaseConnection(String schema, Connection connection) throws SQLException {
            try { connection.setSchema(WorkspaceScope.BASE); }
            finally { connection.close(); }
        }
        public boolean supportsAggressiveRelease() { return false; }
        public boolean isUnwrappableAs(Class<?> type) { return type.isInstance(this); }
        public <T> T unwrap(Class<T> type) { return type.cast(this); }
    }
}
