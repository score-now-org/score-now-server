package com.scorenow.scorenow_api.domain.match.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.scorenow.scorenow_api.domain.admin.member.component.AdminTokenStore;
import com.scorenow.scorenow_api.domain.match.dto.response.EventViewSnapshotApplyResponse;
import com.scorenow.scorenow_api.domain.match.service.AdminEventViewSnapshotService;
import com.scorenow.scorenow_api.domain.user.jwt.JwtProvider;
import com.scorenow.scorenow_api.domain.user.repository.UserRepository;
import com.scorenow.scorenow_api.global.config.SecurityConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.data.mongodb.core.mapping.MongoMappingContext;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AdminEventViewSnapshotController.class,
        properties = "scorenow.observer.snapshot.enabled=true")
@Import(SecurityConfig.class)
@ActiveProfiles("local")
class AdminEventViewSnapshotControllerTest extends EventViewSnapshotMvcTest {

    @Test
    void 배치의_정수_ID를_문자열과_대조해_선택한_경기를_전달한다() throws Exception {
        when(service.apply(eq(42L), argThat(request -> request.eventId().equals("1324")
                && request.result().path("ss").asText().equals("2-1"))))
                .thenReturn(new EventViewSnapshotApplyResponse(42L, "1324", "capture-1", "applied", null));

        mvc.perform(asAdmin(requestBody()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.matchId").value(42))
                .andExpect(jsonPath("$.data.eventId").value("1324"))
                .andExpect(jsonPath("$.data.snapshotId").value("capture-1"))
                .andExpect(jsonPath("$.data.outcome").value("applied"));
    }

    @Test
    void 관리자_토큰이_없는_요청과_일반_사용자_토큰을_차단한다() throws Exception {
        mvc.perform(snapshotRequest(requestBody())).andExpect(status().isUnauthorized());
        mvc.perform(snapshotRequest(requestBody()).header("Authorization", "Bearer ordinary-user-jwt"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "eventId", "snapshotId", "capturedAt", "rawResponse"
    })
    void 빠진_필수_필드를_거절한다(String field) throws Exception {
        ObjectNode body = requestBody();
        body.remove(field);
        assertBadRequest(body);
    }

    @Test
    void ID와_시각의_JSON_타입과_시각의_시간대를_검사한다() throws Exception {
        assertBadRequest(requestBody().put("eventId", 1324));
        assertBadRequest(requestBody().put("snapshotId", true));
        assertBadRequest(requestBody().put("snapshotId", " "));
        assertBadRequest(requestBody().put("capturedAt", 1000));
        assertBadRequest(requestBody().put("capturedAt", "2026-11-05T18:30:00"));
        assertBadRequest(requestBody().set("rawResponse", mapper.readTree("{\"results\":[]}")));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{", "[]", "{\"results\":{}}", "{\"results\":[]}", "{\"results\":[null]}",
            "{\"results\":[]} {}",
            "{\"results\":[{\"id\":1324.0,\"time_status\":1}]}",
            "{\"results\":[{\"id\":1324,\"time_status\":1},{\"id\":\"1324\",\"time_status\":1}]}",
            "{\"results\":[{\"id\":1324}]}",
            "{\"results\":[{\"id\":1324,\"time_status\":\"unknown\"}]}"
    })
    void 잘못된_배치와_선택_조건을_거절한다(String rawResponse) throws Exception {
        assertBadRequest(requestBody().put("rawResponse", rawResponse));
    }

    @Test
    void 잘못된_요청_본문과_콘텐츠_형식을_거절한다() throws Exception {
        mvc.perform(asAdmin(requestBody()).content("{} {}")).andExpect(status().isBadRequest());
        mvc.perform(asAdmin(requestBody()).contentType(MediaType.TEXT_PLAIN))
                .andExpect(status().isUnsupportedMediaType());
        verifyNoInteractions(service);
    }

    private void assertBadRequest(ObjectNode body) throws Exception {
        mvc.perform(asAdmin(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.message").isNotEmpty());
        verifyNoInteractions(service);
    }
}

@WebMvcTest(AdminEventViewSnapshotController.class)
@Import(SecurityConfig.class)
@ActiveProfiles("dev")
class DisabledEventViewSnapshotControllerTest extends EventViewSnapshotMvcTest {

    @Test
    void 설정을_켜지_않으면_개발_환경에서도_경로가_없다() throws Exception {
        assertUnavailable();
    }
}

@WebMvcTest(controllers = AdminEventViewSnapshotController.class,
        properties = "scorenow.observer.snapshot.enabled=true")
@Import(SecurityConfig.class)
@ActiveProfiles("prod")
class ProductionEventViewSnapshotControllerTest extends EventViewSnapshotMvcTest {

    @Test
    void 개발_외_환경은_설정을_켜도_경로가_없다() throws Exception {
        assertUnavailable();
    }
}

abstract class EventViewSnapshotMvcTest {
    private static final String TOKEN = "00000000-0000-0000-0000-000000000001";
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @MockBean AdminEventViewSnapshotService service;
    @MockBean AdminTokenStore adminTokens;
    @MockBean JwtProvider jwt;
    @MockBean UserRepository users;
    @MockBean JpaMetamodelMappingContext jpa;
    @MockBean(name = "mongoMappingContext") MongoMappingContext mongo;

    @BeforeEach
    void registerAdminToken() {
        when(adminTokens.isValid(TOKEN)).thenReturn(true);
    }

    ObjectNode requestBody() throws Exception {
        try (var input = getClass().getResourceAsStream("/event-view-snapshots/football.json")) {
            return mapper.createObjectNode()
                    .put("eventId", "1324")
                    .put("snapshotId", "capture-1")
                    .put("capturedAt", "2026-11-05T18:30:00+09:00")
                    .put("rawResponse", new String(input.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
        }
    }

    MockHttpServletRequestBuilder asAdmin(ObjectNode requestBody) {
        return snapshotRequest(requestBody).header("Authorization", "Bearer " + TOKEN);
    }

    MockHttpServletRequestBuilder snapshotRequest(ObjectNode requestBody) {
        return post("/api/v1/admin/matches/42/detail/event-view-snapshots")
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestBody.toString());
    }

    void assertUnavailable() throws Exception {
        mvc.perform(asAdmin(requestBody())).andExpect(status().isNotFound());
        verifyNoInteractions(service);
    }
}
