package com.ringwatch.simulator.controller;

import com.ringwatch.simulator.request.EvaluateDetectionsRequest;
import com.ringwatch.simulator.request.StartScenarioRequest;
import com.ringwatch.simulator.response.PageResponse;
import com.ringwatch.simulator.response.ScenarioDetailResponse;
import com.ringwatch.simulator.response.ScenarioEvaluationResponse;
import com.ringwatch.simulator.response.ScenarioResponse;
import com.ringwatch.simulator.service.ScenarioService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Simulator control and ground-truth evaluation endpoints (spec §10, §11).
 */
@RestController
@RequestMapping("/v1/sim/scenarios")
public class ScenarioController {

    private final ScenarioService scenarioService;

    public ScenarioController(ScenarioService scenarioService) {
        this.scenarioService = scenarioService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ScenarioDetailResponse startScenario(
            @Valid @RequestBody(required = false) StartScenarioRequest request
    ) {
        return scenarioService.startScenario(request);
    }

    @GetMapping
    public PageResponse<ScenarioResponse> listScenarios(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return scenarioService.listScenarios(page, size);
    }

    @GetMapping("/{id}")
    public ScenarioDetailResponse getScenario(@PathVariable("id") String scenarioId) {
        return scenarioService.getScenario(scenarioId);
    }

    @PostMapping("/{id}/stop")
    public ScenarioResponse stopScenario(@PathVariable("id") String scenarioId) {
        return scenarioService.stopScenario(scenarioId);
    }

    @GetMapping("/{id}/evaluation")
    public ScenarioEvaluationResponse getEvaluation(@PathVariable("id") String scenarioId) {
        return scenarioService.evaluateScenario(scenarioId, null);
    }

    @PostMapping("/{id}/evaluation")
    public ScenarioEvaluationResponse evaluateDetections(
            @PathVariable("id") String scenarioId,
            @Valid @RequestBody EvaluateDetectionsRequest request
    ) {
        return scenarioService.evaluateScenario(scenarioId, request);
    }
}

