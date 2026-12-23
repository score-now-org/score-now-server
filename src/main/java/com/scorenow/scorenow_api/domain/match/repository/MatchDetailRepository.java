package com.scorenow.scorenow_api.domain.match.repository;

import com.scorenow.scorenow_api.domain.match.document.MatchDetailDocument;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.SportDetail;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball.BaseballDetail;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballResultRecord;

import java.util.List;
import java.util.Optional;

public interface MatchDetailRepository {
    Optional<MatchDetailDocument> findById(Long matchId);

    List<MatchDetailDocument> findAllById(List<Long> matchIds);

    MatchDetailDocument save(MatchDetailDocument detail);

    void updateCurrentCommentary(Long matchId, String content, String commentaryId, boolean highlighted);

    void clearCurrentCommentaryIfMatches(Long matchId, String commentaryId);

    void upsertMatchDetail(MatchDetailDocument matchDetailDocument);

    void updateBaseballInningState(MatchDetailDocument current, BaseballDetail detail);

    void updateFootballResultRecord(Long matchId, FootballResultRecord record);

    void updateSnapshotDetail(MatchDetailDocument current, SportDetail incoming, SportDetail merged);

    void createInitialMatchDetailIfAbsent(MatchDetailDocument initialDocument);
}
