package com.ringwatch.simulator.service;

import com.ringwatch.simulator.request.EvaluateDetectionsRequest;
import com.ringwatch.simulator.request.StartScenarioRequest;
import com.ringwatch.simulator.response.PageResponse;
import com.ringwatch.simulator.response.ScenarioDetailResponse;
import com.ringwatch.simulator.response.ScenarioEvaluationResponse;
import com.ringwatch.simulator.response.ScenarioResponse;

public interface ScenarioService {

    ScenarioDetailResponse startScenario(StartScenarioRequest request);

    PageResponse<ScenarioResponse> listScenarios(int page, int size);

    ScenarioDetailResponse getScenario(String scenarioId);

    ScenarioResponse stopScenario(String scenarioId);

    ScenarioEvaluationResponse evaluateScenario(String scenarioId, EvaluateDetectionsRequest detectionsRequest);
}

