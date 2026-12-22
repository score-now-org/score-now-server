package com.scorenow.scorenow_api.domain.match.service.sportdetail.synchronizer;

import com.scorenow.scorenow_api.domain.match.dto.sync.MatchViewRequest;
import com.scorenow.scorenow_api.domain.match.entity.Match;
import com.scorenow.scorenow_api.domain.match.entity.MatchStatus;
import com.scorenow.scorenow_api.domain.match.repository.jpa.MatchRepository;
import com.scorenow.scorenow_api.domain.sport.entity.SportExternalMapping;
import com.scorenow.scorenow_api.domain.sport.model.SportCode;
import com.scorenow.scorenow_api.domain.sport.repository.SportExternalMappingRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;

import static com.scorenow.scorenow_api.domain.common.enums.DataOrigin.BETS;

@Slf4j
@Component
@RequiredArgsConstructor
public class MatchViewBatchSync {
    private static final int BATCH_SIZE = 10;

    private final MatchRepository matchRepository;
    private final SportExternalMappingRepository sportExternalMappingRepository;

    public <R> void sync(SportCode sport, List<Match> matches, Function<String, List<R>> fetch,
            Function<R, String> id, Function<R, String> externalSportId, Function<R, String> timeStatus,
            BiConsumer<MatchViewRequest, R> apply) {
        Map<String, MatchViewRequest> distinct = new LinkedHashMap<>();
        matches.stream().filter(MatchViewRequest::isEligible).map(MatchViewRequest::from)
                .forEach(request -> distinct.putIfAbsent(request.apiMatchId(), request));
        List<MatchViewRequest> targets = new ArrayList<>(distinct.values());
        Map<String, Optional<Long>> sports = new HashMap<>();

        for (int start = 0; start < targets.size(); start += BATCH_SIZE) {
            var candidates = targets.subList(start, Math.min(start + BATCH_SIZE, targets.size()));
            Map<String, MatchViewRequest> requested = refresh(candidates);
            if (requested.isEmpty()) {
                continue;
            }
            String ids = String.join(",", requested.keySet());
            List<R> response;
            try {
                response = fetch.apply(ids);
            } catch (Exception e) {
                // 외부 응답이나 예외 메시지에 인증 정보와 요청 URL이 포함될 수 있다.
                log.warn("View 요청 실패. sport={}, count={}, error={}", sport, requested.size(), e.getClass().getSimpleName());
                continue;
            }
            Map<String, R> results = new HashMap<>();
            Set<String> duplicates = new HashSet<>();
            if (response != null) {
                for (R result : response) {
                    if (result != null && requested.containsKey(id.apply(result))
                            && results.putIfAbsent(id.apply(result), result) != null) {
                        duplicates.add(id.apply(result));
                    }
                }
            }
            int missing = 0;
            int invalid = 0;
            for (var request : requested.values()) {
                R result = results.get(request.apiMatchId());
                if (result == null) {
                    missing++;
                    continue;
                }
                try {
                    if (duplicates.contains(request.apiMatchId())
                            || MatchStatus.findByCode(timeStatus.apply(result)) == null
                            || !matchesSport(request, externalSportId.apply(result), sports)) {
                        invalid++;
                        continue;
                    }
                    apply.accept(request, result);
                } catch (Exception e) {
                    log.warn("View 저장 실패. sport={}, matchId={}, status={}, error={}",
                            sport, request.matchId(), request.status(), e.getClass().getSimpleName());
                }
            }
            log.info("View 조회 완료. sport={}, requested={}, missing={}, invalid={}", sport, requested.size(), missing, invalid);
        }
    }

    private Map<String, MatchViewRequest> refresh(List<MatchViewRequest> candidates) {
        List<Long> ids = candidates.stream().map(MatchViewRequest::matchId).toList();
        Map<Long, Match> currentById = new HashMap<>();
        matchRepository.findAllById(ids).forEach(match -> currentById.put(match.getId(), match));
        Map<String, MatchViewRequest> ready = new LinkedHashMap<>();
        for (MatchViewRequest candidate : candidates) {
            Match current = currentById.get(candidate.matchId());
            if (current != null && candidate.stillAppliesTo(current)) {
                ready.put(candidate.apiMatchId(), MatchViewRequest.from(current));
            }
        }
        return ready;
    }

    private boolean matchesSport(MatchViewRequest request, String externalSportId, Map<String, Optional<Long>> sports) {
        return externalSportId != null && !externalSportId.isBlank()
                && sports.computeIfAbsent(externalSportId, id -> sportExternalMappingRepository
                        .findByProviderAndApiSportId(BETS, id).map(SportExternalMapping::getInternalSportId))
                .filter(request.sportId()::equals).isPresent();
    }
}
