package com.assetpulse.asset.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import org.springframework.context.annotation.Configuration;

@Configuration
@OpenAPIDefinition(
        info = @Info(
                title = "AssetPulse — Asset & Portfolio Service API",
                version = "v1",
                description = "Normalized EUR asset pricing and BigDecimal portfolio tracking microservice"
        )
)
public class OpenApiConfig {
}
