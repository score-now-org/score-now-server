package com.scorenow.scorenow_api.domain.match.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.scorenow.scorenow_api.domain.common.enums.DataOrigin;
import com.scorenow.scorenow_api.domain.league.entity.LeagueExternalMapping;
import com.scorenow.scorenow_api.domain.league.repository.LeagueExternalMappingRepository;
import com.scorenow.scorenow_api.domain.match.document.MatchDetailDocument;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball.BaseballMatchState;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballDetail;
import com.scorenow.scorenow_api.domain.match.dto.request.EventViewSnapshotRequest;
import com.scorenow.scorenow_api.domain.match.dto.response.EventViewSnapshotApplyResponse;
import com.scorenow.scorenow_api.domain.match.dto.sync.MatchDetailSyncSnapshot;
import com.scorenow.scorenow_api.domain.match.entity.Match;
import com.scorenow.scorenow_api.domain.match.entity.MatchStatus;
import com.scorenow.scorenow_api.domain.match.repository.MatchDetailRepository;
import com.scorenow.scorenow_api.domain.match.repository.jpa.MatchRepository;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.normalizer.BaseballDetailNormalizer;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.result.FootballViewResultPolicy;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.synchronizer.AutomaticBetsViewSnapshotMapper;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.normalizer.FootballDetailNormalizer;
import com.scorenow.scorenow_api.domain.sport.entity.SportExternalMapping;
import com.scorenow.scorenow_api.domain.sport.model.SportCode;
import com.scorenow.scorenow_api.domain.sport.repository.SportExternalMappingRepository;
import com.scorenow.scorenow_api.domain.sport.service.SportCodeResolver;
import com.scorenow.scorenow_api.domain.team.entity.Team;
import com.scorenow.scorenow_api.domain.team.service.TeamExternalLookupService;
import com.scorenow.scorenow_api.external.betsapi.dto.BetsBaseballViewResponse;
import com.scorenow.scorenow_api.external.betsapi.dto.BetsFootballViewResponse;
import com.scorenow.scorenow_api.global.exception.BusinessException;
import com.scorenow.scorenow_api.global.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class AdminEventViewSnapshotService {
    private final MatchRepository matchRepository;
    private final MatchDetailRepository detailRepository;
    private final SportExternalMappingRepository sportMappings;
    private final LeagueExternalMappingRepository leagueMappings;
    private final TeamExternalLookupService teamLookup;
    private final SportCodeResolver sportCodes;
    private final ObjectMapper objectMapper;
    private final FootballDetailNormalizer footballNormalizer;
    private final BaseballDetailNormalizer baseballNormalizer;

    @Transactional
    public EventViewSnapshotApplyResponse apply(Long matchId, EventViewSnapshotRequest request) {
        Match match = matchRepository.findByIdForUpdate(matchId)
                .orElseThrow(() -> new BusinessException(ErrorCode.MATCH_NOT_FOUND));
        if (match.getDataOrigin() != DataOrigin.MANUAL || !match.isManual()) {
            throw invalid("수동 등록 후 수동 관리 중인 경기만 스냅샷을 적용할 수 있습니다.");
        }
        if (match.getStatusCode() != MatchStatus.IN_PLAY) {
            return new EventViewSnapshotApplyResponse(matchId, request.eventId(), request.snapshotId(),
                    "skipped", "진행 중 경기만 스냅샷을 적용할 수 있습니다. 현재 상태: " + match.getStatusCode());
        }

        SportCode sportCode = validateSportAndLeague(match, request.result());
        MatchDetailSyncSnapshot snapshot = convert(matchId, sportCode, request);
        validateTeams(match, snapshot);

        MatchDetailDocument currentDetail = detailRepository.findById(matchId)
                .orElseThrow(() -> new BusinessException(ErrorCode.MATCH_DETAIL_NOT_FOUND));
        if (currentDetail.getType() != sportCode) {
            throw invalid("경기 상세 종목 정보가 일치하지 않습니다.");
        }
        MatchStatus status = request.status();
        if (status == MatchStatus.ENDED || status == MatchStatus.IN_PLAY) {
            if (sportCode == SportCode.FOOTBALL) {
                applyFootball(match, currentDetail, snapshot);
            } else {
                var before = MatchDetailService.resolveBaseballDetail(currentDetail.getSportDetail());
                var incoming = MatchDetailService.resolveBaseballDetail(snapshot.sportDetail());
                var merged = BaseballMatchState.applyInnings(before, incoming.getInningScores(),
                        status == MatchStatus.ENDED, true);
                detailRepository.updateSnapshotDetail(currentDetail, incoming, merged);
                BaseballMatchState.applyCalculatedScore(match, merged);
            }
        }
        match.updateStatus(status);
        return new EventViewSnapshotApplyResponse(matchId, request.eventId(), request.snapshotId(), "applied", null);
    }

    private void applyFootball(Match match, MatchDetailDocument current, MatchDetailSyncSnapshot snapshot) {
        FootballDetail before = MatchDetailService.resolveFootballDetail(current.getSportDetail());
        FootballDetail merged = MatchDetailService.mergeFootballDetail(before, snapshot.sportDetail());
        FootballDetail next = FootballViewResultPolicy.apply(before, merged, snapshot);
        detailRepository.updateSnapshotDetail(current, snapshot.sportDetail(), next);
        var result = next.getResultRecord();
        if (snapshot.status() == MatchStatus.ENDED) {
            if (result.total() != null) {
                var total = result.total().score();
                match.updateHomeScore(total.home());
                match.updateAwayScore(total.away());
            }
        } else if (FootballViewResultPolicy.canApplyLiveScore(next, snapshot)) {
            if (snapshot.homeScore() != null) {
                match.updateHomeScore(snapshot.homeScore());
            }
            if (snapshot.awayScore() != null) {
                match.updateAwayScore(snapshot.awayScore());
            }
        }
    }

    private SportCode validateSportAndLeague(Match match, JsonNode result) {
        String sportId = externalId(result.path("sport_id"), "종목");
        Long mappedSportId = sportMappings.findByProviderAndApiSportId(DataOrigin.BETS, sportId)
                .map(SportExternalMapping::getInternalSportId)
                .orElseThrow(() -> invalid("원본 종목의 BETS 매핑을 찾을 수 없습니다."));
        if (!Objects.equals(match.getSportId(), mappedSportId)) {
            throw invalid("원본 종목이 대상 경기와 일치하지 않습니다.");
        }

        String leagueId = externalId(result.path("league").path("id"), "리그");
        Long mappedLeagueId = leagueMappings.findByExternalInfo(DataOrigin.BETS, leagueId)
                .map(LeagueExternalMapping::getInternalLeagueId)
                .orElseThrow(() -> invalid("원본 리그의 BETS 매핑을 찾을 수 없습니다."));
        if (!Objects.equals(match.getLeagueId(), mappedLeagueId)) {
            throw invalid("원본 리그가 대상 경기와 일치하지 않습니다.");
        }

        return sportCodes.resolveByInternalSportId(mappedSportId);
    }

    private MatchDetailSyncSnapshot convert(Long matchId, SportCode sportCode, EventViewSnapshotRequest request) {
        JsonNode event = request.result();
        externalId(event.path("home").path("id"), "home 팀");
        externalId(event.path("away").path("id"), "away 팀");
        return switch (sportCode) {
            case FOOTBALL -> {
                var result = readView(event, BetsFootballViewResponse.ViewResult.class);
                var events = result.getEvents();
                if (events != null && events.stream().anyMatch(Objects::isNull)) {
                    throw invalid("events 배열에 null 항목이 있습니다.");
                }
                yield AutomaticBetsViewSnapshotMapper.football(matchId, result, null,
                        footballNormalizer.normalizeCaptured(result, request.capturedAt()));
            }
            case BASEBALL -> {
                var result = readView(event, BetsBaseballViewResponse.ViewResult.class);
                yield AutomaticBetsViewSnapshotMapper.baseball(matchId, result, null, baseballNormalizer.normalize(result));
            }
        };
    }

    private void validateTeams(Match match, MatchDetailSyncSnapshot snapshot) {
        String homeId = snapshot.externalHomeTeamId();
        String awayId = snapshot.externalAwayTeamId();
        Map<String, Team> teams = teamLookup.findTeamsByExternalInfo(DataOrigin.BETS, List.of(homeId, awayId));
        Team home = teams.get(homeId);
        Team away = teams.get(awayId);
        if (home == null || away == null) {
            throw invalid("원본 홈·원정 팀의 BETS 매핑을 찾을 수 없습니다.");
        }
        if (!Objects.equals(match.getHomeId(), home.getId()) || !Objects.equals(match.getAwayId(), away.getId())) {
            throw invalid("원본 홈·원정 팀이 대상 경기와 일치하지 않습니다.");
        }
    }

    private <T> T readView(JsonNode result, Class<T> type) {
        try {
            return objectMapper.treeToValue(result, type);
        } catch (JsonProcessingException e) {
            throw invalid("선택한 Event View 항목의 형식이 올바르지 않습니다.");
        }
    }

    private static String externalId(JsonNode node, String field) {
        if ((!node.isTextual() && !node.isIntegralNumber()) || node.asText().isBlank()) {
            throw invalid("원본 " + field + " ID가 누락되었거나 올바르지 않습니다.");
        }
        return node.asText();
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(ErrorCode.INVALID_PARAMETER, message);
    }
}
