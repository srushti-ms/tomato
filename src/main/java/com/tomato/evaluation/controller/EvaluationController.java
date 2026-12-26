package com.tomato.evaluation.controller;

import com.tomato.common.response.ApiResponse;
import com.tomato.evaluation.dto.EvaluationDtos.ActorRequest;
import com.tomato.evaluation.dto.EvaluationDtos.ActorResponse;
import com.tomato.evaluation.service.EvaluationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/eval")
public class EvaluationController {
    private final EvaluationService evaluation;

    public EvaluationController(EvaluationService evaluation) {
        this.evaluation = evaluation;
    }

    @PostMapping("/actors")
    @Operation(summary="Create evaluator actors")
    @ApiResponses({
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode="200",description="Actors created"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode="400",description="Invalid request"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode="404",description="Feature disabled"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode="503",description="Actor initialization failed")})
    public ApiResponse<ActorResponse> actors(@Valid @RequestBody ActorRequest request) {
        return ApiResponse.success(evaluation.actors(request));
    }
}
