package com.scorenow.scorenow_api.domain.match.service;

import com.scorenow.scorenow_api.domain.match.document.MatchDetailDocument;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.SportDetail;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball.BaseballDetail;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball.BaseballInningScores;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball.BaseballMatchState;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.*;
import com.scorenow.scorenow_api.domain.match.dto.sync.MatchDetailSyncSnapshot;
import com.scorenow.scorenow_api.domain.match.dto.sync.MatchDetailSyncStadium;
import com.scorenow.scorenow_api.domain.match.dto.sync.MatchViewRequest;
import com.scorenow.scorenow_api.external.betsapi.dto.BetsScorePair;
import org.springframework.transaction.annotation.Propagation;
import com.scorenow.scorenow_api.domain.match.entity.Match;
import com.scorenow.scorenow_api.domain.match.entity.MatchStatus;
import com.scorenow.scorenow_api.domain.match.realtime.MatchRealtimeEventPublisher;
import com.scorenow.scorenow_api.domain.match.repository.MatchDetailRepository;
import com.scorenow.scorenow_api.domain.match.repository.jpa.MatchRepository;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.processor.SportDetailEventProcessorRegistry;
import com.scorenow.scorenow_api.domain.match.service.statusdisplay.MatchStatusDisplayResolver;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.result.FootballViewResultPolicy;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.result.FootballMatchResultResolver;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import com.scorenow.scorenow_api.domain.sport.model.SportCode;
import com.scorenow.scorenow_api.domain.stadium.service.StadiumCacheService;
import com.scorenow.scorenow_api.domain.team.entity.Team;
import com.scorenow.scorenow_api.domain.team.service.TeamExternalLookupService;
import com.scorenow.scorenow_api.global.exception.BusinessException;
import com.scorenow.scorenow_api.global.exception.ErrorCode;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
@Slf4j
@RequiredArgsConstructor
public class MatchDetailService {
    private final StadiumCacheService stadiumCacheService;

    private final MatchRepository matchRepository;
    private final MatchDetailRepository matchDetailRepository;

    private final MatchRealtimeEventPublisher eventPublisher;

    private final SportDetailEventProcessorRegistry eventProcessorRegistry;

    private final MatchStatusDisplayResolver matchStatusDisplayResolver;
    private final TeamExternalLookupService teamExternalLookupService;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean updateViewMatchDetail(MatchViewRequest request, MatchDetailSyncSnapshot snapshot) {
        Match match = matchRepository.findByIdForUpdate(request.matchId()).orElse(null);
        if (match == null || !request.matchId().equals(snapshot.matchId()) || !request.stillAppliesTo(match)) {
            return false;
        }
        MatchStatus status = snapshot.status();
        if (request.status() == MatchStatus.ENDED && status != MatchStatus.ENDED) {
            return false;
        }
        switch (status) {
            case ENDED -> {
                if (snapshot.sportCode() == SportCode.FOOTBALL) {
                    finishFootballMatch(match, snapshot);
                } else {
                    finishBaseballMatch(match, snapshot);
                }
            }
            case IN_PLAY -> applyLiveDetail(match, snapshot);
            case POSTPONED, CANCELLED, INTERRUPTED, ABANDONED, WALKOVER, RETIRED, REMOVED -> {
                if (match.getStatusCode() != status) {
                    match.updateStatus(status);
                    afterCommit(() -> eventPublisher.publishMatchStatusChanged(match.getId(), status, status.getDescription()));
                }
            }
            case NOT_STARTED, TO_BE_FIXED -> {
                return false;
            }
        }
        return true;
    }

    private void applyLiveDetail(Match inplayMatch, MatchDetailSyncSnapshot snapshot) {
        SportCode sportCode = snapshot.sportCode();

        BaseballSides sides = sportCode == SportCode.BASEBALL ? resolveBaseballSides(inplayMatch, snapshot) : null;
        if (sides == BaseballSides.UNKNOWN) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER, "야구 View API 경기 팀 정보가 기존 Match와 일치하지 않습니다.");
        }
        MatchDetailDocument currentMatchDetailDocument = matchDetailRepository.findById(inplayMatch.getId())
                .orElseGet(() -> detailDocument(inplayMatch.getId(), sportCode, null));

        validateDetailType(currentMatchDetailDocument, sportCode);

        SportDetail before = currentMatchDetailDocument.getSportDetail();
        MatchDetailDocument nextDocument;
        boolean scoreChanged;
        if (sportCode == SportCode.BASEBALL) {
            BaseballDetail current = resolveBaseballDetail(before);
            BaseballDetail next = BaseballMatchState.applyInnings(current, baseballInnings(snapshot, sides), false, true);
            if (next != current || before == null) {
                matchDetailRepository.updateBaseballInningState(currentMatchDetailDocument, next);
            }
            scoreChanged = BaseballMatchState.applyCalculatedScore(inplayMatch, next);
            nextDocument = currentMatchDetailDocument.withSportDetail(next);
        } else {
            FootballDetail previous = resolveFootballDetail(before);
            FootballDetail merged = mergeFootballDetail(previous, snapshot.sportDetail());
            FootballDetail next = FootballViewResultPolicy.apply(previous, merged, snapshot);
            scoreChanged = FootballViewResultPolicy.canApplyLiveScore(next, snapshot)
                    && updateLiveScore(inplayMatch, snapshot.homeScore(), snapshot.awayScore());
            nextDocument = currentMatchDetailDocument.withSportDetail(next);
            matchDetailRepository.upsertMatchDetail(nextDocument);
        }

        syncStadium(inplayMatch, snapshot);

        boolean statusChanged = inplayMatch.getStatusCode() != snapshot.status();
        if (statusChanged) {
            inplayMatch.updateStatus(snapshot.status());
        }
        Integer storedHome = inplayMatch.getHomeScore();
        Integer storedAway = inplayMatch.getAwayScore();
        String statusText = statusChanged ? matchStatusDisplayResolver.resolve(inplayMatch, nextDocument).getDisplayText() : null;
        afterCommit(() -> {
            if (scoreChanged) {
                eventPublisher.publishScoreChanged(inplayMatch.getId(), storedHome, storedAway);
            }
            eventProcessorRegistry.process(currentMatchDetailDocument, nextDocument);
            if (statusChanged) {
                eventPublisher.publishMatchStatusChanged(inplayMatch.getId(), snapshot.status(), statusText);
            }
        });

        log.info("✅ 경기 상세 데이터(MySQL & MongoDB) 동기화 완료. dataOrigin:{} sportCode:{} matchId:{}, apiMatchId:{}",
                snapshot.dataOrigin(),
                sportCode,
                inplayMatch.getId(),
                inplayMatch.getApiMatchId()
        );
    }

    private void syncStadium(Match match, MatchDetailSyncSnapshot snapshot) {
        MatchDetailSyncStadium stadium = snapshot.stadium();
        if (stadium != null && match.isStadiumEmpty()) {
            Long stadiumId = stadiumCacheService.getOrCreateStadiumId(
                    snapshot.dataOrigin(), snapshot.externalSportId(), stadium.externalId(), stadium.name(), stadium.city());
            match.updateStadiumId(stadiumId);
        }
    }

    private void finishFootballMatch(Match match, MatchDetailSyncSnapshot snapshot) {
        MatchDetailDocument currentDocument = matchDetailRepository.findById(match.getId())
                .orElseGet(() -> detailDocument(match.getId(), SportCode.FOOTBALL, null));
        validateDetailType(currentDocument, SportCode.FOOTBALL);
        FootballDetail current = resolveFootballDetail(currentDocument.getSportDetail());
        boolean firstFinish = match.getStatusCode() != MatchStatus.ENDED;
        FootballDetail incoming = resolveFootballDetail(snapshot.sportDetail());
        FootballDetail previous = current;
        if (!firstFinish && current.getResultRecord() == null && currentDocument.getSportDetail() != null) {
            previous = current.toBuilder()
                    .resultRecord(FootballMatchState.readFinal(current, match.getHomeScore(), match.getAwayScore()))
                    .build();
        }
        FootballDetail merged = FootballViewResultPolicy.apply(previous,
                firstFinish || currentDocument.getSportDetail() == null ? mergeFootballDetail(current, incoming) : current,
                snapshot);
        FootballResultRecord next = merged.getResultRecord();
        MatchDetailDocument document = detailDocument(match.getId(), SportCode.FOOTBALL, merged);
        FootballShootOutScore priorShootOut = firstFinish ? current.getShootOutScore()
                : FootballMatchResultResolver.resolveShootOutScore(match, currentDocument);

        boolean recordChanged = !Objects.equals(next, current.getResultRecord());
        if (recordChanged) {
            if (firstFinish || currentDocument.getSportDetail() == null) {
                matchDetailRepository.upsertMatchDetail(document);
            } else {
                matchDetailRepository.updateFootballResultRecord(match.getId(), next);
            }
        }
        if (firstFinish) {
            syncStadium(match, snapshot);
        }

        FootballResultRecord.Score score = next.total() == null ? null : next.total().score();
        boolean scoreChanged = score != null && !score.matches(match.getHomeScore(), match.getAwayScore());
        if (scoreChanged) {
            match.updateHomeScore(score.home());
            match.updateAwayScore(score.away());
        }
        match.updateStatus(MatchStatus.ENDED);
        FootballShootOutScore shootOut = FootballMatchResultResolver.resolveShootOutScore(match, document);
        boolean shootOutChanged = shootOut != null
                && (priorShootOut == null || priorShootOut.isShootOutScoreChanged(shootOut));
        String statusText = firstFinish ? matchStatusDisplayResolver.resolve(match, document).getDisplayText() : null;
        afterCommit(() -> {
            if (firstFinish || scoreChanged || recordChanged) {
                log.info("View 축구 종료 저장. matchId={}, result={}, scoreChanged={}", match.getId(),
                        next.resolveResult(match.getHomeScore(), match.getAwayScore()), scoreChanged);
            }
            if (scoreChanged) {
                eventPublisher.publishScoreChanged(match.getId(), score.home(), score.away());
            }
            if (shootOutChanged) {
                eventPublisher.publishFootballShootOutScoreChanged(match.getId(), shootOut);
            }
            if (firstFinish) {
                eventPublisher.publishMatchStatusChanged(match.getId(), MatchStatus.ENDED, statusText);
            }
        });
    }

    private void finishBaseballMatch(Match match, MatchDetailSyncSnapshot snapshot) {
        boolean firstFinish = match.getStatusCode() != MatchStatus.ENDED;
        BaseballSides sides = resolveBaseballSides(match, snapshot);
        MatchDetailDocument current = matchDetailRepository.findById(match.getId())
                .orElseGet(() -> detailDocument(match.getId(), SportCode.BASEBALL, null));
        validateDetailType(current, SportCode.BASEBALL);
        BaseballDetail before = resolveBaseballDetail(current.getSportDetail());
        BaseballDetail next = sides == BaseballSides.UNKNOWN
                ? firstFinish ? BaseballMatchState.finishWithUnidentifiedTeams(before) : before
                : BaseballMatchState.applyInnings(before, baseballInnings(snapshot, sides), firstFinish, true);
        boolean detailChanged = before != next || current.getSportDetail() == null;
        if (detailChanged) {
            matchDetailRepository.updateBaseballInningState(current, next);
        }

        if (firstFinish && sides != BaseballSides.UNKNOWN) {
            syncStadium(match, snapshot);
        }
        boolean scoreChanged = sides != BaseballSides.UNKNOWN && BaseballMatchState.applyCalculatedScore(match, next);
        match.updateStatus(MatchStatus.ENDED);
        MatchDetailDocument saved = current.withSportDetail(next);
        String statusText = firstFinish ? matchStatusDisplayResolver.resolve(match, saved).getDisplayText() : null;
        Integer homeScore = match.getHomeScore();
        Integer awayScore = match.getAwayScore();
        if (sides != BaseballSides.UNKNOWN && detailChanged) {
            logDifferentBaseballTotals(match.getId(), sides, snapshot.baseballFinalScore(), next.getCalculatedScore());
        }
        afterCommit(() -> {
            if (firstFinish || scoreChanged) {
                log.info("View 야구 종료 저장. matchId={}, scoreChanged={}, teamsIdentified={}",
                        match.getId(), scoreChanged, sides != BaseballSides.UNKNOWN);
            }
            if (scoreChanged) {
                eventPublisher.publishScoreChanged(match.getId(), homeScore, awayScore);
            }
            if (firstFinish) {
                if (detailChanged) {
                    eventProcessorRegistry.process(current, saved);
                }
                eventPublisher.publishMatchStatusChanged(match.getId(), MatchStatus.ENDED, statusText);
            }
        });
    }

    private static BaseballInningScores baseballInnings(MatchDetailSyncSnapshot snapshot, BaseballSides sides) {
        BaseballInningScores innings = resolveBaseballDetail(snapshot.sportDetail()).getInningScores();
        return innings != null && sides == BaseballSides.REVERSED ? innings.swapSides() : innings;
    }

    private void logDifferentBaseballTotals(Long matchId, BaseballSides sides, BetsScorePair official,
                                            BaseballDetail.CalculatedScore calculated) {
        if (official == null || calculated == null) {
            return;
        }
        int home = sides == BaseballSides.REVERSED ? official.away() : official.home();
        int away = sides == BaseballSides.REVERSED ? official.home() : official.away();
        if (!calculated.matches(home, away)) {
            log.info("야구 공식 점수와 이닝 합계 불일치. matchId={}, official={}-{}, innings={}-{}",
                    matchId, home, away, calculated.home(), calculated.away());
        }
    }

    private static void validateDetailType(MatchDetailDocument document, SportCode expected) {
        if (document.getType() != expected) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER, "경기 상세 종목 정보가 일치하지 않습니다.");
        }
    }

    private static MatchDetailDocument detailDocument(Long matchId, SportCode sportCode, SportDetail detail) {
        return MatchDetailDocument.builder().id(matchId).type(sportCode).sportDetail(detail).build();
    }

    static void afterCommit(Runnable publish) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            publish.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                publish.run();
            }
        });
    }

    private enum BaseballSides { SAME, REVERSED, UNKNOWN }

    private BaseballSides resolveBaseballSides(Match match, MatchDetailSyncSnapshot snapshot) {
        String externalHome = snapshot.externalHomeTeamId();
        String externalAway = snapshot.externalAwayTeamId();
        if (externalHome == null || externalHome.isBlank() || externalAway == null || externalAway.isBlank()
                || externalHome.equals(externalAway)) {
            return BaseballSides.UNKNOWN;
        }
        Map<String, Team> teams = teamExternalLookupService.findTeamsByExternalInfo(
                snapshot.dataOrigin(), List.of(externalHome, externalAway));
        Team home = teams.get(externalHome);
        Team away = teams.get(externalAway);
        if (home == null || away == null || home.getId() == null || away.getId() == null || home.getId().equals(away.getId())) {
            return BaseballSides.UNKNOWN;
        }
        if (home.getId().equals(match.getHomeId()) && away.getId().equals(match.getAwayId())) {
            return BaseballSides.SAME;
        }
        if (home.getId().equals(match.getAwayId()) && away.getId().equals(match.getHomeId())) {
            return BaseballSides.REVERSED;
        }
        return BaseballSides.UNKNOWN;
    }

    static FootballDetail mergeFootballDetail(SportDetail currentSportDetail, SportDetail newSportDetail) {
        FootballDetail currentFootballDetail = resolveFootballDetail(currentSportDetail);
        FootballDetail newFootballDetail = resolveFootballDetail(newSportDetail);
        return currentFootballDetail.toBuilder()
                .shootOutScore(mergeShootOutScore(currentFootballDetail.getShootOutScore(), newFootballDetail.getShootOutScore()))
                .clock(resolveIncomingOrCurrent(currentFootballDetail.getClock(), newFootballDetail.getClock()))
                .additionalTime(mergeAdditionalTime(currentFootballDetail.getAdditionalTime(), newFootballDetail.getAdditionalTime()))
                .homeStats(mergeFootballStats(currentFootballDetail.getHomeStats(), newFootballDetail.getHomeStats()))
                .awayStats(mergeFootballStats(currentFootballDetail.getAwayStats(), newFootballDetail.getAwayStats()))
                .build();
    }

    private static FootballShootOutScore mergeShootOutScore(FootballShootOutScore current, FootballShootOutScore incoming) {
        if (current == null || incoming == null) {
            return resolveIncomingOrCurrent(current, incoming);
        }
        return FootballShootOutScore.builder()
                .homeScore(resolveIncomingOrCurrent(current.getHomeScore(), incoming.getHomeScore()))
                .awayScore(resolveIncomingOrCurrent(current.getAwayScore(), incoming.getAwayScore()))
                .build();
    }

    private static FootballStats mergeFootballStats(FootballStats current, FootballStats incoming) {
        if (current == null || incoming == null) {
            return resolveIncomingOrCurrent(current, incoming);
        }
        return FootballStats.builder()
                .yellowCards(resolveIncomingOrCurrent(current.getYellowCards(), incoming.getYellowCards()))
                .redCards(resolveIncomingOrCurrent(current.getRedCards(), incoming.getRedCards()))
                .shots(resolveIncomingOrCurrent(current.getShots(), incoming.getShots()))
                .shotsOnTarget(resolveIncomingOrCurrent(current.getShotsOnTarget(), incoming.getShotsOnTarget()))
                .possession(resolveIncomingOrCurrent(current.getPossession(), incoming.getPossession()))
                .offsides(resolveIncomingOrCurrent(current.getOffsides(), incoming.getOffsides()))
                .fouls(resolveIncomingOrCurrent(current.getFouls(), incoming.getFouls()))
                .corners(resolveIncomingOrCurrent(current.getCorners(), incoming.getCorners()))
                .freeKicks(resolveIncomingOrCurrent(current.getFreeKicks(), incoming.getFreeKicks()))
                .build();
    }

    /**
     * additionalTime은 구간별로 일부 값만 내려오므로 기존 값과 필드 단위로 병합한다.
     */
    private static FootballAdditionalTime mergeAdditionalTime(
            FootballAdditionalTime currentAdditionalTime,
            FootballAdditionalTime newAdditionalTime) {

        if (currentAdditionalTime == null) {
            return newAdditionalTime;
        }

        if (newAdditionalTime == null) {
            return currentAdditionalTime;
        }

        return FootballAdditionalTime.builder()
                .firstHalf(resolveIncomingOrCurrent(currentAdditionalTime.getFirstHalf(), newAdditionalTime.getFirstHalf()))
                .secondHalf(resolveIncomingOrCurrent(currentAdditionalTime.getSecondHalf(), newAdditionalTime.getSecondHalf()))
                .extraFirstHalf(resolveIncomingOrCurrent(currentAdditionalTime.getExtraFirstHalf(), newAdditionalTime.getExtraFirstHalf()))
                .extraSecondHalf(resolveIncomingOrCurrent(currentAdditionalTime.getExtraSecondHalf(), newAdditionalTime.getExtraSecondHalf()))
                .build();
    }

    private static boolean updateLiveScore(Match match, Integer newHomeScore, Integer newAwayScore) {
        boolean homeChanged = newHomeScore != null && !newHomeScore.equals(match.getHomeScore());
        boolean awayChanged = newAwayScore != null && !newAwayScore.equals(match.getAwayScore());
        if (homeChanged) {
            match.updateHomeScore(newHomeScore);
        }
        if (awayChanged) {
            match.updateAwayScore(newAwayScore);
        }
        return homeChanged || awayChanged;
    }

    static FootballDetail resolveFootballDetail(SportDetail sportDetail) {
        if (sportDetail == null) {
            return FootballDetail.empty();
        }

        if (!(sportDetail instanceof FootballDetail footballDetail)) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER, "축구 상세 정보가 아닙니다.");
        }

        return footballDetail;
    }

    static BaseballDetail resolveBaseballDetail(SportDetail sportDetail) {
        if (sportDetail == null) {
            return BaseballDetail.empty();
        }

        if (!(sportDetail instanceof BaseballDetail baseballDetail)) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER, "야구 상세 정보가 아닙니다.");
        }

        return baseballDetail;
    }

    private static <T> T resolveIncomingOrCurrent(T currentValue, T incomingValue) {
        return incomingValue != null ? incomingValue : currentValue;
    }
}
