package com.scorenow.scorenow_api.domain.match.repository;

import com.scorenow.scorenow_api.domain.match.document.MatchCommentaryDocument;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface MatchCommentaryRepository {
    MatchCommentaryDocument save(MatchCommentaryDocument commentary);

    Optional<MatchCommentaryDocument> findById(String id);

    List<MatchCommentaryDocument> findAllById(Set<String> ids);

    List<MatchCommentaryDocument> findVisibleCommentaries(Long matchId);

    boolean existsVisibleCommentary(Long matchId, String commentaryId);

    boolean deleteVisibleCommentary(Long matchId, String commentaryId);
}
