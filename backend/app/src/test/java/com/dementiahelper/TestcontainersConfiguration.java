package com.dementiahelper;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Real Postgres with PostGIS for integration tests. Test classes that import this are annotated
 * {@code @Testcontainers(disabledWithoutDocker = true)}, so they are skipped where Docker is missing and always run in
 * CI (DockerRequiredTest).
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    /**
     * The same image as deploy/compose.yml and production. One container for the whole test JVM, not a bean, so Spring
     * doesn't stop it when a context closes; Ryuk removes it when the JVM exits.
     */
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(
            DockerImageName.parse("postgis/postgis:18-3.6").asCompatibleSubstituteFor("postgres"))
            .withCommand("postgres", "-c", "max_connections=500");

    private static final AtomicInteger DATABASES = new AtomicInteger();

    private static synchronized void startOnce() {
        if (!POSTGRES.isRunning()) {
            POSTGRES.start();
        }
    }

    private static String newDatabase() {
        String name = "ctx_" + DATABASES.incrementAndGet();
        try (Connection c = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
                Statement s = c.createStatement()) {
            s.execute("create database " + name);
        } catch (SQLException e) {
            throw new IllegalStateException("Could not create test database " + name, e);
        }
        return name;
    }

    @Bean
    DynamicPropertyRegistrar containerProperties() {
        return registry -> {
            startOnce();
            // Each Spring context gets its own database in the shared server, so tests still start from empty tables.
            String database = newDatabase();
            registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl().replace("/" + POSTGRES.getDatabaseName(), "/" + database));
            registry.add("spring.datasource.username", POSTGRES::getUsername);
            registry.add("spring.datasource.password", POSTGRES::getPassword);
        };
    }
}
