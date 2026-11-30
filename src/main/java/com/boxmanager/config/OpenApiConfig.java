package com.boxmanager.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.parameters.HeaderParameter;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Arrays;

/**
 * Swagger UI setup. An API call identifies the acting user either with HTTP Basic (the
 * "Authorize" button) or with the X-User-Id header, which is shown on every endpoint that needs it.
 */
@Configuration
public class OpenApiConfig {

    private static final String BASIC_AUTH = "basicAuth";

    static {
        // The @ActingUser Long parameter is not a query parameter; hide it and document the header instead.
        SpringDocUtils.getConfig().addAnnotationsToIgnore(ActingUser.class);
    }

    @Bean
    public OpenAPI boxManagerOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("BoxManager API")
                        .version("1.0.0")
                        .description("HYROX and strength gym management. Identify the acting staff user with "
                                + "HTTP Basic (username/password). The " + ActingUserArgumentResolver.HEADER
                                + " header (user id) only works if boxmanager.api.allow-user-id-header=true. "
                                + "See the README for one user per role."))
                .components(new Components().addSecuritySchemes(BASIC_AUTH,
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("basic")))
                .addSecurityItem(new SecurityRequirement().addList(BASIC_AUTH));
    }

    @Bean
    public OperationCustomizer actingUserHeader() {
        return (operation, handlerMethod) -> {
            boolean needsActor = Arrays.stream(handlerMethod.getMethodParameters())
                    .anyMatch(parameter -> parameter.hasParameterAnnotation(ActingUser.class));
            if (needsActor) {
                operation.addParametersItem(new HeaderParameter()
                        .name(ActingUserArgumentResolver.HEADER)
                        .required(false)
                        .description("Id of the acting user. Only works when boxmanager.api.allow-user-id-header=true "
                                + "(off by default); otherwise use HTTP Basic")
                        .schema(new IntegerSchema()));
            }
            return operation;
        };
    }
}
