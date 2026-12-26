package com.scorenow.scorenow_api.domain.match.repository.mongo;

import com.mongodb.client.result.UpdateResult;
import com.scorenow.scorenow_api.domain.match.document.MatchDetailDocument;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.SportDetail;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball.BaseballDetail;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballDetail;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballResultRecord;
import com.scorenow.scorenow_api.domain.sport.model.SportCode;
import com.scorenow.scorenow_api.domain.match.repository.MatchDetailRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Objects;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class MatchDetailRepositoryImpl implements MatchDetailRepository {
    private final MatchDetailMongoRepository mongoRepository;
    private final MongoTemplate mongoTemplate;

    @Override
    public MatchDetailDocument save(MatchDetailDocument matchDetailDocument) {
        return mongoRepository.save(matchDetailDocument);
    }

    @Override
    public Optional<MatchDetailDocument> findById(Long matchId) {
        return mongoRepository.findById(matchId);
    }

    @Override
    public List<MatchDetailDocument> findAllById(List<Long> matchIds) {
        return mongoRepository.findAllById(matchIds);
    }

    @Override
    public void updateCurrentCommentary(Long matchId, String content, String commentaryId, boolean highlighted) {
        Query query = new Query(Criteria.where("_id").is(matchId));
        LocalDateTime now = LocalDateTime.now();

        Update update = new Update()
                .set("currentCommentary", content)
                .set("currentCommentaryId", commentaryId)
                .set("currentCommentaryHighlighted", highlighted)
                .set("updated_at", now);

        mongoTemplate.updateFirst(query, update, MatchDetailDocument.class);
    }

    @Override
    public void clearCurrentCommentaryIfMatches(Long matchId, String commentaryId) {
        Query query = new Query(Criteria.where("_id").is(matchId)
                .and("currentCommentaryId").is(commentaryId));
        Update update = new Update()
                .unset("currentCommentary")
                .unset("currentCommentaryId")
                .set("currentCommentaryHighlighted", false)
                .set("updated_at", LocalDateTime.now());

        mongoTemplate.updateFirst(query, update, MatchDetailDocument.class);
    }

    @Override
    public void upsertMatchDetail(MatchDetailDocument matchDetailDocument) {
        Query query = new Query(Criteria.where("_id").is(matchDetailDocument.getId()));
        LocalDateTime now = LocalDateTime.now();

        Update update = new Update()
                .setOnInsert("created_at", now)
                .set("type", matchDetailDocument.getType())           // 종목 타입
                .set("sportDetail", matchDetailDocument.getSportDetail())  // 종목 별 상세 정보
                .set("updated_at", now);

        UpdateResult result = mongoTemplate.upsert(query, update, MatchDetailDocument.class);
        if (!result.wasAcknowledged()) {
            throw new IllegalStateException("경기 상세 저장을 확인할 수 없습니다.");
        }
    }

    @Override
    public void updateBaseballInningState(MatchDetailDocument current, BaseballDetail detail) {
        if (current.getSportDetail() == null) {
            upsertMatchDetail(current.withSportDetail(detail));
            return;
        }

        Query query = Query.query(Criteria.where("_id").is(current.getId()).and("type").is(SportCode.BASEBALL)
                .and("sportDetail").ne(null));
        Update update = new Update().set("updated_at", LocalDateTime.now());
        setBaseballInningState(update, detail);
        UpdateResult result = mongoTemplate.updateFirst(query, update, MatchDetailDocument.class);
        if (!result.wasAcknowledged() || result.getMatchedCount() != 1) {
            throw new IllegalStateException("야구 이닝 기록 저장을 확인할 수 없습니다.");
        }
    }

    private void setBaseballInningState(Update update, BaseballDetail detail) {
        update.set("sportDetail.inningScores", detail.getInningScores())
                .set("sportDetail.currentHalfInning", detail.getCurrentHalfInning())
                .set("sportDetail.calculatedScore", detail.getCalculatedScore());
    }

    @Override
    public void updateFootballResultRecord(Long matchId, FootballResultRecord record) {
        Query query = Query.query(Criteria.where("_id").is(matchId).and("type").is(SportCode.FOOTBALL)
                .and("sportDetail").ne(null));
        UpdateResult result = mongoTemplate.updateFirst(query,
                new Update().set("sportDetail.resultRecord", record).set("updated_at", LocalDateTime.now()),
                MatchDetailDocument.class);
        if (!result.wasAcknowledged() || result.getMatchedCount() != 1) {
            throw new IllegalStateException("축구 종료 결과 저장을 확인할 수 없습니다.");
        }
    }

    @Override
    public void updateSnapshotDetail(MatchDetailDocument current, SportDetail incoming, SportDetail merged) {
        Criteria target = Criteria.where("_id").is(current.getId()).and("type").is(current.getType());
        Update update = new Update().set("updated_at", LocalDateTime.now());

        if (current.getSportDetail() == null) {
            target.and("sportDetail").is(null);
            update.set("sportDetail", merged);
        } else if (incoming instanceof FootballDetail football && merged instanceof FootballDetail mergedFootball
                && current.getSportDetail() instanceof FootballDetail before) {
            updateFootballSnapshot(update, football, before, mergedFootball);
        } else if (merged instanceof BaseballDetail baseball && merged != current.getSportDetail()) {
            setBaseballInningState(update, baseball);
        }

        UpdateResult result = mongoTemplate.updateFirst(Query.query(target), update, MatchDetailDocument.class);
        if (!result.wasAcknowledged() || result.getMatchedCount() != 1) {
            throw new IllegalStateException("스냅샷 상세 저장을 확인할 수 없습니다.");
        }
    }

    private void updateFootballSnapshot(Update update, FootballDetail incoming, FootballDetail before, FootballDetail merged) {
        if (!Objects.equals(before.getResultRecord(), merged.getResultRecord())) {
            update.set("sportDetail.resultRecord", merged.getResultRecord());
        }
        if (incoming.getClock() != null) {
            update.set("sportDetail.clock", merged.getClock());
        }
        if (before.getShootOutScore() != merged.getShootOutScore()) {
            update.set("sportDetail.shootOutScore", merged.getShootOutScore());
        }
        if (incoming.getAdditionalTime() != null) {
            update.set("sportDetail.additionalTime", merged.getAdditionalTime());
        }
        if (incoming.getHomeStats() != null) {
            update.set("sportDetail.homeStats", merged.getHomeStats());
        }
        if (incoming.getAwayStats() != null) {
            update.set("sportDetail.awayStats", merged.getAwayStats());
        }
    }

    @Override
    public void createInitialMatchDetailIfAbsent(MatchDetailDocument initialDocument) {
        Query query = new Query(Criteria.where("_id").is(initialDocument.getId()));
        LocalDateTime now = LocalDateTime.now();

        Update update = new Update()
                .setOnInsert("_id", initialDocument.getId())
                .setOnInsert("type", initialDocument.getType())
                .setOnInsert("sportDetail", initialDocument.getSportDetail())
                .setOnInsert("currentCommentaryHighlighted", false)    // boolean 타입이므로 기본값 세팅이 필요
                .setOnInsert("created_at", now)
                .setOnInsert("updated_at", now);

        mongoTemplate.upsert(query, update, MatchDetailDocument.class);
    }

}
