package com.scorenow.scorenow_api.domain.match.dto.request;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.scorenow.scorenow_api.domain.match.entity.MatchStatus;
import com.scorenow.scorenow_api.global.exception.BusinessException;
import com.scorenow.scorenow_api.global.exception.ErrorCode;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;

public record EventViewSnapshotRequest(
        String eventId, String snapshotId, Instant capturedAt, JsonNode result, MatchStatus status
) {
    public static EventViewSnapshotRequest parse(String body, ObjectMapper mapper) {
        JsonNode request = readJson(body, mapper, "요청 본문이 올바른 JSON이 아닙니다.");
        String eventId = requiredText(request, "eventId");
        String snapshotId = requiredText(request, "snapshotId");
        Instant capturedAt = parseCapturedAt(requiredText(request, "capturedAt"));
        String rawResponse = requiredText(request, "rawResponse");

        JsonNode results = readJson(rawResponse, mapper, "rawResponse가 올바른 JSON이 아닙니다.").path("results");
        if (!results.isArray()) {
            throw invalid("rawResponse에는 results 배열이 있어야 합니다.");
        }

        JsonNode selected = null;
        for (JsonNode candidate : results) {
            if (eventId.equals(identifier(candidate.path("id")))) {
                if (selected != null) {
                    throw invalid("results에 eventId가 일치하는 항목이 둘 이상 있습니다.");
                }
                selected = candidate;
            }
        }
        if (selected == null) {
            throw invalid("results에 eventId가 일치하는 항목이 없습니다.");
        }

        String statusCode = identifier(selected.path("time_status"));
        MatchStatus status = MatchStatus.fromCode(statusCode);
        if (!status.getCode().equals(statusCode)) {
            throw invalid("선택한 항목의 time_status가 누락되었거나 지원되지 않습니다.");
        }
        return new EventViewSnapshotRequest(eventId, snapshotId, capturedAt, selected, status);
    }

    private static String identifier(JsonNode value) {
        return value.isTextual() || value.isIntegralNumber() ? value.asText() : null;
    }

    private static JsonNode readJson(String json, ObjectMapper mapper, String message) {
        try {
            return mapper.reader().with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readTree(json);
        } catch (JsonProcessingException e) {
            throw invalid(message);
        }
    }

    private static String requiredText(JsonNode request, String field) {
        JsonNode value = request.path(field);
        if (!value.isTextual() || value.textValue().isBlank()) {
            throw invalid(field + "에 비어 있지 않은 문자열을 입력해야 합니다.");
        }
        return value.textValue();
    }

    private static Instant parseCapturedAt(String value) {
        try {
            return OffsetDateTime.parse(value).toInstant();
        } catch (DateTimeParseException e) {
            throw invalid("capturedAt에는 시간대가 포함된 ISO 8601 시각을 입력해야 합니다.");
        }
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(ErrorCode.INVALID_PARAMETER, message);
    }
}
