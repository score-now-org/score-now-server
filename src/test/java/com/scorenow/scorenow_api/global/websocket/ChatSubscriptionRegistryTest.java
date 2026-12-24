package com.scorenow.scorenow_api.global.websocket;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.support.MessageBuilder;

import com.scorenow.scorenow_api.domain.user.repository.UserBlockRepository;
import com.scorenow.scorenow_api.global.websocket.principal.StompPrincipal;

class ChatSubscriptionRegistryTest {
	private static final String ROOM = "/sub/matches/1/chat/messages";
	private final UserBlockRepository blocks = mock(UserBlockRepository.class);
	private final ChatSubscriptionRegistry registry = new ChatSubscriptionRegistry(blocks);

	@Test
	void checksOnlyCurrentRoomOnceAndPreservesSubscriptionsAcrossChanges() {
		subscribe("sender", 1L, ROOM);
		subscribe("phone", 2L, ROOM);
		subscribe("tablet", 2L, ROOM);
		subscribe("guest", null, ROOM);
		subscribe("otherRoom", 3L, "/sub/matches/2/chat/messages");
		subscribe("offline", 4L, ROOM);
		registry.unregisterAllSubscriptions("offline");
		when(blocks.findBlockerIds(1L, Set.of(2L))).thenReturn(Set.of(2L)).thenReturn(Set.of());

		assertThat(registry.findSubscriptions(message())).containsOnlyKeys("sender", "guest");
		verify(blocks).findBlockerIds(1L, Set.of(2L));
		assertThat(registry.findSubscriptions(message())).containsOnlyKeys("sender", "phone", "tablet", "guest");
		verify(blocks, times(2)).findBlockerIds(1L, Set.of(2L));

		registry.unregisterAllSubscriptions("phone");
		registry.unregisterAllSubscriptions("tablet");
		assertThat(registry.findSubscriptions(message())).containsOnlyKeys("sender", "guest");
		verifyNoMoreInteractions(blocks);
	}

	private void subscribe(String session, Long userId, String destination) {
		var headers = SimpMessageHeaderAccessor.create(SimpMessageType.SUBSCRIBE);
		headers.setDestination(destination);
		headers.setSessionId(session);
		headers.setSubscriptionId("sub");
		if (userId != null) headers.setUser(new StompPrincipal(userId));
		registry.registerSubscription(MessageBuilder.createMessage("", headers.getMessageHeaders()));
	}

	private Message<String> message() {
		var headers = SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE);
		headers.setDestination(ROOM);
		headers.copyHeaders(ChatSubscriptionRegistry.senderHeaders(1L));
		return MessageBuilder.createMessage("hello", headers.getMessageHeaders());
	}
}
