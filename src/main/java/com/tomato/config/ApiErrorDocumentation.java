package com.tomato.config;

import com.tomato.common.response.ErrorResponse;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class ApiErrorDocumentation {
    @Bean
    OpenApiCustomizer standardErrorResponses() {
        return api -> {
            if (api.getComponents() == null) api.setComponents(new Components());
            ModelConverters.getInstance().read(ErrorResponse.class)
                    .forEach((name, schema) -> api.getComponents().addSchemas(name, schema));
            if (api.getPaths() == null) return;
            api.getPaths().forEach((path, item) -> item.readOperationsMap().forEach((method, operation) -> {
                if (!path.startsWith("/api/")) return;
                add(operation.getResponses(), "400", "Invalid request");
                add(operation.getResponses(), "405", "HTTP method not supported");
                add(operation.getResponses(), "500", "Unexpected server error");
                if (path.contains("{")) add(operation.getResponses(), "404", "Resource not found");
                if (operation.getRequestBody() != null)
                    add(operation.getResponses(), "415", "Unsupported media type");
                if (method == io.swagger.v3.oas.models.PathItem.HttpMethod.POST
                        || method == io.swagger.v3.oas.models.PathItem.HttpMethod.PUT
                        || method == io.swagger.v3.oas.models.PathItem.HttpMethod.PATCH
                        || method == io.swagger.v3.oas.models.PathItem.HttpMethod.DELETE)
                    add(operation.getResponses(), "409", "Conflicting resource state");
            }));
        };
    }

    private static void add(io.swagger.v3.oas.models.responses.ApiResponses responses, String code, String description) {
        if (responses == null || responses.containsKey(code)) return;
        var schema = new Schema<>().$ref("#/components/schemas/ErrorResponse");
        responses.addApiResponse(code, new ApiResponse().description(description)
                .content(new Content().addMediaType("application/json", new MediaType().schema(schema))));
    }
}
