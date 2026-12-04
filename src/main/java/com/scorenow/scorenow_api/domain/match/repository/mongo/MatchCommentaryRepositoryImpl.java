package com.scorenow.scorenow_api.domain.match.repository.mongo;

import com.scorenow.scorenow_api.domain.match.document.MatchCommentaryDocument;
import com.scorenow.scorenow_api.domain.match.repository.MatchCommentaryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.Set;

@Repository
@RequiredArgsConstructor
public class MatchCommentaryRepositoryImpl implements MatchCommentaryRepository {
    private final MatchCommentaryMongoRepository mongoRepository;

    @Override
    public MatchCommentaryDocument save(MatchCommentaryDocument commentary) {
        return mongoRepository.save(commentary);
    }

    @Override
    public Optional<MatchCommentaryDocument> findById(String id) {
        return mongoRepository.findById(id);
    }

    @Override
    public List<MatchCommentaryDocument> findAllById(Set<String> ids) {
        return mongoRepository.findAllById(ids);
    }

    @Override
    public List<MatchCommentaryDocument> findVisibleCommentaries(Long matchId) {
        return mongoRepository.findVisibleCommentaries(matchId);
    }

    @Override
    public boolean existsVisibleCommentary(Long matchId, String commentaryId) {
        return mongoRepository.existsByIdAndMatchIdAndVisibleTrue(commentaryId, matchId);
    }

    @Override
    public boolean deleteVisibleCommentary(Long matchId, String commentaryId) {
        return mongoRepository.deleteByIdAndMatchIdAndVisibleTrue(commentaryId, matchId) > 0;
    }
}
