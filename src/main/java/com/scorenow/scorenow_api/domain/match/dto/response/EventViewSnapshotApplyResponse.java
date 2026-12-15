package com.scorenow.scorenow_api.domain.match.dto.response;

public record EventViewSnapshotApplyResponse(
        Long matchId, String eventId, String snapshotId, String outcome, String reason
) {
}
