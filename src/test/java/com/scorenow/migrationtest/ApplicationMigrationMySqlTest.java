package com.scorenow.migrationtest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.data.domain.PageRequest;

import jakarta.persistence.EntityManager;

import com.scorenow.scorenow_api.ScorenowApiApplication;
import com.scorenow.scorenow_api.domain.common.enums.DataOrigin;
import com.scorenow.scorenow_api.domain.league.entity.League;
import com.scorenow.scorenow_api.domain.match.entity.Match;
import com.scorenow.scorenow_api.domain.match.entity.MatchStatus;
import com.scorenow.scorenow_api.domain.match.model.MatchAppStatusGroup;
import com.scorenow.scorenow_api.domain.push.enums.PushPlatform;
import com.scorenow.scorenow_api.domain.sport.entity.Sport;
import com.scorenow.scorenow_api.domain.sport.model.SportCode;
import com.scorenow.scorenow_api.domain.team.entity.Team;
import com.scorenow.scorenow_api.domain.user.entity.UserFcmToken;
import com.scorenow.scorenow_api.domain.user.repository.FavoriteMatchRepository;
import com.scorenow.scorenow_api.domain.user.service.FavoriteMatchService;
import com.scorenow.scorenow_api.domain.community.entity.CommunityCategory;
import com.scorenow.scorenow_api.domain.community.entity.CommunityPost;
import com.scorenow.scorenow_api.domain.community.repository.CommunityPostRepository;
import com.scorenow.scorenow_api.domain.community.service.CommunityPostQueryService;
import com.scorenow.scorenow_api.domain.user.entity.User;
import com.scorenow.scorenow_api.domain.user.enums.UserStatus;
import com.scorenow.scorenow_api.domain.user.repository.UserRepository;
import com.scorenow.scorenow_api.domain.user.service.UserBlockService;
import com.scorenow.scorenow_api.global.exception.BusinessException;
import com.scorenow.scorenow_api.global.exception.ErrorCode;

@EnabledIfEnvironmentVariable(named = "ADMIN_MIGRATION_DISPOSABLE_MYSQL", matches = "true")
@SpringBootTest(classes = ScorenowApiApplication.class, properties = {
        "spring.flyway.enabled=true", "spring.flyway.baseline-on-migrate=true", "spring.flyway.baseline-version=0",
        "spring.flyway.out-of-order=true", "spring.jpa.hibernate.ddl-auto=update", "spring.batch.jdbc.initialize-schema=always"
})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ApplicationMigrationMySqlTest {
    private static final String ROOT_URL = "jdbc:mysql://127.0.0.1:13308/";
    private static final String SCHEMA = "scorenow_migration_test_" + UUID.randomUUID().toString().replace("-", "");
    private static boolean created;

    @DynamicPropertySource
    static void disposableDatabase(DynamicPropertyRegistry properties) throws Exception {
        try (Connection connection = DriverManager.getConnection(ROOT_URL, "root", "");
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE DATABASE `" + SCHEMA + "`");
            created = true;
        }
        properties.add("spring.datasource.url", () -> ROOT_URL + SCHEMA);
        properties.add("spring.datasource.username", () -> "root");
        properties.add("spring.datasource.password", () -> "");
        properties.add("spring.datasource.driver-class-name", () -> "com.mysql.cj.jdbc.Driver");
    }

    @AfterAll
    static void removeDisposableDatabase() throws Exception {
        if (!created || !SCHEMA.matches("scorenow_migration_test_[0-9a-f]{32}")) return;
        try (Connection connection = DriverManager.getConnection(ROOT_URL, "root", "");
             Statement statement = connection.createStatement()) {
            statement.execute("DROP DATABASE `" + SCHEMA + "`");
        }
    }

    @Autowired DataSource dataSource;

    @Test
    void concurrentFavoriteRequestsCreateOneSubscriptionAndPageTokensCaseSensitively(
            @Autowired EntityManager em, @Autowired TransactionTemplate tx,
            @Autowired FavoriteMatchService favorites, @Autowired FavoriteMatchRepository rows) throws Exception {
        var ids = tx.execute(status -> {
            var user = User.builder().provider("test").socialId("fan").status(UserStatus.ACTIVE).build();
            var sport = Sport.builder().sportCode(SportCode.FOOTBALL).build();
            em.persist(user);
            em.persist(sport);
            var league = League.builder().sportId(sport.getId()).kName("league").build();
            var home = Team.builder().sport(sport).kName("home").dataOrigin(DataOrigin.MANUAL).build();
            var away = Team.builder().sport(sport).kName("away").dataOrigin(DataOrigin.MANUAL).build();
            em.persist(league);
            em.persist(home);
            em.persist(away);
            var match = Match.builder().sportId(sport.getId()).leagueId(league.getId()).homeId(home.getId())
                    .awayId(away.getId()).statusCode(MatchStatus.IN_PLAY).startAt(LocalDateTime.now()).build();
            em.persist(match);
            em.persist(new UserFcmToken("Phone", user, PushPlatform.IOS));
            em.persist(new UserFcmToken("phone", user, PushPlatform.AOS));
            return new Long[]{user.getId(), match.getId()};
        });
        var pool = Executors.newFixedThreadPool(2);
        var start = new CyclicBarrier(2);
        try {
            Callable<Void> register = () -> {
                start.await(5, TimeUnit.SECONDS);
                favorites.add(ids[0], ids[1]);
                return null;
            };
            var first = pool.submit(register);
            var second = pool.submit(register);
            first.get(15, TimeUnit.SECONDS);
            second.get(15, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
        assertThat(favorites.selectedIds(ids[0], List.of(ids[1]))).containsExactly(ids[1]);
        assertThat(rows.findFavorites(ids[0], null, null, null, null, MatchAppStatusGroup.allStatuses(),
                PageRequest.of(0, 2))).hasSize(1);
        var page = PageRequest.of(0, 1);
        assertThat(rows.findRecipientTokens(ids[1], UserStatus.ACTIVE, null, page)).containsExactly("Phone");
        assertThat(rows.findRecipientTokens(ids[1], UserStatus.ACTIVE, "Phone", page)).containsExactly("phone");
        favorites.remove(ids[0], ids[1]);
        assertThat(rows.findRecipientTokens(ids[1], UserStatus.ACTIVE, null, page)).isEmpty();
    }

    @Test
    void concurrentBlocksCreateOneRowAndPreventViewIncrements(@Autowired UserRepository users,
            @Autowired UserBlockService blocks, @Autowired CommunityPostRepository posts,
            @Autowired CommunityPostQueryService queries) throws Exception {
        User viewer = users.save(User.builder().provider("test").socialId("viewer").nickname("viewer")
                .status(UserStatus.ACTIVE).build());
        User author = users.save(User.builder().provider("test").socialId("author").nickname("author")
                .status(UserStatus.ACTIVE).build());
        Long postId = posts.save(CommunityPost.create(author, CommunityCategory.SOCCER, "title", "body")).getId();
        var pool = Executors.newFixedThreadPool(3);
        var start = new CyclicBarrier(3);
        try {
            Callable<Void> request = () -> {
                start.await(5, TimeUnit.SECONDS);
                blocks.block(viewer.getId(), author.getId());
                return null;
            };
            var first = pool.submit(request);
            var second = pool.submit(request);
            var reverse = pool.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                blocks.block(author.getId(), viewer.getId());
                return null;
            });
            first.get(15, TimeUnit.SECONDS);
            second.get(15, TimeUnit.SECONDS);
            reverse.get(15, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
        assertThat(blocks.getBlocks(viewer.getId(), null, 20).blocks())
                .extracting(block -> block.userId()).containsExactly(author.getId());
        assertThat(blocks.getBlocks(author.getId(), null, 20).blocks())
                .extracting(block -> block.userId()).containsExactly(viewer.getId());
        assertThatThrownBy(() -> queries.getPostDetail(postId, viewer.getId()))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.COMMUNITY_POST_NOT_FOUND));
        assertThat(posts.findById(postId).orElseThrow().getViewCount()).isZero();
        blocks.unblock(viewer.getId(), author.getId());
        queries.getPostDetail(postId, viewer.getId());
        assertThat(posts.findById(postId).orElseThrow().getViewCount()).isOne();
    }

    @Test
    void realApplicationStartsOnFreshMySqlWithMigrationHistory() throws Exception {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT COUNT(*) FROM forbidden_words WHERE replacement = '***'")) {
            result.next();
            assertThat(result.getInt(1)).isPositive();
        }
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT COUNT(*) FROM flyway_schema_history WHERE success = 1 AND type = 'SQL'")) {
            result.next();
            assertThat(result.getInt(1)).isEqualTo(1);
        }
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT COUNT(*) FROM information_schema.tables "
                     + "WHERE table_schema = DATABASE() AND table_name = 'BATCH_JOB_INSTANCE'")) {
            result.next();
            assertThat(result.getInt(1)).isEqualTo(1);
        }
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT COUNT(*) FROM information_schema.columns "
                     + "WHERE table_schema = DATABASE() AND table_name = 'leagues' AND column_name = 'app_match_priority' "
                     + "AND column_type = 'int' AND is_nullable = 'NO' AND column_default = '30'")) {
            result.next();
            assertThat(result.getInt(1)).isEqualTo(1);
        }
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT COUNT(*) FROM flyway_schema_history "
                     + "WHERE version = '20261202.01' AND type = 'JDBC' AND success = 1")) {
            result.next();
            assertThat(result.getInt(1)).isEqualTo(1);
        }
    }
}
