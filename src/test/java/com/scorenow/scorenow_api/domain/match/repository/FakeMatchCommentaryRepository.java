package com.scorenow.scorenow_api.domain.match.repository;

import com.scorenow.scorenow_api.domain.match.document.MatchCommentaryDocument;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.*;

public class FakeMatchCommentaryRepository implements MatchCommentaryRepository {

    private final Map<String, MatchCommentaryDocument> database = new HashMap<>();

    @Override
    public MatchCommentaryDocument save(MatchCommentaryDocument commentary) {
        String id = generateId();
        database.put(id, commentary);

        ReflectionTestUtils.setField(commentary, "id", id);
        return database.get(id);
    }

    @Override
    public Optional<MatchCommentaryDocument> findById(String id) {
        return Optional.ofNullable(database.get(id));
    }

    @Override
    public List<MatchCommentaryDocument> findAllById(Set<String> ids) {
        return ids.stream().map(this::findById).flatMap(Optional::stream).toList();
    }

    @Override
    public boolean existsVisibleCommentary(Long matchId, String commentaryId) {
        return findById(commentaryId)
                .filter(commentary -> matchId.equals(commentary.getMatchId()))
                .filter(MatchCommentaryDocument::isVisible)
                .isPresent();
    }

    @Override
    public boolean deleteVisibleCommentary(Long matchId, String commentaryId) {
        return existsVisibleCommentary(matchId, commentaryId) && database.remove(commentaryId) != null;
    }

    @Override
    public List<MatchCommentaryDocument> findVisibleCommentaries(Long matchId) {
        return database.values().stream()
                .filter(matchCommentary -> matchId.equals(matchCommentary.getMatchId()))
                .filter(MatchCommentaryDocument::isVisible)
                .toList();
    }

    private static String generateId() {
        return UUID.randomUUID().toString();
    }
}
