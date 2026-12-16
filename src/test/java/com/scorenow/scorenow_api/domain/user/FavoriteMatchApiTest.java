package com.scorenow.scorenow_api.domain.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.firebase.FirebaseApp;
import com.google.firebase.messaging.BatchResponse;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.MulticastMessage;
import com.scorenow.scorenow_api.domain.common.enums.DataOrigin;
import com.scorenow.scorenow_api.domain.league.entity.League;
import com.scorenow.scorenow_api.domain.league.service.standings.TeamStandingLookupService;
import com.scorenow.scorenow_api.domain.match.document.MatchDetailDocument;
import com.scorenow.scorenow_api.domain.match.entity.Match;
import com.scorenow.scorenow_api.domain.match.entity.MatchStatus;
import com.scorenow.scorenow_api.domain.match.realtime.MatchRealtimeEventPublisher;
import com.scorenow.scorenow_api.domain.match.repository.MatchDetailRepository;
import com.scorenow.scorenow_api.domain.odds.service.MatchOddsAppQueryService;
import com.scorenow.scorenow_api.domain.push.enums.PushPlatform;
import com.scorenow.scorenow_api.domain.push.service.FavoriteMatchPushExecutor;
import com.scorenow.scorenow_api.domain.sport.entity.Sport;
import com.scorenow.scorenow_api.domain.sport.model.SportCode;
import com.scorenow.scorenow_api.domain.team.entity.Team;
import com.scorenow.scorenow_api.domain.user.entity.User;
import com.scorenow.scorenow_api.domain.user.entity.UserFcmToken;
import com.scorenow.scorenow_api.domain.user.enums.UserStatus;
import com.scorenow.scorenow_api.domain.user.jwt.JwtProvider;
import com.scorenow.scorenow_api.domain.user.service.FavoriteMatchService;

import jakarta.persistence.EntityManager;

@SpringBootTest(properties = {"firebase.enabled=true", "firebase.project-id=test-only"})
@AutoConfigureMockMvc
@Transactional
class FavoriteMatchApiTest {
	private static final String PATH = "/api/v1/users/me/favorite-matches";

	@Autowired MockMvc mvc;
	@Autowired ObjectMapper mapper;
	@Autowired EntityManager em;
	@Autowired JwtProvider jwt;
	@Autowired FavoriteMatchService favorites;
	@Autowired MatchRealtimeEventPublisher events;
	@Autowired TransactionTemplate tx;
	@Autowired FavoriteMatchPushExecutor executor;
	@MockBean FirebaseApp firebaseApp;
	@MockBean FirebaseMessaging messaging;
	@MockBean MatchDetailRepository details;
	@MockBean MatchOddsAppQueryService odds;
	@MockBean TeamStandingLookupService standings;

	private User viewer;
	private User other;
	private Sport sport;
	private League league;
	private Team home;
	private Team away;
	private Match first;
	private Match second;

	@BeforeEach
	void setup() {
		viewer = user("viewer");
		other = user("other");
		sport = Sport.builder().sportCode(SportCode.FOOTBALL).build();
		em.persist(sport);
		league = League.builder().sportId(sport.getId()).kName("테스트 리그").build();
		em.persist(league);
		home = team("홈팀");
		away = team("원정팀");
		first = match(16);
		second = match(17);
		em.flush();
	}

	@Test
	void loginRequiredAndHiddenMatchesCannotBeAdded() throws Exception {
		mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
		mvc.perform(get(PATH + "/ids?matchIds=1")).andExpect(status().isUnauthorized());
		mvc.perform(put(PATH + "/1")).andExpect(status().isUnauthorized());
		mvc.perform(delete(PATH + "/1")).andExpect(status().isUnauthorized());
		mvc.perform(get(PATH + "?size=101").header("Authorization", auth(viewer))).andExpect(status().isBadRequest());
		mvc.perform(get(PATH + "?cursor=0").header("Authorization", auth(viewer))).andExpect(status().isBadRequest());
		first.updateIsActive(false);
		second.updateStatus(MatchStatus.REMOVED);
		for (Long id : List.of(first.getId(), second.getId(), Long.MAX_VALUE)) {
			mvc.perform(put(PATH + "/{id}", id).header("Authorization", auth(viewer)))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("M001"));
		}
	}

	@Test
	void favoritesArePrivateIdempotentAndReuseAppMatchData() throws Exception {
		add(viewer, first);
		add(viewer, second);
		add(viewer, first);
		add(other, first);
		em.flush();
		em.clear();
		when(details.findAllById(any())).thenReturn(List.of(MatchDetailDocument.builder()
			.id(second.getId()).currentCommentary("골입니다").build()));
		String json = mvc.perform(get(PATH + "?size=1").header("Authorization", auth(viewer)))
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.hasNext").value(true))
			.andExpect(jsonPath("$.data.matches[0].leagueName").value("테스트 리그"))
			.andExpect(jsonPath("$.data.matches[0].match.id").value(second.getId()))
			.andExpect(jsonPath("$.data.matches[0].match.homeTeam.name").value("홈팀"))
			.andExpect(jsonPath("$.data.matches[0].match.homeScore").value(1))
			.andExpect(jsonPath("$.data.matches[0].match.currentCommentary").value("골입니다"))
			.andReturn().getResponse().getContentAsString();
		long cursor = mapper.readTree(json).at("/data/nextCursor").longValue();
		mvc.perform(get(PATH + "?size=1&cursor={cursor}", cursor).header("Authorization", auth(viewer)))
			.andExpect(jsonPath("$.data.matches[0].match.id").value(first.getId()))
			.andExpect(jsonPath("$.data.hasNext").value(false));
		mvc.perform(get(PATH + "?date=20261216&sportCode=FOOTBALL").header("Authorization", auth(viewer)))
			.andExpect(jsonPath("$.data.matches.length()").value(1))
			.andExpect(jsonPath("$.data.matches[0].match.id").value(first.getId()));
		mvc.perform(get(PATH + "?sportCode=BASEBALL").header("Authorization", auth(viewer)))
			.andExpect(jsonPath("$.data.matches").isEmpty());
		mvc.perform(get(PATH + "/ids?matchIds={a},{b}", first.getId(), second.getId()).header("Authorization", auth(other)))
			.andExpect(jsonPath("$.data.length()").value(1)).andExpect(jsonPath("$.data[0]").value(first.getId()));
		em.find(Match.class, second.getId()).updateIsActive(false);
		mvc.perform(get(PATH + "?size=1").header("Authorization", auth(viewer)))
			.andExpect(jsonPath("$.data.matches[0].match.id").value(first.getId()))
			.andExpect(jsonPath("$.data.hasNext").value(false));
		for (Match match : List.of(first, first, second)) {
			mvc.perform(delete(PATH + "/{id}", match.getId()).header("Authorization", auth(viewer)))
				.andExpect(status().isOk());
		}
		mvc.perform(get(PATH).header("Authorization", auth(viewer))).andExpect(jsonPath("$.data.matches").isEmpty());
		mvc.perform(get(PATH).header("Authorization", auth(other))).andExpect(jsonPath("$.data.matches.length()").value(1));
	}

	@Test
	void sendsToActiveSubscribersAfterCommitOnlyAndStopsOnRemoval() throws Exception {
		em.persist(new UserFcmToken("phone", viewer, PushPlatform.IOS));
		em.persist(new UserFcmToken("tablet", viewer, PushPlatform.AOS));
		em.persist(new UserFcmToken("other", other, PushPlatform.IOS));
		favorites.add(viewer.getId(), first.getId());
		favorites.add(other.getId(), second.getId());
		when(messaging.sendEachForMulticast(any())).thenReturn(mock(BatchResponse.class));
		Long id = first.getId();
		events.publishScoreChanged(id, 1, 0);
		awaitDispatch();
		verifyNoInteractions(messaging);
		TestTransaction.flagForCommit();
		TestTransaction.end();
		try {
			awaitDispatch();
			tx.executeWithoutResult(status -> {
				events.publishScoreChanged(id, 2, 0);
				status.setRollbackOnly();
			});
			events.publishMatchStatusChanged(id, MatchStatus.IN_PLAY, "후반 시작");
			events.publishCommentaryChanged(id, "c1", "득점!", true, null);
			awaitDispatch();
			var sent = ArgumentCaptor.forClass(MulticastMessage.class);
			verify(messaging, times(3)).sendEachForMulticast(sent.capture());
			var types = List.of("SCORE_CHANGED", "MATCH_STATUS_CHANGED", "COMMENTARY_CHANGED");
			for (int i = 0; i < types.size(); i++) {
				var message = sent.getAllValues().get(i);
				assertThat(ReflectionTestUtils.getField(message, "tokens")).isEqualTo(List.of("phone", "tablet"));
				assertThat(ReflectionTestUtils.getField(message, "data")).isEqualTo(Map.of(
					"landingType", "MATCH", "matchId", id.toString(), "eventType", types.get(i), "source", "FAVORITE_MATCH"));
			}
			favorites.remove(viewer.getId(), id);
			events.publishScoreChanged(id, 2, 1);
			tx.executeWithoutResult(status -> em.find(User.class, other.getId()).updateStatus(UserStatus.BANNED));
			events.publishScoreChanged(second.getId(), 1, 0);
			awaitDispatch();
			verifyNoMoreInteractions(messaging);
		} finally {
			tx.executeWithoutResult(status -> {
				for (Object entity : List.of(first, second, viewer, other, league, home, away, sport)) {
					em.remove(em.getReference(entity.getClass(), em.getEntityManagerFactory()
						.getPersistenceUnitUtil().getIdentifier(entity)));
				}
			});
		}
	}

	private void awaitDispatch() throws Exception {
		for (Match match : List.of(first, second)) {
			CompletableFuture.runAsync(() -> {}, executor.forMatch(match.getId())).get(10, TimeUnit.SECONDS);
		}
	}

	private void add(User user, Match match) throws Exception {
		mvc.perform(put(PATH + "/{id}", match.getId()).header("Authorization", auth(user)))
			.andExpect(status().isOk());
	}

	private String auth(User user) {
		return "Bearer " + jwt.createAccessToken(user.getId(), user.currentTokenVersion());
	}

	private User user(String name) {
		User user = User.builder().provider("test").socialId(name).nickname(name).status(UserStatus.ACTIVE).build();
		em.persist(user);
		return user;
	}

	private Team team(String name) {
		Team team = Team.builder().sport(sport).kName(name).dataOrigin(DataOrigin.MANUAL).build();
		em.persist(team);
		return team;
	}

	private Match match(int day) {
		Match match = Match.builder().sportId(sport.getId()).leagueId(league.getId())
			.homeId(home.getId()).awayId(away.getId()).startAt(LocalDateTime.of(2026, 12, day, 19, 0))
			.homeScore(1).awayScore(0).statusCode(MatchStatus.IN_PLAY).build();
		em.persist(match);
		return match;
	}
}
