package com.scorenow.scorenow_api.domain.match.service;

import com.scorenow.scorenow_api.domain.match.document.MatchDetailDocument;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.SportDetail;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball.BaseballDetail;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball.BaseballHalfInning;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball.BaseballInningScores;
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

        validateAndCorrectBaseballSides(inplayMatch, snapshot);

        MatchDetailDocument currentMatchDetailDocument = matchDetailRepository.findById(inplayMatch.getId())
                .orElseGet(() -> detailDocument(inplayMatch.getId(), sportCode, null));

        validateDetailType(currentMatchDetailDocument, sportCode);

        // 기존 종목 상세 정보와 정규화한 상세 정보를 비교하여 병합
        SportDetail mergedSportDetail = mergeSportDetail(
                sportCode,
                currentMatchDetailDocument.getSportDetail(),
                snapshot.sportDetail()
        );

        Integer homeScore = snapshot.homeScore();
        Integer awayScore = snapshot.awayScore();
        if (snapshot.footballViewScores() != null) {
            FootballDetail previous = resolveFootballDetail(currentMatchDetailDocument.getSportDetail());
            FootballResultRecord record = FootballViewResultPolicy.resolve(previous, snapshot);
            FootballDetail detail = resolveFootballDetail(mergedSportDetail);
            if (record.shootOutPlayed()) {
                homeScore = null;
                awayScore = null;
                if (snapshot.footballViewScores().shootOut() != null) {
                    detail = detail.withShootOutScore(snapshot.footballViewScores().shootOut().asShootOutScore());
                }
            }
            mergedSportDetail = detail.toBuilder().resultRecord(record).build();
        }

        // 새로운 문서 생성
        MatchDetailDocument newMatchDetailDocument = MatchDetailDocument.builder()
                .id(inplayMatch.getId())
                .type(sportCode)
                .sportDetail(mergedSportDetail)
                .build();

        boolean scoreChanged = updateLiveScore(inplayMatch, homeScore, awayScore);

        syncStadium(inplayMatch, snapshot);

        matchDetailRepository.upsertMatchDetail(newMatchDetailDocument);

        boolean statusChanged = inplayMatch.getStatusCode() != snapshot.status();
        if (statusChanged) {
            inplayMatch.updateStatus(snapshot.status());
        }
        Integer storedHome = inplayMatch.getHomeScore();
        Integer storedAway = inplayMatch.getAwayScore();
        String statusText = statusChanged ? matchStatusDisplayResolver.resolve(inplayMatch, newMatchDetailDocument).getDisplayText() : null;
        afterCommit(() -> {
            if (scoreChanged) {
                eventPublisher.publishScoreChanged(inplayMatch.getId(), storedHome, storedAway);
            }
            eventProcessorRegistry.process(currentMatchDetailDocument, newMatchDetailDocument);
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
        FootballResultRecord next = FootballViewResultPolicy.resolve(current, snapshot);
        boolean firstFinish = match.getStatusCode() != MatchStatus.ENDED;
        FootballDetail incoming = resolveFootballDetail(snapshot.sportDetail());
        FootballDetail merged = firstFinish || currentDocument.getSportDetail() == null
                ? mergeFootballDetail(current, incoming).withShootOutScore(null) : current;
        merged = merged.toBuilder().resultRecord(next).build();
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
        BetsScorePair official = snapshot.baseballFinalScore();
        if (sides == BaseballSides.REVERSED && official != null) {
            official = new BetsScorePair(official.away(), official.home());
        }

        MatchDetailDocument current = matchDetailRepository.findById(match.getId())
                .orElseGet(() -> detailDocument(match.getId(), SportCode.BASEBALL, null));
        validateDetailType(current, SportCode.BASEBALL);
        MatchDetailDocument detail = current;
        if (sides != BaseballSides.UNKNOWN) {
            BaseballDetail before = resolveBaseballDetail(current.getSportDetail());
            BaseballDetail incoming = resolveBaseballDetail(snapshot.sportDetail());
            if (sides == BaseballSides.REVERSED && incoming.getInningScores() != null) {
                incoming = incoming.withInningScores(incoming.getInningScores().swapSides());
            }
            BaseballDetail merged = firstFinish || current.getSportDetail() == null
                    ? mergeSnapshotBaseballDetail(before, incoming) : before;
            if (current.getSportDetail() == null || !Objects.equals(
                    before.getInningScores() == null ? null : before.getInningScores().getScoresByHalfInning(),
                    merged.getInningScores() == null ? null : merged.getInningScores().getScoresByHalfInning())) {
                detail = detailDocument(match.getId(), SportCode.BASEBALL, merged);
                matchDetailRepository.upsertMatchDetail(detail);
            }
        } else if (current.getSportDetail() == null) {
            detail = detailDocument(match.getId(), SportCode.BASEBALL, BaseballDetail.empty());
            matchDetailRepository.createInitialMatchDetailIfAbsent(detail);
        }

        if (firstFinish && sides != BaseballSides.UNKNOWN) {
            syncStadium(match, snapshot);
        }
        boolean scoreChanged = sides != BaseballSides.UNKNOWN && official != null
                && updateLiveScore(match, official.home(), official.away());
        match.updateStatus(MatchStatus.ENDED);
        MatchDetailDocument savedDetail = detail;
        String statusText = firstFinish ? matchStatusDisplayResolver.resolve(match, savedDetail).getDisplayText() : null;
        Integer homeScore = match.getHomeScore();
        Integer awayScore = match.getAwayScore();
        afterCommit(() -> {
            if (firstFinish || scoreChanged) {
                log.info("View 야구 종료 저장. matchId={}, scoreChanged={}, teamsIdentified={}",
                        match.getId(), scoreChanged, sides != BaseballSides.UNKNOWN);
            }
            if (scoreChanged) {
                eventPublisher.publishScoreChanged(match.getId(), homeScore, awayScore);
            }
            if (firstFinish) {
                if (savedDetail != current) {
                    eventProcessorRegistry.process(current, savedDetail);
                }
                eventPublisher.publishMatchStatusChanged(match.getId(), MatchStatus.ENDED, statusText);
            }
        });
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

    private SportDetail mergeSportDetail(
            SportCode sportCode,
            SportDetail currentSportDetail,
            SportDetail newSportDetail) {

        return switch (sportCode) {
            case FOOTBALL -> mergeFootballDetail(currentSportDetail, newSportDetail);
            case BASEBALL -> mergeBaseballDetail(currentSportDetail, newSportDetail);
            default -> newSportDetail;
        };
    }

    /**
     * 기존 야구 경기 상세 문서와 Bets View API 를 통해 얻은 야구 상세 문서를 병합한다.
     * 단, Bets 에서 제공하는 항목에 대해서만 교체를 진행한다.
     */
    private BaseballDetail mergeBaseballDetail(SportDetail currentSportDetail, SportDetail newSportDetail) {
        BaseballDetail currentBaseballDetail = resolveBaseballDetail(currentSportDetail);
        BaseballDetail newBaseballDetail = resolveBaseballDetail(newSportDetail);

        BaseballInningScores mergedInningScores = mergeBaseballInningScores(
                currentBaseballDetail.getInningScores(),
                newBaseballDetail.getInningScores()
        );
        BaseballHalfInning mergedCurrentHalfInning = mergedInningScores == null
                ? currentBaseballDetail.getCurrentHalfInning()
                : mergedInningScores.resolveCurrentHalfInning();

        BaseballDetail merged = currentBaseballDetail;
        if (mergedInningScores != null) {
            merged = merged.withInningScores(mergedInningScores);
        }

        if (mergedCurrentHalfInning != null) {
            merged = merged.withCurrentHalfInning(mergedCurrentHalfInning);
        }

        return merged;
    }

    static BaseballDetail mergeSnapshotBaseballDetail(SportDetail current, SportDetail incoming) {
        BaseballDetail detail = resolveBaseballDetail(current);
        BaseballInningScores provided = resolveBaseballDetail(incoming).getInningScores();
        if (provided == null || provided.getScoresByHalfInning().values().stream().noneMatch(Objects::nonNull)) {
            return detail;
        }

        BaseballInningScores merged = mergeBaseballInningScores(detail.getInningScores(), provided);
        BaseballHalfInning halfInning = merged.resolveCurrentHalfInning();
        return detail.toBuilder()
                .inningScores(merged)
                .currentHalfInning(resolveIncomingOrCurrent(detail.getCurrentHalfInning(), halfInning))
                .build();
    }

    private static BaseballInningScores mergeBaseballInningScores(BaseballInningScores current, BaseballInningScores incoming) {
        if (current == null) {
            return incoming;
        }

        return current.mergeProvided(incoming);
    }

    private void validateAndCorrectBaseballSides(Match match, MatchDetailSyncSnapshot snapshot) {
        if (snapshot.sportCode() != SportCode.BASEBALL) {
            return;
        }

        BaseballSides sides = resolveBaseballSides(match, snapshot);
        if (sides == BaseballSides.UNKNOWN) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER, "야구 View API 경기 팀 정보가 기존 Match와 일치하지 않습니다.");
        }
        if (sides == BaseballSides.REVERSED) {
            Long previousHomeId = match.getHomeId();
            match.updateHomeId(match.getAwayId());
            match.updateAwayId(previousHomeId);
            log.warn("야구 경기 홈·원정 자동 교정. matchId={}, apiMatchId={}", match.getId(), match.getApiMatchId());
        }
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
                .shootOutScore(resolveIncomingOrCurrent(currentFootballDetail.getShootOutScore(), newFootballDetail.getShootOutScore()))
                .clock(resolveIncomingOrCurrent(currentFootballDetail.getClock(), newFootballDetail.getClock()))
                .additionalTime(mergeAdditionalTime(currentFootballDetail.getAdditionalTime(), newFootballDetail.getAdditionalTime()))
                .homeStats(resolveIncomingOrCurrent(currentFootballDetail.getHomeStats(), newFootballDetail.getHomeStats()))
                .awayStats(resolveIncomingOrCurrent(currentFootballDetail.getAwayStats(), newFootballDetail.getAwayStats()))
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

    private static FootballDetail resolveFootballDetail(SportDetail sportDetail) {
        if (sportDetail == null) {
            return FootballDetail.empty();
        }

        if (!(sportDetail instanceof FootballDetail footballDetail)) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER, "축구 상세 정보가 아닙니다.");
        }

        return footballDetail;
    }

    private static BaseballDetail resolveBaseballDetail(SportDetail sportDetail) {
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
