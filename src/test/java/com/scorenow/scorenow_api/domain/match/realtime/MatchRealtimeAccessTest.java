package com.scorenow.scorenow_api.domain.match.realtime;

import com.scorenow.scorenow_api.domain.admin.member.component.AdminTokenStore;
import com.scorenow.scorenow_api.domain.match.controller.MatchRealtimeController;
import com.scorenow.scorenow_api.domain.user.jwt.JwtProvider;
import com.scorenow.scorenow_api.domain.user.repository.UserRepository;
import com.scorenow.scorenow_api.global.config.SecurityConfig;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.data.mongodb.core.mapping.MongoMappingContext;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(MatchRealtimeController.class)
@Import({SecurityConfig.class, MatchSseEmitterRegistry.class})
class MatchRealtimeAccessTest {
    @Autowired private MockMvc mvc;
    @MockBean private AdminTokenStore tokens;
    @MockBean private JwtProvider jwt;
    @MockBean private UserRepository users;
    @MockBean private JpaMetamodelMappingContext jpa;
    @MockBean(name = "mongoMappingContext") private MongoMappingContext mongo;

    @ParameterizedTest
    @ValueSource(strings = {"events", "changes"})
    void 비로그인_앱은_구독하고_잘못된_ID는_거부된다(String path) throws Exception {
        var url = "/api/v1/app/matches/" + path;
        mvc.perform(get(url).param("matchIds", "3,4").accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isOk()).andExpect(request().asyncStarted());
        mvc.perform(get(url).param("matchIds", "-1"))
                .andExpect(status().isBadRequest());
    }
}
