package com.scorenow.scorenow_api.domain.match.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.scorenow.scorenow_api.domain.match.dto.request.EventViewSnapshotRequest;
import com.scorenow.scorenow_api.domain.match.dto.response.EventViewSnapshotApplyResponse;
import com.scorenow.scorenow_api.domain.match.service.AdminEventViewSnapshotService;
import com.scorenow.scorenow_api.global.dto.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("(dev | local) & !prod & !production")
@ConditionalOnProperty(name = "scorenow.observer.snapshot.enabled", havingValue = "true")
@RequestMapping("/api/v1/admin/matches/{matchId}/detail/event-view-snapshots")
@RequiredArgsConstructor
public class AdminEventViewSnapshotController {

    private final ObjectMapper objectMapper;
    private final AdminEventViewSnapshotService snapshotService;

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ApiResponse<EventViewSnapshotApplyResponse> apply(
            @PathVariable Long matchId,
            @RequestBody String body) {
        EventViewSnapshotRequest request = EventViewSnapshotRequest.parse(body, objectMapper);
        return ApiResponse.success(snapshotService.apply(matchId, request));
    }
}
