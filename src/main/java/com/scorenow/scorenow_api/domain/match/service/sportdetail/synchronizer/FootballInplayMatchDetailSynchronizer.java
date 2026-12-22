package com.scorenow.scorenow_api.domain.match.service.sportdetail.synchronizer;

import com.scorenow.scorenow_api.domain.match.dto.sync.MatchDetailSyncStadium;
import com.scorenow.scorenow_api.domain.match.entity.Match;
import com.scorenow.scorenow_api.domain.match.service.MatchDetailService;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.normalizer.FootballDetailNormalizer;
import com.scorenow.scorenow_api.domain.sport.model.SportCode;
import com.scorenow.scorenow_api.external.betsapi.BetsApiClient;
import com.scorenow.scorenow_api.external.betsapi.dto.BetsFootballViewResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import com.scorenow.scorenow_api.domain.match.document.MatchLineupDocument;
import com.scorenow.scorenow_api.domain.match.entity.MatchStatus;
import com.scorenow.scorenow_api.domain.match.redis.InplayRedisService;
import com.scorenow.scorenow_api.domain.match.repository.mongo.MatchLineupRepository;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
@Slf4j
public class FootballInplayMatchDetailSynchronizer implements InplayMatchDetailSynchronizer {
    private final BetsApiClient betsApiClient;
    private final MatchDetailService matchDetailService;
    private final FootballDetailNormalizer normalizer;
    private final MatchViewBatchSync batchSync;
    private final MatchLineupRepository matchLineupRepository;
    private final InplayRedisService inplayRedisService;

    @Override
    public SportCode type() {
        return SportCode.FOOTBALL;
    }

    @Override
    public void sync(SportCode sportCode, List<Match> matches) {
        List<Long> lineupTargets = matches.stream().filter(match -> match.getStatusCode() != MatchStatus.ENDED)
                .map(Match::getId).toList();
        Set<Long> lineupIds = lineupTargets.isEmpty() ? Set.of() : matchLineupRepository.findByIdIn(lineupTargets).stream()
                .map(MatchLineupDocument::getId).collect(Collectors.toSet());
        batchSync.sync(sportCode, matches, ids -> {
            var response = betsApiClient.getFootballEventView(ids);
            return response == null ? null : response.getResults();
        }, BetsFootballViewResponse.ViewResult::getId, BetsFootballViewResponse.ViewResult::getSportId,
                BetsFootballViewResponse.ViewResult::getTimeStatus, (request, result) -> {
                    var detail = normalizer.normalize(result);
                    var snapshot = AutomaticBetsViewSnapshotMapper.football(
                            request.matchId(), result, resolveStadium(result.getExtra()), detail);
                    boolean applied = matchDetailService.updateViewMatchDetail(request, snapshot);
                    if (applied && request.status() != MatchStatus.ENDED
                            && (snapshot.status() == MatchStatus.IN_PLAY || snapshot.status() == MatchStatus.ENDED)
                            && !lineupIds.contains(request.matchId())) {
                        boolean enqueued = inplayRedisService.markSeenAndEnqueue(
                                String.valueOf(request.matchId()), String.valueOf(request.sportId()));
                        log.debug("라인업 큐 등록 여부={}, matchId={}", enqueued, request.matchId());
                    }
                });
    }

    private MatchDetailSyncStadium resolveStadium(BetsFootballViewResponse.Extra extra) {
        if (extra == null || extra.getStadiumData() == null) {
            return null;
        }

        BetsFootballViewResponse.StadiumData stadiumData = extra.getStadiumData();
        return new MatchDetailSyncStadium(stadiumData.getId(), stadiumData.getName(), stadiumData.getCity());
    }
}
