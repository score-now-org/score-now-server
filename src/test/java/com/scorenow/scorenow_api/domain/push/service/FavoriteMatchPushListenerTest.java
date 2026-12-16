package com.scorenow.scorenow_api.domain.push.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

import com.google.firebase.messaging.*;
import com.scorenow.scorenow_api.domain.match.dto.sse.FootballShootOutScoreChangePayload;
import com.scorenow.scorenow_api.domain.match.dto.sse.MatchRealtimeEvent;
import com.scorenow.scorenow_api.domain.match.dto.sse.MatchScoreChangedPayload;
import com.scorenow.scorenow_api.domain.match.entity.Match;
import com.scorenow.scorenow_api.domain.match.model.MatchAppStatusGroup;
import com.scorenow.scorenow_api.domain.match.realtime.MatchRealtimeEventType;
import com.scorenow.scorenow_api.domain.team.entity.Team;
import com.scorenow.scorenow_api.domain.user.enums.UserStatus;
import com.scorenow.scorenow_api.domain.user.repository.FavoriteMatchRepository;
import com.scorenow.scorenow_api.domain.user.repository.UserFcmTokenRepository;

class FavoriteMatchPushListenerTest {
	private final FavoriteMatchRepository favorites = mock(FavoriteMatchRepository.class);
	private final UserFcmTokenRepository tokens = mock(UserFcmTokenRepository.class);
	private final FirebaseMessaging messaging = mock(FirebaseMessaging.class);
	private final FavoriteMatchPushExecutor executor = mock(FavoriteMatchPushExecutor.class);
	private final FavoriteMatchPushListener listener = new FavoriteMatchPushListener(executor, favorites, tokens, messaging);
	private final MatchRealtimeEvent<?> score = MatchRealtimeEvent.of(MatchRealtimeEventType.SCORE_CHANGED, 42L,
		MatchScoreChangedPayload.builder().homeScore(2).awayScore(1).build());

	@Test
	void slowDeliveryDoesNotBlockOtherWorkersOrReorderTheSameMatch() throws Exception {
		try (var workers = new FavoriteMatchPushExecutor()) {
			var unblock = new CompletableFuture<Void>();
			try {
				workers.forMatch(42L).execute(unblock::join);
				var next = CompletableFuture.runAsync(() -> {}, workers.forMatch(42L));
				CompletableFuture.runAsync(() -> {}, workers.forMatch(43L)).get(5, TimeUnit.SECONDS);
				assertThat(next).isNotDone();
				unblock.complete(null);
				next.get(5, TimeUnit.SECONDS);
			} finally {
				unblock.complete(null);
			}
		}
	}

	@Test
	void sendsBatchesOfAtMost500AndOnlyDropsPermanentlyInvalidTokens() throws Exception {
		when(executor.forMatch(42L)).thenReturn(Runnable::run);
		List<String> first = IntStream.rangeClosed(1, 500).mapToObj(i -> "t%03d".formatted(i)).toList();
		var page = PageRequest.of(0, 500);
		when(favorites.findRecipientTokens(42L, UserStatus.ACTIVE, null, page)).thenReturn(first);
		when(favorites.findRecipientTokens(42L, UserStatus.ACTIVE, "t500", page)).thenReturn(List.of("t501"));
		when(favorites.findVisibleMatch(42L, MatchAppStatusGroup.allStatuses())).thenReturn(Optional.of(
			Match.builder().homeTeam(Team.builder().kName("A").build()).awayTeam(Team.builder().kName("B").build()).build()));
		BatchResponse partial = mock(BatchResponse.class);
		when(partial.getFailureCount()).thenReturn(2);
		var failures = List.of(failed(MessagingErrorCode.UNREGISTERED), failed(MessagingErrorCode.UNAVAILABLE));
		when(partial.getResponses()).thenReturn(failures);
		when(messaging.sendEachForMulticast(any())).thenReturn(partial).thenReturn(mock(BatchResponse.class));

		listener.onMatchEvent(MatchRealtimeEvent.of(MatchRealtimeEventType.FOOTBALL_SHOOT_OUT_SCORE_CHANGED, 42L,
			FootballShootOutScoreChangePayload.builder().homeShootOutScore(3).awayShootOutScore(4).build()));

		var sent = ArgumentCaptor.forClass(MulticastMessage.class);
		verify(messaging, times(2)).sendEachForMulticast(sent.capture());
		assertThat(ReflectionTestUtils.getField(sent.getAllValues().get(0), "tokens")).isEqualTo(first);
		assertThat(ReflectionTestUtils.getField(sent.getValue(), "tokens")).isEqualTo(List.of("t501"));
		var notification = ReflectionTestUtils.getField(sent.getValue(), "notification");
		assertThat(ReflectionTestUtils.getField(notification, "body")).isEqualTo("승부차기 3 : 4");
		verify(tokens).deleteAllByIdInBatch(List.of("t001"));
		verifyNoMoreInteractions(tokens);
	}

	@Test
	void ignoresUnpublishedMatchesAndKeepsQueueFailuresOutOfMatchUpdates() {
		when(executor.forMatch(42L)).thenReturn(Runnable::run);
		listener.onMatchEvent(score);
		verify(favorites).findVisibleMatch(42L, MatchAppStatusGroup.allStatuses());
		verifyNoMoreInteractions(favorites);
		verifyNoInteractions(messaging);
		when(executor.forMatch(42L)).thenReturn(task -> { throw new TaskRejectedException("busy"); });
		assertThatCode(() -> listener.onMatchEvent(score)).doesNotThrowAnyException();
	}

	private SendResponse failed(MessagingErrorCode code) {
		var error = mock(FirebaseMessagingException.class);
		when(error.getMessagingErrorCode()).thenReturn(code);
		var response = mock(SendResponse.class);
		when(response.getException()).thenReturn(error);
		return response;
	}
}
