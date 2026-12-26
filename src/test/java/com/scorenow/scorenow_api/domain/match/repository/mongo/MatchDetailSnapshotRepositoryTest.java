package com.scorenow.scorenow_api.domain.match.repository.mongo;

import com.mongodb.client.result.UpdateResult;
import com.scorenow.scorenow_api.domain.match.document.MatchDetailDocument;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball.BaseballDetail;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball.BaseballHalfInning;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball.BaseballInningScores;
import com.scorenow.scorenow_api.domain.sport.model.SportCode;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MatchDetailSnapshotRepositoryTest {
    private final MongoTemplate mongo = mock(MongoTemplate.class);
    private final MatchDetailRepositoryImpl repository = new MatchDetailRepositoryImpl(null, mongo);
    private final BaseballDetail currentDetail = BaseballDetail.builder().pitcher("등록 투수").build();
    private final MatchDetailDocument current = MatchDetailDocument.builder()
            .id(42L).type(SportCode.BASEBALL).sportDetail(currentDetail).build();
    private final BaseballDetail inningUpdate = BaseballDetail.builder()
            .inningScores(BaseballInningScores.of(Map.of(BaseballHalfInning.FIRST_INNING_TOP, 1)))
            .currentHalfInning(BaseballHalfInning.FIRST_INNING_TOP)
            .build();

    @Test
    void 기존_야구_문서의_이닝과_초말과_계산_점수만_쓰기_요청에_포함한다() {
        when(mongo.updateFirst(any(Query.class), any(Update.class), eq(MatchDetailDocument.class)))
                .thenAnswer(invocation -> {
                    Query query = invocation.getArgument(0);
                    Update update = invocation.getArgument(1);
                    assertThat(query.getQueryObject()).containsEntry("_id", 42L).containsEntry("type", SportCode.BASEBALL);
                    assertThat(update.getUpdateObject().get("$set", Document.class).keySet())
                            .containsExactlyInAnyOrder("sportDetail.inningScores", "sportDetail.currentHalfInning",
                                    "sportDetail.calculatedScore", "updated_at");
                    return UpdateResult.acknowledged(1, 0L, null);
                });

        repository.updateSnapshotDetail(current, inningUpdate, inningUpdate);
    }

    @Test
    void 쓰기_확인이_없거나_기존_문서에_일치하지_않으면_실패한다() {
        when(mongo.updateFirst(any(Query.class), any(Update.class), eq(MatchDetailDocument.class)))
                .thenReturn(UpdateResult.unacknowledged(), UpdateResult.acknowledged(0, 0L, null));

        assertThatThrownBy(() -> repository.updateSnapshotDetail(current, inningUpdate, inningUpdate))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> repository.updateSnapshotDetail(current, inningUpdate, inningUpdate))
                .isInstanceOf(IllegalStateException.class);
    }
}
