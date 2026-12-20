package com.scorenow.scorenow_api.domain.match.service;

import com.scorenow.scorenow_api.domain.match.document.MatchDetailDocument;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.SportDetail;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.*;
import com.scorenow.scorenow_api.domain.match.dto.request.*;
import com.scorenow.scorenow_api.domain.match.dto.response.FootballAdminMatchDetailResponse;
import com.scorenow.scorenow_api.domain.match.dto.response.statusdisplay.MatchStatusDisplayResponse;
import com.scorenow.scorenow_api.domain.match.entity.Match;
import com.scorenow.scorenow_api.domain.match.entity.MatchStatus;
import com.scorenow.scorenow_api.domain.match.realtime.MatchRealtimeEventPublisher;
import com.scorenow.scorenow_api.domain.match.realtime.MatchScreenChangePublisher;
import com.scorenow.scorenow_api.domain.match.realtime.MatchScreenChangePublisher.State;
import com.scorenow.scorenow_api.domain.match.repository.FootballMatchDetailRepository;
import com.scorenow.scorenow_api.domain.match.repository.MatchDetailRepository;
import com.scorenow.scorenow_api.domain.match.repository.jpa.MatchRepository;
import com.scorenow.scorenow_api.domain.match.service.displaytext.football.FootballClockDisplayTextResolver;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.processor.SportDetailEventProcessorRegistry;
import com.scorenow.scorenow_api.domain.match.service.statusdisplay.MatchStatusDisplayResolver;
import com.scorenow.scorenow_api.domain.sport.model.SportCode;
import com.scorenow.scorenow_api.domain.sport.service.SportCodeResolver;
import com.scorenow.scorenow_api.global.exception.BusinessException;
import com.scorenow.scorenow_api.global.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

@Service
@RequiredArgsConstructor
public class FootballAdminMatchDetailService {

    private final MatchRepository matchRepository;
    private final MatchDetailRepository matchDetailRepository;
    private final FootballMatchDetailRepository footballMatchDetailRepository;

    private final MatchRealtimeEventPublisher eventPublisher;

    private final MatchScreenChangePublisher screenChanges;
    private final FootballMatchFinalizer finalizer;
    private final SportDetailEventProcessorRegistry eventProcessorRegistry;

    private final FootballClockDisplayTextResolver footballClockDisplayTextResolver;
    private final MatchStatusDisplayResolver matchStatusDisplayResolver;
    private final MatchScheduledStartAtUpdater matchScheduledStartAtUpdater;

    private final SportCodeResolver sportCodeResolver;

    /**
     * 축구 경기 중계 데이터 조회
     */
    @Transactional(readOnly = true)
    public FootballAdminMatchDetailResponse getFootballMatchDetail(Long matchId) {

        Match match = findMatchByMatchId(matchId);
        MatchDetailDocument matchDetailDocument = findMatchDetailDocumentByMatchId(matchId);

        FootballDetail footballDetail = resolveFootballDetail(matchDetailDocument.getSportDetail());

        return FootballAdminMatchDetailResponse.builder()
                .startAt(match.getStartAt())
                .statusCode(match.getStatusCode().name())
                .statusName(match.getStatusCode().getDescription())
                .homeScore(match.getHomeScore())
                .awayScore(match.getAwayScore())
                .currentCommentary(matchDetailDocument.getCurrentCommentary())
                .currentCommentaryHighlighted(matchDetailDocument.isCurrentCommentaryHighlighted())
                .footballDetail(FootballAdminMatchDetailResponse.FootballDetailResponse.from(footballDetail))
                .build();
    }

    /**
     * 경기 예정 시각 수정
     */
    @Transactional
    public void updateMatchScheduledStartAt(Long matchId, MatchScheduledStartAtUpdateRequest request) {

        Match match = findMatchByMatchId(matchId);

        matchScheduledStartAtUpdater.update(match, request.getStartAt());
    }

    /**
     * 경기 상태 수정
     */
    @Transactional
    public void updateMatchStatus(Long matchId, MatchStatusUpdateRequest request) {

        Match match = findMatchByMatchId(matchId);
        MatchDetailDocument matchDetailDocument = findMatchDetailDocumentByMatchId(matchId);

        State before = State.of(match, matchDetailDocument);
        MatchDetailDocument savedDetail = request.getStatus() == MatchStatus.ENDED && before.status() != MatchStatus.ENDED
                ? finalizer.saveAdminFinish(match, matchDetailDocument, null, true) : matchDetailDocument;
        updateMatchStatusAndPublishEvent(match, savedDetail, request.getStatus());
        screenChanges.football(before, match, matchDetailDocument, savedDetail, false);
    }

    /**
     * 점수 수정
     */
    @Transactional
    public void updateMatchScore(Long matchId, MatchScoreUpdateRequest request) {

        Match match = findMatchByMatchId(matchId);

        boolean scoreChanged = !Objects.equals(match.getHomeScore(), request.getHomeScore())
                || !Objects.equals(match.getAwayScore(), request.getAwayScore());

        if (!scoreChanged) {
            return;
        }

        MatchDetailDocument detail = matchDetailRepository.findById(matchId).orElseGet(() ->
                MatchDetailDocument.builder().id(matchId).type(SportCode.FOOTBALL).build());
        State before = State.of(match, detail);
        match.updateHomeScore(request.getHomeScore());
        match.updateAwayScore(request.getAwayScore());

        eventPublisher.publishScoreChanged(matchId, request.getHomeScore(), request.getAwayScore());
        MatchDetailDocument savedDetail = finalizer.saveAdminFinish(match, detail, null, false);
        screenChanges.football(before, match, detail, savedDetail, false);
    }

    /**
     * 추가시간 수정
     */
    @Transactional
    public void updateAdditionalTime(Long matchId, FootballAdditionalTimeUpdateRequest request) {

        MatchDetailDocument matchDetailDocument = findFootballMatchDetailDocumentByMatchId(matchId);

        resolveFootballDetail(matchDetailDocument.getSportDetail());

        Integer firstHalf = request.getFirstHalf();
        Integer secondHalf = request.getSecondHalf();
        Integer extraFirstHalf = request.getExtraFirstHalf();
        Integer extraSecondHalf = request.getExtraSecondHalf();

        FootballAdditionalTime newAdditionalTime = FootballAdditionalTime.of(
                firstHalf,
                secondHalf,
                extraFirstHalf,
                extraSecondHalf
        );

        footballMatchDetailRepository.updateAdditionalTime(matchId, newAdditionalTime);
    }

    /**
     * 경기 스텟 수정
     */
    @Transactional
    public void updateFootballStats(Long matchId, FootballStatsUpdateRequest request) {
        validatePossession(request);

        MatchDetailDocument matchDetailDocument = findFootballMatchDetailDocumentByMatchId(matchId);

        resolveFootballDetail(matchDetailDocument.getSportDetail());

        FootballStats newHomeStats = request.getHomeStats().toFootballStats();
        FootballStats newAwayStats = request.getAwayStats().toFootballStats();

        footballMatchDetailRepository.updateStats(matchId, newHomeStats, newAwayStats);
    }

    /**
     * 점유율 합산 값이 100인지 검증
     */
    private void validatePossession(FootballStatsUpdateRequest request) {
        Integer homePossession = request.getHomeStats().getPossession();
        Integer awayPossession = request.getAwayStats().getPossession();

        if (homePossession == null && awayPossession == null) {
            return;
        }

        if (homePossession == null
                || awayPossession == null
                || homePossession < 0
                || homePossession > 100
                || awayPossession < 0
                || awayPossession > 100
                || homePossession + awayPossession != 100) {
            throw new BusinessException(
                    ErrorCode.INVALID_PARAMETER,
                    "점유율의 합계가 100이어야 합니다."
            );
        }
    }

    /**
     * 승부차기 점수 수정
     */
    @Transactional
    public void updateShootOutScore(Long matchId, FootballShootOutScoreUpdateRequest request) {

        MatchDetailDocument matchDetailDocument = findFootballMatchDetailDocumentByMatchId(matchId);
        FootballDetail footballDetail = resolveFootballDetail(matchDetailDocument.getSportDetail());

        Match match = findMatchByMatchId(matchId);
        State before = State.of(match, matchDetailDocument);
        FootballDetail newFootballDetail = footballDetail.withShootOutScore(request.toFootballShootOutScore());
        MatchDetailDocument newMatchDetailDocument = matchDetailDocument.withSportDetail(newFootballDetail);

        footballMatchDetailRepository.updateShootOutScore(matchId, newFootballDetail.getShootOutScore());

        MatchDetailDocument savedDetail = finalizer.saveAdminFinish(match, newMatchDetailDocument,
                newFootballDetail.getShootOutScore(), false);
        // 승부차기 점수 변경 이벤트 발행
        eventProcessorRegistry.process(matchDetailDocument, savedDetail);
        screenChanges.football(before, match, matchDetailDocument, savedDetail, false);
    }

    /**
     * 축구 phase 전환
     * 전반전 시작, 경기종료 => 경기 상태 변경 필요
     * 그 외 => 진행중 상태 검증 필요
     */
    @Transactional
    public void updatePhase(Long matchId, FootballPhaseTransitionRequest request) {

        Match match = findMatchByMatchId(matchId);
        MatchDetailDocument matchDetailDocument = findMatchDetailDocumentByMatchId(matchId);

        validateFootballMatch(match, matchDetailDocument);

        FootballDetail footballDetail = resolveFootballDetail(matchDetailDocument.getSportDetail());
        FootballPhase newPhase = request.getFootballPhase();

        validatePhaseTransition(newPhase, match.getStatusCode());

        State before = State.of(match, matchDetailDocument);
        FootballDetail newFootballDetail = footballDetail.withFootballClock(FootballClock.startPhase(newPhase));
        MatchDetailDocument newMatchDetailDocument = matchDetailDocument.withSportDetail(newFootballDetail);

        footballMatchDetailRepository.updateClock(matchId, newFootballDetail.getClock());

        // Phase 변경 이벤트 발행
        eventProcessorRegistry.process(matchDetailDocument, newMatchDetailDocument);

        if (newPhase == FootballPhase.FIRST_HALF) {
            updateMatchStatusAndPublishEvent(match, newMatchDetailDocument, MatchStatus.IN_PLAY);
        }

        if (newPhase == FootballPhase.FULL_TIME) {
            MatchDetailDocument finished = finalizer.saveAdminFinish(match, matchDetailDocument, null, true);
            var finishedDetail = resolveFootballDetail(finished.getSportDetail());
            newMatchDetailDocument = finished.withSportDetail(finishedDetail.withFootballClock(newFootballDetail.getClock()));
            updateMatchStatusAndPublishEvent(match, newMatchDetailDocument, MatchStatus.ENDED);
        }
        screenChanges.football(before, match, matchDetailDocument, newMatchDetailDocument, false);
    }

    /**
     * 축구 시간 보정
     */
    @Transactional
    public void correctClock(Long matchId, FootballClockCorrectionRequest request) {

        MatchDetailDocument matchDetailDocument = findFootballMatchDetailDocumentByMatchId(matchId);

        FootballDetail footballDetail = resolveFootballDetail(matchDetailDocument.getSportDetail());
        FootballClock clock = resolveRequiredClock(footballDetail);

        FootballClock correctedClock = clock.correctPhaseElapsedSeconds(
                request.getElapsedMinutes(),
                request.getElapsedSeconds()
        );

        footballMatchDetailRepository.updateClock(matchId, correctedClock);

        // 시간 보정 이벤트 발행
        String clockDisplayText = footballClockDisplayTextResolver.resolve(correctedClock);
        eventPublisher.publishFootballClockChanged(matchId, correctedClock, clockDisplayText);
        Match match = findMatchByMatchId(matchId);
        screenChanges.football(State.of(match, matchDetailDocument), match, matchDetailDocument,
                matchDetailDocument.withSportDetail(footballDetail.withFootballClock(correctedClock)), true);
    }

    /**
     * 경기 시각 일시정지
     */
    @Transactional
    public void pauseClock(Long matchId) {

        MatchDetailDocument matchDetailDocument = findFootballMatchDetailDocumentByMatchId(matchId);

        FootballDetail footballDetail = resolveFootballDetail(matchDetailDocument.getSportDetail());
        FootballClock clock = resolveRequiredClock(footballDetail);

        // 이미 clock 이 멈춘 상태인 경우는 무시
        if (Boolean.FALSE.equals(clock.getRunning())) {
            return;
        }

        Match match = findMatchByMatchId(matchId);
        FootballClock newClock = clock.pause();
        FootballDetail newFootballDetail = footballDetail.withFootballClock(newClock);
        MatchDetailDocument newMatchDetailDocument = matchDetailDocument.withSportDetail(newFootballDetail);

        footballMatchDetailRepository.updateClock(matchId, newClock);

        eventProcessorRegistry.process(matchDetailDocument, newMatchDetailDocument);
        screenChanges.football(State.of(match, matchDetailDocument), match, matchDetailDocument,
                newMatchDetailDocument, false);
    }

    /**
     * 경기 시각 재시작
     */
    @Transactional
    public void resumeClock(Long matchId) {

        Match match = findMatchByMatchId(matchId);
        MatchDetailDocument matchDetailDocument = findFootballMatchDetailDocumentByMatchId(matchId);

        FootballDetail footballDetail = resolveFootballDetail(matchDetailDocument.getSportDetail());
        FootballClock clock = resolveRequiredClock(footballDetail);

        // 이미 clock 이 동작중인 상태인 경우는 무시
        if (Boolean.TRUE.equals(clock.getRunning())) {
            return;
        }

        // clock 이 멈춰야 하는 phase 인 경우에는 예외 발생
        if (!clock.getPhase().isClockRunningPhase()) {
            throw new BusinessException(ErrorCode.MATCH_CLOCK_NOT_RESUMABLE);
        }

        if (match.getStatusCode() != MatchStatus.IN_PLAY) {
            throw new BusinessException(ErrorCode.MATCH_CLOCK_NOT_RESUMABLE, "진행중인 경기에서만 타이머를 재개할 수 있습니다.");
        }

        FootballClock newClock = clock.resume();
        FootballDetail newFootballDetail = footballDetail.withFootballClock(newClock);
        MatchDetailDocument newMatchDetailDocument = matchDetailDocument.withSportDetail(newFootballDetail);

        footballMatchDetailRepository.updateClock(matchId, newClock);

        eventProcessorRegistry.process(matchDetailDocument, newMatchDetailDocument);
        screenChanges.football(State.of(match, matchDetailDocument), match, matchDetailDocument,
                newMatchDetailDocument, false);
    }

    private Match findMatchByMatchId(Long matchId) {
        return matchRepository.findById(matchId)
                .orElseThrow(() -> new BusinessException(ErrorCode.MATCH_NOT_FOUND));
    }

    private MatchDetailDocument findMatchDetailDocumentByMatchId(Long matchId) {
        return matchDetailRepository.findById(matchId)
                .orElseThrow(() -> new BusinessException(ErrorCode.MATCH_DETAIL_NOT_FOUND));
    }

    private MatchDetailDocument findFootballMatchDetailDocumentByMatchId(Long matchId) {
        MatchDetailDocument matchDetailDocument = findMatchDetailDocumentByMatchId(matchId);

        if (matchDetailDocument.getType() != SportCode.FOOTBALL) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER, "축구 경기 상세 정보가 아닙니다.");
        }

        return matchDetailDocument;
    }

    private FootballDetail resolveFootballDetail(SportDetail sportDetail) {
        if (sportDetail == null) {
            return FootballDetail.empty();
        }

        if (!(sportDetail instanceof FootballDetail footballDetail)) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER, "축구 상세 정보가 아닙니다.");
        }

        return footballDetail;
    }

    /**
     * FootballClock 이 존재하는지 검증
     */
    private FootballClock resolveRequiredClock(FootballDetail footballDetail) {
        FootballClock clock = footballDetail.getClock();
        if (clock == null
                || clock.getPhase() == null
                || clock.getClockSyncedAt() == null
                || clock.getPhaseElapsedSeconds() == null
                || clock.getRunning() == null) {
            throw new BusinessException(ErrorCode.MATCH_CLOCK_NOT_INITIALIZED);
        }

        return clock;
    }

    private void validateFootballMatch(Match match, MatchDetailDocument currentMatchDetailDocument) {
        // 경기 종목 사전 검증
        SportCode sportCode = sportCodeResolver.resolveByInternalSportId(match.getSportId());
        if (sportCode != SportCode.FOOTBALL) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER, "축구 경기 상세 정보 수정 요청이 아닙니다.");
        }

        // 축구 경기 검증
        if (currentMatchDetailDocument.getType() != SportCode.FOOTBALL) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER, "축구 경기 상세 정보 수정 요청이 아닙니다.");
        }
    }

    /**
     * 경기 상태 업데이트 및 이벤트 발행
     */
    private void updateMatchStatusAndPublishEvent(
            Match match,
            MatchDetailDocument matchDetailDocument,
            MatchStatus newStatus) {

        if (Objects.equals(match.getStatusCode(), newStatus)) {
            return;
        }

        match.updateStatus(newStatus);

        MatchStatusDisplayResponse matchStatusDisplayResponse = matchStatusDisplayResolver.resolve(match, matchDetailDocument);

        eventPublisher.publishMatchStatusChanged(match.getId(), newStatus, matchStatusDisplayResponse.getDisplayText());
    }

    /**
     * Phase 전환 시, 전반전 시작이나 경기 종료가 아닌 나머지 Phase 의 경우 기존 경기 상태가 IN_PLAY 인지 검증한다.
     */
    private void validatePhaseTransition(FootballPhase newPhase, MatchStatus currentStatus) {

        boolean isInplayPhase = newPhase != FootballPhase.FIRST_HALF && newPhase != FootballPhase.FULL_TIME;

        if (isInplayPhase && currentStatus != MatchStatus.IN_PLAY) {
            throw new BusinessException(ErrorCode.MATCH_INVALID_STATUS, "진행중인 경기가 아닙니다.");
        }
    }

}
