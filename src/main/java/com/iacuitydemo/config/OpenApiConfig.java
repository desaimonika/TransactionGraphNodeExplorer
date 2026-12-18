package com.iacuitydemo.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI graphExplorerOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Transaction Graph Node Explorer API")
                        .description("Explore a static, hierarchical transaction graph: node details, "
                                + "hierarchy level, parent chain, direct/nested children and their transactions, "
                                + "per-level subtree aggregates, and filtered children transactions.")
                        .version("v1"));
    }
}
