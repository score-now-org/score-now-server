package com.scorenow.scorenow_api.domain.match.service;

import com.scorenow.scorenow_api.domain.match.document.MatchDetailDocument;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballClock;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballDetail;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballFinalResult;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballFinalResult.*;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballPhase;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballShootOutScore;
import com.scorenow.scorenow_api.domain.match.dto.sync.FootballFinishInput;
import com.scorenow.scorenow_api.domain.match.entity.Match;
import com.scorenow.scorenow_api.domain.match.entity.MatchStatus;
import com.scorenow.scorenow_api.domain.match.realtime.MatchRealtimeEventPublisher;
import com.scorenow.scorenow_api.domain.match.realtime.MatchScreenChangePublisher;
import com.scorenow.scorenow_api.domain.match.realtime.MatchScreenChangePublisher.State;
import com.scorenow.scorenow_api.domain.match.repository.MatchDetailRepository;
import com.scorenow.scorenow_api.domain.match.service.statusdisplay.MatchStatusDisplayResolver;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.processor.SportDetailEventProcessorRegistry;
import com.scorenow.scorenow_api.domain.sport.model.SportCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Objects;

@Slf4j
@Component
@RequiredArgsConstructor
public class FootballMatchFinalizer {

    private final MatchDetailRepository repository;
    private final MatchRealtimeEventPublisher publisher;
    private final MatchStatusDisplayResolver statusDisplay;
    private final MatchScreenChangePublisher screenChanges;
    private final SportDetailEventProcessorRegistry legacyDetails;

    // View·Ended 호출자가 같은 경기 행을 잠근 트랜잭션 안에서 호출한다.
    public boolean finish(Match match, FootballFinishInput input) {
        return finish(match, input, null);
    }

    public boolean finish(Match match, FootballFinishInput input, FootballDetail closingView) {
        Long matchId = match.getId();
        MatchDetailDocument current;
        FootballDetail football;
        FootballFinalResult result;
        FootballDetail merged;
        boolean detailChanged;
        try {
            current = repository.findById(matchId).orElseGet(() -> createDetail(matchId));
            if (current.getType() != SportCode.FOOTBALL) {
                throw new IllegalStateException("축구 종료를 적용할 경기 상세 종목이 일치하지 않습니다.");
            }

            football = current.getSportDetail() == null ? FootballDetail.empty() : (FootballDetail) current.getSportDetail();
            result = merge(matchId, football, input);
            detailChanged = !Objects.equals(result, football.getFinalResult());
            FootballDetail delta = closingView == null ? FootballDetail.empty() : closingView;
            merged = MatchDetailService.mergeFootballDetail(football, delta).toBuilder().finalResult(result).build();
            if (detailChanged || closingView != null) {
                repository.updateSnapshotDetail(current, delta.toBuilder().finalResult(result).build(), merged);
            }
        } catch (RuntimeException failure) {
            log.warn("축구 종료 Mongo 저장 단계 실패. matchId:{}, source:{}", matchId, input.source(), failure);
            throw failure;
        }

        State before = State.of(match, current);
        Score score = result.total() == null ? null : result.total().score();
        boolean scoreChanged = score != null && !score.matches(match.getHomeScore(), match.getAwayScore());
        boolean statusChanged = match.getStatusCode() != MatchStatus.ENDED;
        if (scoreChanged) {
            match.updateHomeScore(score.homeScore());
            match.updateAwayScore(score.awayScore());
        }
        if (statusChanged) {
            match.updateStatus(MatchStatus.ENDED);
        }
        if (detailChanged || scoreChanged || statusChanged) {
            MatchDetailDocument saved = current.withSportDetail(merged);
            MatchDetailDocument original = current;
            String displayText = statusChanged && input.source() == Source.VIEW
                    ? statusDisplay.resolve(match, saved).getDisplayText() : MatchStatus.ENDED.getDescription();
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    if (scoreChanged) {
                        publisher.publishScoreChanged(matchId, score.homeScore(), score.awayScore());
                    }
                    if (closingView != null) {
                        legacyDetails.process(original, saved);
                    }
                    if (statusChanged) {
                        publisher.publishMatchStatusChanged(matchId, MatchStatus.ENDED, displayText);
                    }
                }

                @Override
                public void afterCompletion(int status) {
                    if (status != STATUS_COMMITTED) {
                        log.warn("축구 종료 MySQL 저장 단계 실패. matchId:{}, source:{}", matchId, input.source());
                    }
                }
            });
            screenChanges.football(before, match, current, saved, false);
        }
        return detailChanged || scoreChanged || statusChanged;
    }

    MatchDetailDocument saveAdminFinish(Match match, MatchDetailDocument document,
            FootballShootOutScore correctedShootOut, boolean finishing) {
        if ((!finishing && match.getStatusCode() != MatchStatus.ENDED)
                || !(document.getSportDetail() instanceof FootballDetail detail)
                || match.getHomeScore() == null || match.getAwayScore() == null) {
            return document;
        }

        var previous = detail.getFinalResult();
        FootballPhase phase = detail.getClock() == null ? null : detail.getClock().getPhase();
        var confirmedPeriod = previous == null || previous.total() == null ? null : previous.total().period();
        if (confirmedPeriod == null && phase != null) {
            confirmedPeriod = switch (phase) {
                case SECOND_HALF -> FootballFinalResult.FinishType.REGULATION;
                case EXTRA_FIRST_HALF, EXTRA_SECOND_HALF, EXTRA_TIME_ENDED, PENALTY_SHOOTOUT ->
                        FootballFinalResult.FinishType.EXTRA_TIME;
                default -> null;
            };
        }

        var score = new FootballFinalResult.Score(match.getHomeScore(), match.getAwayScore());
        boolean shootOutObserved = phase == FootballPhase.PENALTY_SHOOTOUT || correctedShootOut != null
                || (previous != null && previous.shootOutObserved());
        var kicks = previous == null ? null : previous.shootOut();
        FootballShootOutScore manual = correctedShootOut != null ? correctedShootOut
                : phase == FootballPhase.PENALTY_SHOOTOUT && finishing ? detail.getShootOutScore() : null;
        if (manual != null && manual.getHomeScore() != null && manual.getAwayScore() != null
                && manual.getHomeScore() >= 0 && manual.getAwayScore() >= 0
                && !manual.getHomeScore().equals(manual.getAwayScore())) {
            kicks = new FootballFinalResult.ShootOut(new FootballFinalResult.Score(
                    manual.getHomeScore(), manual.getAwayScore()), FootballFinalResult.Source.ADMIN);
        }
        if (!score.tied()) {
            kicks = null;
        }
        if (confirmedPeriod == null && shootOutObserved && score.tied() && kicks != null) {
            confirmedPeriod = FootballFinalResult.FinishType.EXTRA_TIME;
        }
        if (confirmedPeriod == null && previous == null) {
            return document;
        }
        var total = confirmedPeriod == null ? null : new FootballFinalResult.Total(
                score, confirmedPeriod, true, FootballFinalResult.Source.ADMIN);
        var result = new FootballFinalResult(total, kicks, shootOutObserved);
        if (result.equals(previous)) {
            return document;
        }
        FootballDetail merged = detail.toBuilder().finalResult(result).build();
        repository.updateSnapshotDetail(document, FootballDetail.builder().finalResult(result).build(), merged);
        return document.withSportDetail(merged);
    }

    private MatchDetailDocument createDetail(Long matchId) {
        MatchDetailDocument initial = MatchDetailDocument.builder()
                .id(matchId)
                .type(SportCode.FOOTBALL)
                .sportDetail(FootballDetail.empty())
                .build();
        repository.createInitialMatchDetailIfAbsent(initial);
        return initial;
    }

    private FootballFinalResult merge(Long matchId, FootballDetail detail, FootballFinishInput input) {
        FootballFinalResult prior = detail.getFinalResult();
        Total total = prior == null ? null : prior.total();
        ShootOut shootOut = prior == null ? null : prior.shootOut();

        FootballClock clock = detail.getClock();
        FootballPhase phase = clock == null ? null : clock.getPhase();
        boolean shootOutObserved = input.shootOutObserved()
                || phase == FootballPhase.PENALTY_SHOOTOUT
                || (prior != null && prior.shootOutObserved());
        boolean extraTimeObserved = input.extraTimeObserved() || shootOutObserved
                || phase == FootballPhase.EXTRA_FIRST_HALF || phase == FootballPhase.EXTRA_SECOND_HALF
                || phase == FootballPhase.EXTRA_TIME_ENDED
                || (total != null && total.period() == FinishType.EXTRA_TIME);
        boolean regulationConfirmed = input.regulationEnded()
                || (phase == FootballPhase.SECOND_HALF && clock.getPhaseElapsedSeconds() != null
                        && clock.getPhaseElapsedSeconds() >= 45 * 60)
                || (total != null && total.period() == FinishType.REGULATION);

        Total incoming = null;
        if (input.extraTime() != null) {
            incoming = new Total(input.extraTime(), FinishType.EXTRA_TIME, true, input.source());
        } else if (!extraTimeObserved) {
            if (input.regulation() != null) {
                incoming = new Total(input.regulation(), FinishType.REGULATION, true, input.source());
            } else if (regulationConfirmed && input.fallback() != null) {
                incoming = new Total(input.fallback(), FinishType.REGULATION, false, input.source());
            }
        }
        if (incoming != null && incoming.canReplace(total)) {
            total = incoming;
        }

        Score candidate = input.shootOut();
        if (candidate != null && !candidate.tied()
                && (shootOut == null || input.source().compareTo(shootOut.source()) >= 0)) {
            shootOut = new ShootOut(candidate, input.source());
        }
        if (total != null && !total.score().tied() && (shootOut != null || (candidate != null && !candidate.tied()))) {
            log.warn("축구 종료 점수 충돌. matchId:{}, source:{}, total:{}, shootOut:{}",
                    matchId, input.source(), total.score(), shootOut == null ? candidate : shootOut.score());
            shootOut = null;
        }
        return new FootballFinalResult(total, shootOut, shootOutObserved);
    }
}
