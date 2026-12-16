package com.scorenow.scorenow_api.domain.push.service;

import java.util.ArrayList;
import java.util.List;

import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.util.StringUtils;

import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.MulticastMessage;
import com.google.firebase.messaging.Notification;
import com.scorenow.scorenow_api.domain.match.dto.sse.FootballShootOutScoreChangePayload;
import com.scorenow.scorenow_api.domain.match.dto.sse.MatchCommentaryChangedPayload;
import com.scorenow.scorenow_api.domain.match.dto.sse.MatchRealtimeEvent;
import com.scorenow.scorenow_api.domain.match.dto.sse.MatchScoreChangedPayload;
import com.scorenow.scorenow_api.domain.match.dto.sse.MatchStatusChangedPayload;
import com.scorenow.scorenow_api.domain.match.model.MatchAppStatusGroup;
import com.scorenow.scorenow_api.domain.push.enums.PushLandingType;
import com.scorenow.scorenow_api.domain.user.enums.UserStatus;
import com.scorenow.scorenow_api.domain.user.repository.FavoriteMatchRepository;
import com.scorenow.scorenow_api.domain.user.repository.UserFcmTokenRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@RequiredArgsConstructor
public class FavoriteMatchPushListener {
	private static final int BATCH_SIZE = 500;
	private final TaskExecutor executor;
	private final FavoriteMatchRepository favorites;
	private final UserFcmTokenRepository tokens;
	private final FirebaseMessaging messaging;

	// 점수와 상태는 DB 반영 후, 트랜잭션 없이 저장되는 MongoDB 중계 멘트는 발행 직후 처리한다.
	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
	public void onMatchEvent(MatchRealtimeEvent<?> event) {
		String body = notificationBody(event.getData());
		if (!StringUtils.hasText(body)) return;
		try {
			executor.execute(() -> {
				try {
					dispatch(event, body);
				} catch (RuntimeException ex) {
					log.error("관심경기 알림 처리 실패 matchId={} type={} error={}",
						event.getMatchId(), event.getType(), ex.getClass().getSimpleName());
				}
			});
		} catch (TaskRejectedException ex) {
			log.error("관심경기 알림 대기열 초과 matchId={} type={}", event.getMatchId(), event.getType());
		}
	}

	private void dispatch(MatchRealtimeEvent<?> event, String body) {
		Long matchId = event.getMatchId();
		var page = PageRequest.of(0, BATCH_SIZE);
		List<String> batch = favorites.findRecipientTokens(matchId, UserStatus.ACTIVE, null, page);
		if (batch.isEmpty()) return;

		var match = favorites.findVisibleMatch(matchId, MatchAppStatusGroup.allStatuses()).orElse(null);
		if (match == null) return;
		String title = match.getHomeTeam().resolveTeamName() + " vs " + match.getAwayTeam().resolveTeamName();
		Notification notification = Notification.builder().setTitle(truncate(title, 100))
			.setBody(truncate(body, 240)).build();

		while (!batch.isEmpty()) {
			send(event, notification, batch);
			if (batch.size() < BATCH_SIZE) break;
			batch = favorites.findRecipientTokens(matchId, UserStatus.ACTIVE, batch.get(batch.size() - 1), page);
		}
	}

	private void send(MatchRealtimeEvent<?> event, Notification notification, List<String> batch) {
		MulticastMessage message = MulticastMessage.builder()
			.addAllTokens(batch)
			.setNotification(notification)
			.putData("landingType", PushLandingType.MATCH.name())
			.putData("matchId", event.getMatchId().toString())
			.putData("eventType", event.getType())
			.putData("source", "FAVORITE_MATCH")
			.build();
		try {
			var result = messaging.sendEachForMulticast(message);
			if (result.getFailureCount() == 0) return;
			List<String> invalid = new ArrayList<>();
			var responses = result.getResponses();
			for (int i = 0; i < responses.size(); i++) {
				var error = responses.get(i).getException();
				if (error != null && error.getMessagingErrorCode() == MessagingErrorCode.UNREGISTERED) {
					invalid.add(batch.get(i));
				}
			}
			log.warn("관심경기 알림 일부 실패 matchId={} failed={} expired={}",
				event.getMatchId(), result.getFailureCount(), invalid.size());
			if (!invalid.isEmpty()) tokens.deleteAllByIdInBatch(invalid);
		} catch (FirebaseMessagingException ex) {
			log.error("관심경기 알림 발송 실패 matchId={} type={} code={}",
				event.getMatchId(), event.getType(), ex.getMessagingErrorCode());
		}
	}

	private String notificationBody(Object data) {
		if (data instanceof MatchScoreChangedPayload score) {
			return scoreLine("스코어", score.getHomeScore(), score.getAwayScore());
		}
		if (data instanceof FootballShootOutScoreChangePayload score) {
			return scoreLine("승부차기", score.getHomeShootOutScore(), score.getAwayShootOutScore());
		}
		if (data instanceof MatchStatusChangedPayload status) {
			return StringUtils.hasText(status.getDisplayText()) ? status.getDisplayText() : status.getStatusName();
		}
		if (data instanceof MatchCommentaryChangedPayload commentary) {
			if (StringUtils.hasText(commentary.getContent())) return commentary.getContent().strip();
			if (StringUtils.hasText(commentary.getImageUrl())) return "새 중계 이미지가 등록되었습니다.";
		}
		return null;
	}

	private String scoreLine(String label, Integer home, Integer away) {
		return home == null || away == null ? null : label + " " + home + " : " + away;
	}

	private String truncate(String value, int length) {
		if (value.codePointCount(0, value.length()) <= length) return value;
		return value.substring(0, value.offsetByCodePoints(0, length - 1)) + "…";
	}
}
