package dev.vladyslavm.vault.integration;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;

// Singleton container pattern: starts once, shared across ALL integration test classes.
// No @Testcontainers/@Container — manual lifecycle avoids premature shutdown between classes.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
public abstract class IntegrationTestBase {

    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine")
            .withDatabaseName("vault_test")
            .withUsername("test")
            .withPassword("test");

    static {
        postgres.start();
    }

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        // Datasource — points to the Testcontainers-managed PostgreSQL instance
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");

        // JWT config for SecurityConfig to boot without errors
        registry.add("jwt.secret", () -> "TestOnlySecret_MustBeAtLeast32Characters_Long!!");
        registry.add("jwt.issuer", () -> "VaultTestApi");
        registry.add("jwt.audience", () -> "VaultTestApp");
        registry.add("jwt.access-expiry-minutes", () -> "15");
        registry.add("jwt.refresh-expiry-days", () -> "1");
        registry.add("security.password-pepper", () -> "TestOnlyPasswordPepper_AtLeast32Chars");

        registry.add("cors.allowed-origin", () -> "http://localhost:4200");
        registry.add("vault.rate-limit.enabled", () -> "false");
    }
}
