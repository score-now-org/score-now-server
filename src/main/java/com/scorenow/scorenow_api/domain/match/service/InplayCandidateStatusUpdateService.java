package com.scorenow.scorenow_api.domain.match.service;

import com.scorenow.scorenow_api.domain.match.document.MatchDetailDocument;
import com.scorenow.scorenow_api.domain.match.dto.MatchCandidate;
import com.scorenow.scorenow_api.domain.match.entity.Match;
import com.scorenow.scorenow_api.domain.match.entity.MatchStatus;
import com.scorenow.scorenow_api.domain.match.realtime.MatchRealtimeEventPublisher;
import com.scorenow.scorenow_api.domain.match.realtime.MatchScreenChangePublisher;
import com.scorenow.scorenow_api.domain.match.repository.MatchDetailRepository;
import com.scorenow.scorenow_api.domain.match.repository.jpa.MatchRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.scorenow.scorenow_api.domain.match.entity.MatchStatus.*;

@Service
@RequiredArgsConstructor
public class InplayCandidateStatusUpdateService {

    private final MatchRepository matchRepository;
    private final MatchDetailRepository matchDetailRepository;
    private final MatchRealtimeEventPublisher eventPublisher;
    private final MatchScreenChangePublisher screenChanges;

    @Transactional
    public int updateInplayStatuses(List<MatchCandidate> candidates) {
        return transitionStatus(candidates, IN_PLAY);
    }

    @Transactional
    public int updateToBeFixedStatuses(List<MatchCandidate> candidates) {
        return transitionStatus(candidates, TO_BE_FIXED);
    }

    private int transitionStatus(List<MatchCandidate> candidates, MatchStatus matchStatus) {
        if (candidates.isEmpty()) {
            return 0;
        }

        List<Long> candidateIds = candidates.stream().map(MatchCandidate::getMatchId).distinct().toList();
        List<Match> matches = matchRepository.findStatusTransitionMatchesForUpdate(candidateIds, NOT_STARTED);
        if (matches.isEmpty()) {
            return 0;
        }

        List<Long> matchIds = matches.stream().map(Match::getId).toList();
        Map<Long, MatchDetailDocument> details = new HashMap<>();
        matchDetailRepository.findAllById(matchIds).forEach(detail -> details.put(detail.getId(), detail));
        for (Match match : matches) {
            match.updateStatus(matchStatus);
            eventPublisher.publishMatchStatusChanged(match.getId(), matchStatus, matchStatus.getDescription());

            MatchDetailDocument detail = details.get(match.getId());
            if (detail == null) {
                detail = MatchDetailDocument.builder().id(match.getId()).type(match.getSport().getSportCode()).build();
            }
            screenChanges.statusChanged(match, detail);
        }

        return matches.size();
    }
}
