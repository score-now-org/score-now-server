package com.scorenow.scorenow_api.domain.match.service;

import com.scorenow.scorenow_api.domain.match.entity.Match;
import com.scorenow.scorenow_api.domain.match.entity.MatchStatus;
import com.scorenow.scorenow_api.domain.match.document.MatchDetailDocument;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball.BaseballDetail;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballDetail;
import com.scorenow.scorenow_api.domain.match.dto.MatchSyncLeagueTarget;
import com.scorenow.scorenow_api.domain.match.dto.sync.MatchViewRequest;
import com.scorenow.scorenow_api.domain.match.repository.MatchDetailRepository;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.result.FootballMatchResultResolver;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.result.BaseballMatchResultResolver;
import com.scorenow.scorenow_api.domain.match.entity.MatchResult;
import com.scorenow.scorenow_api.domain.match.repository.jpa.MatchRepository;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.synchronizer.InplayMatchDetailSynchronizerRegistry;
import com.scorenow.scorenow_api.domain.sport.model.SportCode;
import com.scorenow.scorenow_api.domain.sport.service.SportCodeResolver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Set;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static com.scorenow.scorenow_api.domain.common.enums.DataOrigin.BETS;
import static com.scorenow.scorenow_api.domain.match.constant.MatchConstants.SEOUL_TIME_ZONE_ID;
import static com.scorenow.scorenow_api.domain.match.constant.MatchConstants.MAX_GRACE_PERIOD_MINUTES;
import static com.scorenow.scorenow_api.domain.match.entity.MatchStatus.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class MatchDetailSyncService {

    private static final Set<MatchStatus> REVIEW_STATUSES = Set.of(NOT_STARTED, TO_BE_FIXED, INTERRUPTED, POSTPONED, ENDED);

    private final MatchRepository matchRepository;
    private final SportCodeResolver sportCodeResolver;
    private final InplayMatchDetailSynchronizerRegistry synchronizerRegistry;
    private final MatchSyncLeagueTargetReader leagueTargetReader;
    private final MatchDetailRepository detailRepository;

    public void syncInplayMatchDetails() {
        sync(matchRepository.findByStatusCodeAndIsManualFalse(IN_PLAY));
    }

    public void syncRecentMatchResults() {
        syncRecentMatchResults(Clock.systemUTC());
    }

    void syncRecentMatchResults(Clock clock) {
        Instant now = clock.instant();
        LocalDateTime from = now.atZone(ZoneOffset.UTC).toLocalDate().minusDays(1)
                .atStartOfDay(ZoneOffset.UTC).withZoneSameInstant(SEOUL_TIME_ZONE_ID).toLocalDateTime();
        LocalDateTime through = LocalDateTime.ofInstant(now, SEOUL_TIME_ZONE_ID);
        LocalDateTime grace = through.minusMinutes(MAX_GRACE_PERIOD_MINUTES);

        List<Long> leagues = leagueTargetReader.findEnabledLeagueTargets(BETS).stream()
                .map(MatchSyncLeagueTarget::internalLeagueId).distinct().toList();
        if (leagues.isEmpty()) {
            return;
        }
        List<Match> matches = matchRepository.findViewReviewTargets(BETS, leagues, REVIEW_STATUSES, from, through);
        sync(matches.stream().filter(match -> match.getStatusCode() != NOT_STARTED || !match.getStartAt().isAfter(grace)).toList());
        reportExpiredMatches(leagues, from);
    }

    private void reportExpiredMatches(List<Long> leagues, LocalDateTime from) {
        // 최근 하루 사이 재조회 기간을 벗어난 경기를 확인한다.
        var expired = matchRepository.findViewReviewTargets(BETS, leagues, REVIEW_STATUSES, from.minusDays(1), from)
                .stream().filter(match -> match.getStartAt().isBefore(from)).toList();
        if (expired.isEmpty()) {
            return;
        }
        var endedIds = expired.stream().filter(match -> match.getStatusCode() == ENDED).map(Match::getId).toList();
        Map<Long, MatchDetailDocument> details = endedIds.isEmpty() ? Map.of() : detailRepository.findAllById(endedIds)
                .stream().collect(Collectors.toMap(MatchDetailDocument::getId, document -> document));
        for (Match match : expired) {
            MatchDetailDocument document = details.get(match.getId());
            String reason = null;
            if (match.getStatusCode() != ENDED) {
                reason = "상태 미해결";
            } else if (match.getHomeScore() == null || match.getAwayScore() == null || document == null
                    || document.getSportDetail() == null) {
                reason = "종료 총점 또는 상세 누락";
            } else if (document.getSportDetail() instanceof FootballDetail
                    && (!FootballMatchResultResolver.hasFinalRecord(match, document)
                    || FootballMatchResultResolver.resolve(match, document) == MatchResult.UNKNOWN)) {
                reason = "축구 종료 결과 미확정";
            } else if (document.getSportDetail() instanceof BaseballDetail
                    && BaseballMatchResultResolver.resolve(match, document) == MatchResult.UNKNOWN) {
                reason = "야구 종료 결과 미확정";
            }
            if (reason != null) {
                log.warn("View 재조회 기간 경과. matchId={}, status={}, reason={}", match.getId(), match.getStatusCode(), reason);
            }
        }
    }

    private void sync(List<Match> matches) {
        List<Match> targets = matches.stream().filter(MatchViewRequest::isEligible).toList();
        for (var entry : groupingBySportCode(targets).entrySet()) {
            synchronizerRegistry.sync(entry.getKey(), entry.getValue());
        }
    }

    private Map<SportCode, List<Match>> groupingBySportCode(List<Match> targets) {
        Map<Long, List<Match>> matchesBySportId = targets.stream()
                .collect(Collectors.groupingBy(Match::getSportId));

        Map<SportCode, List<Match>> matchesBySportCode = new EnumMap<>(SportCode.class);
        for (var entry : matchesBySportId.entrySet()) {
            Long internalSportId = entry.getKey();
            List<Match> matches = entry.getValue();

            SportCode sportCode = sportCodeResolver.resolveByInternalSportId(internalSportId);

            matchesBySportCode
                    .computeIfAbsent(sportCode, newSportCode -> new ArrayList<>())
                    .addAll(matches);
        }

        return matchesBySportCode;
    }
}
