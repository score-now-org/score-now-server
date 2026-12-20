package com.scorenow.scorenow_api.domain.match.realtime;

import com.scorenow.scorenow_api.domain.match.controller.MatchRealtimeController;
import com.scorenow.scorenow_api.domain.sport.model.SportCode;
import com.scorenow.scorenow_api.global.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MatchRealtimeSubscriptionTest {
    private final MatchSseEmitterRegistry registry = new MatchSseEmitterRegistry();
    private final MatchRealtimeController controller = new MatchRealtimeController(registry);
    private final ApplicationEventPublisher internalEvents = mock(ApplicationEventPublisher.class);
    private final MatchRealtimeEventPublisher publisher = new MatchRealtimeEventPublisher(registry, internalEvents);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(controller).build();

    @Test
    void 기존과_신규_구독을_분리하고_신규_한_연결에서_두_종목을_받는다() throws Exception {
        var legacy = subscribe("events", "1");
        var changes = subscribe("changes", "1,2,1");
        var other = subscribe("changes", "3");
        publisher.publishScoreChanged(1L, 2, 1);
        publisher.publishMatchChanged(1L, SportCode.FOOTBALL, Collections.singletonMap("clock", null));
        publisher.publishMatchChanged(2L, SportCode.BASEBALL, Map.of("inning", "BOTTOM_3"));
        registry.sendPingToAll();

        assertThat(legacy.getContentAsString()).contains("event:CONNECTED", "event:SCORE_CHANGED", "event:PING")
                .doesNotContain("event:MATCH_CHANGED");
        assertThat(changes.getContentAsString()).contains("event:CONNECTED", "event:MATCH_CHANGED", "event:PING",
                        "\"matchIds\":[1,2]", "\"sportCode\":\"FOOTBALL\"", "\"sportCode\":\"BASEBALL\"",
                        "\"clock\":null", "\"publishedAt\"")
                .doesNotContain("event:SCORE_CHANGED");
        assertThat(other.getContentAsString()).contains("event:CONNECTED", "event:PING")
                .doesNotContain("event:MATCH_CHANGED");
        verify(internalEvents, times(1)).publishEvent(any(Object.class));
    }

    @Test
    void 두_경로는_동일한_경기_ID_제약을_적용한다() {
        for (List<Long> ids : List.of(List.<Long>of(), List.of(0L), List.of(-1L), Collections.nCopies(101, 1L))) {
            assertThatThrownBy(() -> controller.subscribe(ids)).isInstanceOf(BusinessException.class);
            assertThatThrownBy(() -> controller.subscribeChanges(ids)).isInstanceOf(BusinessException.class);
        }
    }

    private MockHttpServletResponse subscribe(String path, String ids) throws Exception {
        return mvc.perform(get("/api/v1/app/matches/" + path).param("matchIds", ids)
                        .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isOk())
                .andExpect(request().asyncStarted())
                .andReturn().getResponse();
    }
}
