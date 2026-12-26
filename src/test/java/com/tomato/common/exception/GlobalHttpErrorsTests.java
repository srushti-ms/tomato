package com.tomato.common.exception;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class GlobalHttpErrorsTests {
    private final org.springframework.test.web.servlet.MockMvc mvc = MockMvcBuilders
            .standaloneSetup(new Controller()).setControllerAdvice(new GlobalExceptionHandler()).build();

    @Test void preservesAllowHeaderForUnsupportedMethod() throws Exception {
        mvc.perform(get("/sample/submit")).andExpect(status().isMethodNotAllowed())
                .andExpect(header().string("Allow", "POST"))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.path").value("/sample/submit"));
    }

    @Test void rejectsUnsupportedMediaAndMalformedJson() throws Exception {
        mvc.perform(post("/sample/submit").contentType(MediaType.TEXT_PLAIN).content("hello"))
                .andExpect(status().isUnsupportedMediaType()).andExpect(jsonPath("$.success").value(false));
        mvc.perform(post("/sample/submit").contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest());
    }

    @Test void rejectsInvalidUuidAndMissingFields() throws Exception {
        mvc.perform(get("/sample/id/not-a-uuid")).andExpect(status().isBadRequest());
        mvc.perform(post("/sample/submit").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.validationErrors[0].field").value("name"));
    }

    @Test void mapsDependencyAndConflictFailures() throws Exception {
        mvc.perform(get("/sample/conflict")).andExpect(status().isConflict());
        mvc.perform(get("/sample/unavailable")).andExpect(status().isServiceUnavailable());
    }

    record Input(@NotBlank String name) {}
    @RestController @RequestMapping("/sample")
    static class Controller {
        @PostMapping(value="/submit", consumes="application/json")
        void submit(@Valid @RequestBody Input input) {}
        @GetMapping("/id/{id}") void id(@PathVariable UUID id) {}
        @GetMapping("/conflict") void conflict() { throw new org.springframework.dao.DataIntegrityViolationException("detail"); }
        @GetMapping("/unavailable") void unavailable() {
            throw new org.springframework.data.redis.RedisConnectionFailureException("detail");
        }
    }
}