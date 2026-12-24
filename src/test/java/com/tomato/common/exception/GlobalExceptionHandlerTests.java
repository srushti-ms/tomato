package com.tomato.common.exception;

import com.tomato.common.exception.ApiException;
import com.tomato.common.exception.GlobalExceptionHandler;
import com.tomato.common.response.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class GlobalExceptionHandlerTests {
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new TestController())
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @Test
    void returnsSuccessEnvelope() throws Exception {
        mvc.perform(get("/test/success")).andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Request successful"));
    }

    @Test
    void returnsValidationErrors() throws Exception {
        mvc.perform(post("/test/validate").contentType("application/json").content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.path").value("/test/validate"))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.validationErrors[0].field").value("name"));
    }

    @Test
    void returnsExpectedStatuses() throws Exception {
        for (var entry : Map.of("missing", 404, "unauthorized", 401, "forbidden", 403,
                "conflict", 409, "unexpected", 500).entrySet()) {
            mvc.perform(get("/test/" + entry.getKey()))
                    .andExpect(status().is(entry.getValue()))
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.path").value("/test/" + entry.getKey()));
        }
    }

    record Request(@NotBlank String name) {}

    @RestController
    @RequestMapping("/test")
    static class TestController {
        @GetMapping("/success")
        ApiResponse<Map<String, Object>> success() { return ApiResponse.success(Map.of()); }

        @PostMapping("/validate")
        void validate(@Valid @RequestBody Request request) {}

        @GetMapping("/{kind}")
        void fail(@PathVariable String kind) {
            throw switch (kind) {
                case "missing" -> ApiException.notFound("Resource not found");
                case "unauthorized" -> ApiException.unauthorized("Unauthorized");
                case "forbidden" -> ApiException.forbidden("Forbidden");
                case "conflict" -> ApiException.conflict("Conflict");
                default -> new IllegalStateException("Internal detail");
            };
        }
    }
}
