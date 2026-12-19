package com.ringwatch.simulator.utils;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ringwatch.contracts.utils.ContractsJson;
import com.ringwatch.simulator.model.GroundTruthHardNegativeEntity;
import com.ringwatch.simulator.model.GroundTruthRingEntity;
import com.ringwatch.simulator.model.ScenarioEntity;
import com.ringwatch.simulator.request.StartScenarioRequest;
import com.ringwatch.simulator.response.GroundTruthRingResponse;
import com.ringwatch.simulator.response.HardNegativeGroupResponse;
import com.ringwatch.simulator.response.ScenarioResponse;

import java.util.List;
import java.util.Map;

public final class ScenarioMapper {

    private static final ObjectMapper MAPPER = ContractsJson.mapper();
    private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() {};
    private static final TypeReference<Map<String, List<String>>> IDENTIFIER_MAP = new TypeReference<>() {};

    public static String toJson(Object value) {
        try {
            return MAPPER.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize simulator metadata", e);
        }
    }

    public static StartScenarioRequest parseConfig(String json) {
        try {
            return MAPPER.readValue(json, StartScenarioRequest.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to parse stored StartScenarioRequest", e);
        }
    }

    public static List<String> parseStringList(String json) {
        try {
            return MAPPER.readValue(json, STRING_LIST);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to parse account ID list", e);
        }
    }

    public static Map<String, List<String>> parseIdentifierMap(String json) {
        try {
            return MAPPER.readValue(json, IDENTIFIER_MAP);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to parse shared identifier map", e);
        }
    }

    public static ScenarioResponse toScenarioResponse(
            ScenarioEntity entity,
            int ringCount,
            int hardNegativeCount
    ) {
        return new ScenarioResponse(
                entity.getId(),
                entity.getSeed(),
                entity.getStatus(),
                entity.getDeliveryMode(),
                entity.getEventsPerSecond(),
                entity.getTotalPlannedEvents(),
                entity.getEventsEmitted(),
                entity.getEventsFailed(),
                ringCount,
                hardNegativeCount,
                entity.getErrorMessage(),
                entity.getStartedAt(),
                entity.getFinishedAt()
        );
    }

    public static GroundTruthRingResponse toRingResponse(GroundTruthRingEntity entity) {
        return new GroundTruthRingResponse(
                entity.getRingId(),
                entity.getPattern(),
                entity.getAccountCount(),
                parseStringList(entity.getAccountIdsJson()),
                parseIdentifierMap(entity.getSharedIdentifiersJson()),
                entity.getCompletionEventId(),
                entity.getInjectedAt(),
                entity.getPatternCompletedAt()
        );
    }

    public static HardNegativeGroupResponse toHardNegativeResponse(GroundTruthHardNegativeEntity entity) {
        return new HardNegativeGroupResponse(
                entity.getGroupId(),
                entity.getNegativeType(),
                entity.getAccountCount(),
                parseStringList(entity.getAccountIdsJson()),
                parseIdentifierMap(entity.getSharedIdentifiersJson()),
                entity.getCreatedAt()
        );
    }

    private ScenarioMapper() {
    }
}

