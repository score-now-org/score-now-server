package com.scorenow.scorenow_api.domain.match.service.sportdetail.synchronizer;

import com.scorenow.scorenow_api.domain.match.dto.sync.MatchDetailSyncStadium;
import com.scorenow.scorenow_api.domain.match.entity.Match;
import com.scorenow.scorenow_api.domain.match.service.MatchDetailService;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.normalizer.BaseballDetailNormalizer;
import com.scorenow.scorenow_api.domain.sport.model.SportCode;
import com.scorenow.scorenow_api.external.betsapi.BetsApiClient;
import com.scorenow.scorenow_api.external.betsapi.dto.BetsBaseballViewResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class BaseballInplayMatchDetailSynchronizer implements InplayMatchDetailSynchronizer {
    private final BetsApiClient betsApiClient;
    private final MatchDetailService matchDetailService;
    private final BaseballDetailNormalizer normalizer;
    private final MatchViewBatchSync batchSync;

    @Override
    public SportCode type() {
        return SportCode.BASEBALL;
    }

    @Override
    public void sync(SportCode sportCode, List<Match> matches) {
        batchSync.sync(sportCode, matches, ids -> {
            var response = betsApiClient.getBaseballEventView(ids);
            return response == null ? null : response.getResults();
        }, BetsBaseballViewResponse.ViewResult::getId, BetsBaseballViewResponse.ViewResult::getSportId,
                BetsBaseballViewResponse.ViewResult::getTimeStatus, (request, result) -> {
                    var detail = normalizer.normalize(result);
                    var snapshot = AutomaticBetsViewSnapshotMapper.baseball(
                            request.matchId(), result, resolveStadium(result.getExtra()), detail);
                    matchDetailService.updateViewMatchDetail(request, snapshot);
                });
    }

    private MatchDetailSyncStadium resolveStadium(BetsBaseballViewResponse.Extra extra) {
        if (extra == null || extra.getStadiumData() == null) {
            return null;
        }

        BetsBaseballViewResponse.StadiumData stadiumData = extra.getStadiumData();
        return new MatchDetailSyncStadium(stadiumData.getId(), stadiumData.getName(), stadiumData.getCity());
    }
}
