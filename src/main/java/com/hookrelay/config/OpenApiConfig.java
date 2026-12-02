package com.hookrelay.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI hookRelayOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("HookRelay Webhook Delivery Platform API")
                        .version("1.0.0")
                        .description("Event-driven webhook registration, outbox event ingestion, and delivery tracking API")
                        .contact(new Contact().name("HookRelay Backend Team")));
    }
}
