package com.scorenow.scorenow_api.global.websocket.interceptor;

import java.util.Set;

import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageHeaders;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;

public class ChatBlockInterceptor implements ChannelInterceptor {

	private static final String EXCLUDED_SESSIONS = "chatExcludedSessions";

	// STOMP native 헤더에 넣으면 다른 구독자에게 노출되므로 서버 내부 헤더만 사용한다.
	public static MessageHeaders excludeSessions(Set<String> sessionIds) {
		SimpMessageHeaderAccessor headers = SimpMessageHeaderAccessor.create();
		headers.setHeader(EXCLUDED_SESSIONS, sessionIds);
		headers.setLeaveMutable(true);
		return headers.getMessageHeaders();
	}

	@Override
	public Message<?> preSend(Message<?> message, MessageChannel channel) {
		MessageHeaders headers = message.getHeaders();
		if (headers.get(EXCLUDED_SESSIONS) instanceof Set<?> excluded
			&& excluded.contains(SimpMessageHeaderAccessor.getSessionId(headers))) {
			return null;
		}
		return message;
	}
}
