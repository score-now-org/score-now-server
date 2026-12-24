package com.scorenow.scorenow_api.domain.match.service;

import com.scorenow.scorenow_api.domain.match.dto.MatchCandidate;
import com.scorenow.scorenow_api.domain.match.dto.sync.MatchViewRequest;
import com.scorenow.scorenow_api.domain.match.entity.MatchStatus;
import com.scorenow.scorenow_api.domain.match.realtime.MatchRealtimeEventPublisher;
import com.scorenow.scorenow_api.domain.match.repository.jpa.MatchRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static com.scorenow.scorenow_api.domain.match.entity.MatchStatus.*;

@Service
@RequiredArgsConstructor
public class InplayCandidateStatusUpdateService {

    private final MatchRepository matchRepository;
    private final MatchRealtimeEventPublisher eventPublisher;

    @Transactional
    public int updateInplayStatuses(List<MatchCandidate> candidates) {
        return transitionStatus(candidates, IN_PLAY);
    }

    @Transactional
    public int updateToBeFixedStatuses(List<MatchCandidate> candidates) {
        return transitionStatus(candidates, TO_BE_FIXED);
    }

    private int transitionStatus(List<MatchCandidate> candidates, MatchStatus matchStatus) {
        int updatedCount = 0;
        // 여러 경기 행을 잠글 때는 항상 ID 순으로 잠근다.
        for (Long id : candidates.stream().map(MatchCandidate::getMatchId).distinct().sorted().toList()) {
            var match = matchRepository.findByIdForUpdate(id).orElse(null);
            if (match == null || !MatchViewRequest.isEligible(match) || match.getStatusCode() != NOT_STARTED) {
                continue;
            }
            match.updateStatus(matchStatus);
            updatedCount++;
            MatchDetailService.afterCommit(() ->
                    eventPublisher.publishMatchStatusChanged(id, matchStatus, matchStatus.getDescription()));
        }
        return updatedCount;
    }
}
