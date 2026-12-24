package com.scorenow.scorenow_api.domain.match.service.sportdetail.synchronizer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.scorenow.scorenow_api.domain.match.entity.Match;
import com.scorenow.scorenow_api.domain.match.repository.jpa.MatchRepository;
import com.scorenow.scorenow_api.domain.sport.entity.SportExternalMapping;
import com.scorenow.scorenow_api.domain.sport.model.SportCode;
import com.scorenow.scorenow_api.domain.sport.repository.SportExternalMappingRepository;
import com.scorenow.scorenow_api.external.betsapi.BetsApiClient;
import com.scorenow.scorenow_api.external.betsapi.BetsApiProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static com.scorenow.scorenow_api.domain.common.enums.DataOrigin.BETS;
import static com.scorenow.scorenow_api.domain.match.entity.MatchStatus.IN_PLAY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@ExtendWith(OutputCaptureExtension.class)
class MatchViewHttpTest {
    @Test
    void 요청_실패와_응답_누락_후에도_View만_호출하며_인증과_본문을_로그에_남기지_않는다(CapturedOutput output) {
        var http = new RestTemplate();
        var server = MockRestServiceServer.bindTo(http).build();
        var props = new BetsApiProperties();
        props.setBaseUrl("https://bets.example");
        props.setToken("fixture-token-do-not-log");
        var bets = new BetsApiClient(http, props, new ObjectMapper());
        var matches = mock(MatchRepository.class);
        var sports = mock(SportExternalMappingRepository.class);
        var batch = new MatchViewBatchSync(matches, sports);

        Match first = match(1L);
        Match second = match(2L);
        when(matches.findAllById(any())).thenReturn(List.of(first, second), List.of(first, second), List.of(second));
        when(sports.findByProviderAndApiSportId(BETS, "1"))
                .thenReturn(Optional.of(SportExternalMapping.of(BETS, "1", 10L)));

        String url = "https://bets.example/v1/event/view?token=fixture-token-do-not-log&event_id=";
        server.expect(requestTo(url + "1,2")).andRespond(withServerError().body("fixture-raw-body-do-not-log"));
        server.expect(requestTo(url + "1,2")).andRespond(withSuccess("""
                {"results":[{"id":"1","sport_id":"1","time_status":"3"},
                            {"id":"3","sport_id":"1","time_status":"3"}]}
                """, MediaType.APPLICATION_JSON));
        server.expect(requestTo(url + "2")).andRespond(withSuccess("""
                {"results":[{"id":"2","sport_id":"1","time_status":"3"}]}
                """, MediaType.APPLICATION_JSON));

        var applied = new ArrayList<Long>();
        for (var targets : List.of(List.of(first, second), List.of(first, first, second), List.of(second))) {
            batch.sync(SportCode.FOOTBALL, targets, ids -> bets.getFootballEventView(ids).getResults(),
                    result -> result.getId(), result -> result.getSportId(), result -> result.getTimeStatus(),
                    (request, result) -> applied.add(request.matchId()));
        }
        assertThat(applied).containsExactly(1L, 2L);
        server.verify();
        assertThat(output.getAll()).doesNotContain("fixture-token-do-not-log", "fixture-raw-body-do-not-log");
    }

    private Match match(long id) {
        return Match.builder().id(id).apiMatchId(Long.toString(id)).sportId(10L)
                .dataOrigin(BETS).statusCode(IN_PLAY).build();
    }
}
