package com.scorenow.scorenow_api.global.websocket;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import org.springframework.messaging.Message;
import org.springframework.messaging.MessageHeaders;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.broker.DefaultSubscriptionRegistry;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import com.scorenow.scorenow_api.domain.user.repository.UserBlockRepository;
import com.scorenow.scorenow_api.global.websocket.principal.StompPrincipal;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class ChatSubscriptionRegistry extends DefaultSubscriptionRegistry {

	private static final String SENDER_ID = "chatSenderId";
	private final UserBlockRepository blocks;
	private final Map<String, Long> sessionUsers = new ConcurrentHashMap<>();

	public static MessageHeaders senderHeaders(Long senderId) {
		// 클라이언트가 지정하는 STOMP native 헤더와 분리한다.
		SimpMessageHeaderAccessor headers = SimpMessageHeaderAccessor.create();
		headers.setHeader(SENDER_ID, senderId);
		headers.setLeaveMutable(true);
		return headers.getMessageHeaders();
	}

	@Override
	protected void addSubscriptionInternal(String sessionId, String subscriptionId, String destination, Message<?> message) {
		if (SimpMessageHeaderAccessor.getUser(message.getHeaders()) instanceof StompPrincipal user) {
			sessionUsers.put(sessionId, user.getUserId());
		}
		super.addSubscriptionInternal(sessionId, subscriptionId, destination, message);
	}

	@Override
	public void unregisterAllSubscriptions(String sessionId) {
		super.unregisterAllSubscriptions(sessionId);
		sessionUsers.remove(sessionId);
	}

	@Override
	protected MultiValueMap<String, String> findSubscriptionsInternal(String destination, Message<?> message) {
		MultiValueMap<String, String> subscribers = super.findSubscriptionsInternal(destination, message);
		if (subscribers.isEmpty() || !(message.getHeaders().get(SENDER_ID) instanceof Long senderId)) {
			return subscribers;
		}
		// 브로커가 캐시한 해당 경기의 구독자만 조회한다. 여러 기기를 쓰는 회원도 한 번만 조회한다.
		Set<Long> viewers = subscribers.keySet().stream().map(sessionUsers::get)
			.filter(Objects::nonNull).filter(id -> !id.equals(senderId)).collect(Collectors.toSet());
		if (viewers.isEmpty()) return subscribers;

		Set<Long> excluded = blocks.findBlockerIds(senderId, viewers);
		if (excluded.isEmpty()) return subscribers;

		// 원본을 바꾸면 차단 해제 후에도 캐시에서 구독이 사라진다.
		MultiValueMap<String, String> recipients = new LinkedMultiValueMap<>(subscribers);
		recipients.keySet().removeIf(session -> {
			Long userId = sessionUsers.get(session);
			return userId != null && excluded.contains(userId);
		});
		return recipients;
	}
}
