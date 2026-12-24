package com.scorenow.scorenow_api.domain.match.service.sportdetail.synchronizer;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.*;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.api.BeforeEach;
import com.scorenow.scorenow_api.domain.match.repository.jpa.MatchRepository;
import com.scorenow.scorenow_api.domain.sport.repository.SportExternalMappingRepository;
import com.scorenow.scorenow_api.domain.sport.entity.SportExternalMapping;
import java.util.HashMap;
import java.util.Optional;
import java.util.Map;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.scorenow.scorenow_api.domain.match.document.MatchLineupDocument;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballDetail;
import com.scorenow.scorenow_api.domain.match.dto.sync.MatchDetailSyncSnapshot;
import com.scorenow.scorenow_api.domain.match.entity.Match;
import com.scorenow.scorenow_api.domain.common.enums.DataOrigin;
import com.scorenow.scorenow_api.domain.match.entity.MatchStatus;
import com.scorenow.scorenow_api.domain.match.redis.InplayRedisService;
import com.scorenow.scorenow_api.domain.match.repository.mongo.MatchLineupRepository;
import com.scorenow.scorenow_api.domain.match.service.MatchDetailService;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.normalizer.FootballDetailNormalizer;
import com.scorenow.scorenow_api.domain.sport.model.SportCode;
import com.scorenow.scorenow_api.external.betsapi.BetsApiClient;
import com.scorenow.scorenow_api.external.betsapi.dto.BetsFootballViewResponse;

@ExtendWith(MockitoExtension.class)
class FootballInplayMatchDetailSynchronizerTest {

	private FootballInplayMatchDetailSynchronizer synchronizer;

	@Mock
	private BetsApiClient betsApiClient;

	@Mock
	private MatchLineupRepository matchLineupRepository;

	@Mock
	private MatchDetailService matchDetailService;

	@Mock
	private InplayRedisService inplayRedisService;

	@Mock
	private FootballDetailNormalizer normalizer;

    @Mock
    private MatchRepository matchRepository;
    @Mock
    private SportExternalMappingRepository sports;
    private final Map<Long, Match> matchesById = new HashMap<>();

    @BeforeEach
    void setUp() {
        var batch = new MatchViewBatchSync(matchRepository, sports);
        synchronizer = new FootballInplayMatchDetailSynchronizer(betsApiClient, matchDetailService, normalizer, batch, matchLineupRepository, inplayRedisService);
        lenient().when(matchRepository.findAllById(any())).thenAnswer(invocation -> {
            Iterable<Long> ids = invocation.getArgument(0);
            var result = new ArrayList<Match>();
            ids.forEach(id -> result.add(matchesById.get(id)));
            return result;
        });
        lenient().when(sports.findByProviderAndApiSportId(DataOrigin.BETS, "1"))
                .thenReturn(Optional.of(SportExternalMapping.of(DataOrigin.BETS, "1", 10L)));
        lenient().when(matchDetailService.updateViewMatchDetail(any(), any())).thenReturn(true);
    }

	@ParameterizedTest
	@CsvSource({"0-0, 0, 0", "2-1, 2, 1", "2-, ,", "'', ,", ", ,", "-1-0, ,", "2-오류, ,"})
	void 원본_ss에서_완전한_점수_쌍만_동기화에_전달한다(String ss, Integer home, Integer away) {
		Match match = createMatch(1L, 10L, "api-1");
		BetsFootballViewResponse.ViewResult viewResult = createViewResult("api-1", false);
		viewResult.setSs(ss);
		given(betsApiClient.getFootballEventView("api-1")).willReturn(createResponse(viewResult));
		given(normalizer.normalize(viewResult)).willReturn(FootballDetail.empty());

		synchronizer.sync(SportCode.FOOTBALL, List.of(match));

		ArgumentCaptor<MatchDetailSyncSnapshot> captor = ArgumentCaptor.forClass(MatchDetailSyncSnapshot.class);
		verify(matchDetailService).updateViewMatchDetail(any(), captor.capture());
		assertThat(captor.getValue().homeScore()).isEqualTo(home);
		assertThat(captor.getValue().awayScore()).isEqualTo(away);
	}

    @ParameterizedTest
    @CsvSource({"0, 0", "10, 1", "11, 2"})
    void 종목별_경기_수에_맞춰_View만_호출한다(int targets, int calls) {
        var matches = createMatches(targets);
        if (calls > 0) {
            given(betsApiClient.getFootballEventView(anyString())).willReturn(createResponse());
        }
        synchronizer.sync(SportCode.FOOTBALL, matches);
        verify(betsApiClient, times(calls)).getFootballEventView(anyString());
        org.mockito.Mockito.verifyNoMoreInteractions(betsApiClient);
    }

	@Test
	@DisplayName("경기가 10개를 초과하면 View API를 10개 단위로 호출한다.")
	void sync_WhenMatchesExceedBatchSize_ThenCallApiInBatches() {
		List<Match> matches = createMatches(12);
		given(betsApiClient.getFootballEventView(anyString())).willReturn(createResponse());

		synchronizer.sync(SportCode.FOOTBALL, matches);

		verify(betsApiClient, times(2)).getFootballEventView(anyString());
		verify(betsApiClient).getFootballEventView(
			"api-1,api-2,api-3,api-4,api-5,api-6,api-7,api-8,api-9,api-10"
		);
		verify(betsApiClient).getFootballEventView("api-11,api-12");
	}

	@Test
	@DisplayName("일부 API 배치가 실패해도 다음 배치를 계속 호출한다.")
	void sync_WhenOneBatchFails_ThenContinueNextBatch() {
		List<Match> matches = createMatches(12);
		String firstBatch = "api-1,api-2,api-3,api-4,api-5,api-6,api-7,api-8,api-9,api-10";
		String secondBatch = "api-11,api-12";
		given(betsApiClient.getFootballEventView(firstBatch))
			.willThrow(new RuntimeException("외부 API 호출 중 Timeout 발생"));
		given(betsApiClient.getFootballEventView(secondBatch)).willReturn(createResponse());

		synchronizer.sync(SportCode.FOOTBALL, matches);

		verify(betsApiClient).getFootballEventView(firstBatch);
		verify(betsApiClient).getFootballEventView(secondBatch);
	}

	@Test
	@DisplayName("View API 응답에 경기 상세 정보가 없으면 해당 경기를 건너뛴다.")
	void sync_WhenMatchDetailIsMissing_ThenSkipMatch() {
		Match match = createMatch(1L, 10L, "api-1");
		given(betsApiClient.getFootballEventView("api-1")).willReturn(createResponse());

		synchronizer.sync(SportCode.FOOTBALL, List.of(match));

		verify(matchLineupRepository).findByIdIn(List.of(1L));
		verifyNoMoreInteractions(matchLineupRepository);
		verifyNoInteractions(normalizer, matchDetailService, inplayRedisService);
	}

	@Test
	@DisplayName("라인업 응답이 없으면 경기 상세를 저장하고 기본 라인업 생성을 요청한다.")
	void sync_WhenNoLineupProvided_ThenUpdateDetailAndEnqueueLineup() {
		Match match = createMatch(1L, 10L, "api-1");
		BetsFootballViewResponse.ViewResult viewResult = createViewResult("api-1", false);
		given(betsApiClient.getFootballEventView("api-1")).willReturn(createResponse(viewResult));
		given(normalizer.normalize(viewResult)).willReturn(FootballDetail.empty());

		synchronizer.sync(SportCode.FOOTBALL, List.of(match));

		ArgumentCaptor<MatchDetailSyncSnapshot> snapshotCaptor =
			ArgumentCaptor.forClass(MatchDetailSyncSnapshot.class);
		verify(matchDetailService).updateViewMatchDetail(any(), snapshotCaptor.capture());
		verify(matchLineupRepository).findByIdIn(List.of(1L));
		verifyNoMoreInteractions(matchLineupRepository);
		verify(inplayRedisService).markSeenAndEnqueue("1", "10");

		MatchDetailSyncSnapshot snapshot = snapshotCaptor.getValue();
		assertThat(snapshot.matchId()).isEqualTo(1L);
		assertThat(snapshot.sportCode()).isEqualTo(SportCode.FOOTBALL);
		assertThat(snapshot.homeScore()).isEqualTo(1);
		assertThat(snapshot.awayScore()).isZero();
		assertThat(snapshot.status()).isEqualTo(MatchStatus.IN_PLAY);
	}

	@Test
	@DisplayName("라인업 응답은 있지만 저장된 문서가 없으면 Redis 동기화 큐에 추가한다.")
	void sync_WhenLineupDocumentIsMissing_ThenEnqueueLineupSync() {
		Match match = createMatch(1L, 10L, "api-1");
		BetsFootballViewResponse.ViewResult viewResult = createViewResult("api-1", true);
		given(betsApiClient.getFootballEventView("api-1")).willReturn(createResponse(viewResult));
		given(matchLineupRepository.findByIdIn(List.of(1L))).willReturn(List.of());
		given(normalizer.normalize(viewResult)).willReturn(FootballDetail.empty());
		given(inplayRedisService.markSeenAndEnqueue("1", "10")).willReturn(true);

		synchronizer.sync(SportCode.FOOTBALL, List.of(match));

		verify(matchDetailService).updateViewMatchDetail(any(), any(MatchDetailSyncSnapshot.class));
		verify(inplayRedisService).markSeenAndEnqueue("1", "10");

	}

	@Test
	@DisplayName("라인업 문서가 있으면 기본 라인업을 다시 요청하지 않는다.")
	void sync_WhenLineupDocumentExists_ThenDoNotEnqueueLineup() {
		Match match = createMatch(1L, 10L, "api-1");
		BetsFootballViewResponse.ViewResult viewResult = createViewResult("api-1", true);
		MatchLineupDocument lineupDocument = MatchLineupDocument.create(1L, 10L, "api-1");
		given(betsApiClient.getFootballEventView("api-1")).willReturn(createResponse(viewResult));
		given(matchLineupRepository.findByIdIn(List.of(1L))).willReturn(List.of(lineupDocument));
		given(normalizer.normalize(viewResult)).willReturn(FootballDetail.empty());

		synchronizer.sync(SportCode.FOOTBALL, List.of(match));

		verify(matchDetailService).updateViewMatchDetail(any(), any(MatchDetailSyncSnapshot.class));
		verify(inplayRedisService, never()).markSeenAndEnqueue(anyString(), anyString());
	}

	@Test
	@DisplayName("한 경기의 상세 저장이 실패해도 다음 경기를 계속 처리한다.")
	void sync_WhenOneMatchUpdateFails_ThenContinueNextMatch() {
		Match firstMatch = createMatch(1L, 10L, "api-1");
		Match secondMatch = createMatch(2L, 10L, "api-2");
		BetsFootballViewResponse.ViewResult firstResult = createViewResult("api-1", false);
		BetsFootballViewResponse.ViewResult secondResult = createViewResult("api-2", false);
		given(betsApiClient.getFootballEventView("api-1,api-2"))
			.willReturn(createResponse(firstResult, secondResult));
		given(normalizer.normalize(any(BetsFootballViewResponse.ViewResult.class)))
			.willReturn(FootballDetail.empty());
		doAnswer(invocation -> {
			MatchDetailSyncSnapshot snapshot = invocation.getArgument(1);
			if (snapshot.matchId().equals(1L)) {
				throw new RuntimeException("DB Deadlock");
			}
			return true;
		}).when(matchDetailService).updateViewMatchDetail(any(), any(MatchDetailSyncSnapshot.class));

		synchronizer.sync(SportCode.FOOTBALL, List.of(firstMatch, secondMatch));

		verify(matchDetailService, times(2)).updateViewMatchDetail(any(), any(MatchDetailSyncSnapshot.class));
	}

	@Test
	@DisplayName("한 경기의 정규화가 실패해도 다음 경기를 계속 처리한다.")
	void sync_WhenOneMatchNormalizationFails_ThenContinueNextMatch() {
		Match firstMatch = createMatch(1L, 10L, "api-1");
		Match secondMatch = createMatch(2L, 10L, "api-2");
		BetsFootballViewResponse.ViewResult firstResult = createViewResult("api-1", false);
		BetsFootballViewResponse.ViewResult secondResult = createViewResult("api-2", false);
		given(betsApiClient.getFootballEventView("api-1,api-2"))
			.willReturn(createResponse(firstResult, secondResult));
		given(normalizer.normalize(firstResult)).willThrow(new RuntimeException("잘못된 응답"));
		given(normalizer.normalize(secondResult)).willReturn(FootballDetail.empty());

		synchronizer.sync(SportCode.FOOTBALL, List.of(firstMatch, secondMatch));

		verify(matchDetailService).updateViewMatchDetail(any(), any(MatchDetailSyncSnapshot.class));
	}

    @Test
    void 요청하지_않은_경기와_다른_종목_및_알_수_없는_상태를_건너뛴다() {
        Match first = createMatch(1L, 10L, "api-1");
        Match second = createMatch(2L, 10L, "api-2");
        var invalidStatus = createViewResult("api-1", false);
        invalidStatus.setTimeStatus("unknown");
        var wrongSport = createViewResult("api-2", false);
        wrongSport.setSportId("16");
        given(sports.findByProviderAndApiSportId(DataOrigin.BETS, "16"))
                .willReturn(Optional.of(SportExternalMapping.of(DataOrigin.BETS, "16", 20L)));
        given(betsApiClient.getFootballEventView("api-1,api-2"))
                .willReturn(createResponse(invalidStatus, wrongSport, createViewResult("api-3", false)));

        synchronizer.sync(SportCode.FOOTBALL, List.of(first, second));

        verifyNoInteractions(normalizer, matchDetailService, inplayRedisService);
        verify(betsApiClient).getFootballEventView("api-1,api-2");
        verifyNoMoreInteractions(betsApiClient);
    }

	private Match createMatch(Long id, Long sportId, String apiMatchId) {
		Match match = Match.builder().dataOrigin(DataOrigin.BETS)
			.id(id)
			.sportId(sportId)
			.apiMatchId(apiMatchId)
			.statusCode(MatchStatus.IN_PLAY)
			.build();
        matchesById.put(id, match);
        return match;
	}

	private List<Match> createMatches(int count) {
		List<Match> matches = new ArrayList<>();
		for (int i = 1; i <= count; i++) {
			matches.add(createMatch((long)i, 10L, "api-" + i));
		}
		return matches;
	}

	private BetsFootballViewResponse.ViewResult createViewResult(String id, boolean hasLineup) {
		BetsFootballViewResponse.ViewResult viewResult = new BetsFootballViewResponse.ViewResult();
		viewResult.setId(id);
		viewResult.setSportId("1");
		viewResult.setTimeStatus("1");
		viewResult.setSs("1-0");
		viewResult.setHasLineup(hasLineup ? 1 : 0);
		return viewResult;
	}

	private BetsFootballViewResponse createResponse(BetsFootballViewResponse.ViewResult... results) {
		BetsFootballViewResponse response = new BetsFootballViewResponse();
		response.setResults(List.of(results));
		return response;
	}
}
