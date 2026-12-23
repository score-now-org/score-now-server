package com.scorenow.scorenow_api.domain.match.controller;

import com.scorenow.scorenow_api.domain.admin.member.component.AdminTokenStore;
import com.scorenow.scorenow_api.domain.match.service.AdminMatchService;
import com.scorenow.scorenow_api.domain.match.service.BaseballAdminMatchDetailService;
import com.scorenow.scorenow_api.domain.match.service.FootballAdminMatchDetailService;
import com.scorenow.scorenow_api.domain.user.jwt.JwtProvider;
import com.scorenow.scorenow_api.domain.user.repository.UserRepository;
import com.scorenow.scorenow_api.global.config.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.data.mongodb.core.mapping.MongoMappingContext;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({AdminMatchDetailController.class, BaseballAdminMatchDetailController.class, AdminMatchController.class})
@Import(SecurityConfig.class)
class AdminMatchDetailSecurityTest {
    private static final String MATCH = "/api/v1/admin/matches/42";
    private static final String ADMIN_TOKEN = "00000000-0000-0000-0000-000000000001";

    @Autowired private MockMvc mvc;
    @MockBean private FootballAdminMatchDetailService football;
    @MockBean private BaseballAdminMatchDetailService baseball;
    @MockBean private AdminMatchService matches;
    @MockBean private AdminTokenStore adminTokens;
    @MockBean private JwtProvider jwt;
    @MockBean private UserRepository users;
    @MockBean private JpaMetamodelMappingContext jpa;
    @MockBean(name = "mongoMappingContext") private MongoMappingContext mongo;

    @ParameterizedTest
    @ValueSource(strings = {"/detail", "/detail/baseball"})
    void 관리자_권한_없이_상세를_읽거나_종료할_수_없다(String path) throws Exception {
        mvc.perform(get(MATCH + path)).andExpect(status().isUnauthorized());
        mvc.perform(put(MATCH + path + "/status").header("Authorization", "Bearer ordinary-user-jwt")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"ENDED\"}"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(football, baseball, matches);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "/detail/score | {\"homeScore\":-1,\"awayScore\":0}",
            "/detail/baseball/inning-scores | {\"inningScores\":[{\"inningNumber\":10,\"homeScore\":-1}]}",
            "/detail/football/shoot-out-score | {\"homeShootOutScore\":2,\"awayShootOutScore\":-1}"
    })
    void 관리자도_음수_득점을_저장할_수_없다(String path, String body) throws Exception {
        when(adminTokens.isValid(ADMIN_TOKEN)).thenReturn(true);
        mvc.perform(put(MATCH + path).header("Authorization", "Bearer " + ADMIN_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(football, baseball, matches);
    }

    @Test
    void 일반_수정도_음수_득점을_거절한다() throws Exception {
        when(adminTokens.isValid(ADMIN_TOKEN)).thenReturn(true);
        mvc.perform(patch(MATCH).header("Authorization", "Bearer " + ADMIN_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"homeScore\":-1}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(matches);
    }
}
