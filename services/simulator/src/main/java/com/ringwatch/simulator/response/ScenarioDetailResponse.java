package com.ringwatch.simulator.response;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.ringwatch.simulator.request.StartScenarioRequest;

import java.util.List;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record ScenarioDetailResponse(
        ScenarioResponse scenario,
        StartScenarioRequest config,
        List<GroundTruthRingResponse> groundTruthRings,
        List<HardNegativeGroupResponse> hardNegativeGroups
) {
}

