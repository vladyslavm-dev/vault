package dev.vladyslavm.vault.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import java.util.List;

@Configuration
public class OpenApiConfig {

    // In prod, Caddy strips /backend before forwarding, so Swagger UI needs
    // the /backend server prefix to build correct "Try it out" URLs.
    @Bean
    public OpenAPI customOpenAPI(Environment env) {
        var openAPI = new OpenAPI()
                .info(new Info()
                        .title("Vault API")
                        .version("v1")
                        .description("High-security asset management with Four-Eyes dual control and tamper-evident audit trail."));

        if (!List.of(env.getActiveProfiles()).contains("dev")) {
            openAPI.servers(List.of(new Server().url("/backend")));
        }

        return openAPI;
    }
}
