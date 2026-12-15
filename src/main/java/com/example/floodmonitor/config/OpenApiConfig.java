package com.example.floodmonitor.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI floodMonitorOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("FloodMonitor REST API (DEZSYS EK7.1)")
                        .version("2.0")
                        .description("Verteiltes Hochwasser-Fruehwarnsystem mit getrennten Messstations-Prozessen, "
                                + "Zentrale-Aggregation, seitenbasierter Paginierung & chronologischer Sortierung, "
                                + "JSON/XML Content Negotiation sowie rollenbasierter Zugriffskontrolle (VIEWER & ADMIN)."))
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth").addList("basicAuth"))
                .components(new Components()
                        .addSecuritySchemes("bearerAuth", new SecurityScheme()
                                .name("bearerAuth")
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("JWT Token aus POST /api/v1/auth/login"))
                        .addSecuritySchemes("basicAuth", new SecurityScheme()
                                .name("basicAuth")
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("basic")
                                .description("HTTP Basic Auth mit VIEWER- oder ADMIN-Zugangsdaten")));
    }
}