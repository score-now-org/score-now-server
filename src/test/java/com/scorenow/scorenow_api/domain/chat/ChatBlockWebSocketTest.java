package com.scorenow.scorenow_api.domain.chat;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.lang.reflect.Type;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.messaging.converter.MappingJackson2MessageConverter;
import org.springframework.messaging.simp.stomp.*;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

import com.fasterxml.jackson.databind.JsonNode;
import com.scorenow.scorenow_api.domain.admin.forbiddenword.ForbiddenWord;
import com.scorenow.scorenow_api.domain.admin.forbiddenword.ForbiddenWordRepository;
import com.scorenow.scorenow_api.domain.match.entity.Match;
import com.scorenow.scorenow_api.domain.match.repository.jpa.MatchRepository;
import com.scorenow.scorenow_api.domain.user.entity.User;
import com.scorenow.scorenow_api.domain.user.enums.UserStatus;
import com.scorenow.scorenow_api.domain.user.jwt.JwtProvider;
import com.scorenow.scorenow_api.domain.user.repository.UserRepository;
import com.scorenow.scorenow_api.domain.user.service.UserBlockService;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "server.address=127.0.0.1")
class ChatBlockWebSocketTest {

	@LocalServerPort int port;
	@Autowired UserRepository users;
	@Autowired MatchRepository matches;
	@Autowired JwtProvider jwt;
	@Autowired SimpUserRegistry registry;
	@Autowired UserBlockService blocks;
	@Autowired ForbiddenWordRepository words;

	@Test
	void block_and_unblock_apply_to_every_connected_device_without_resubscribing() throws Exception {
		ForbiddenWord rule = words.save(new ForbiddenWord("시발", "***"));
		User viewer = user("viewer");
		User sender = user("sender");
		Match match = matches.save(Match.builder().apiMatchId("ws-test").build());
		String path = "/matches/" + match.getId() + "/chat/messages";
		WebSocketStompClient client = new WebSocketStompClient(new StandardWebSocketClient());
		client.setMessageConverter(new MappingJackson2MessageConverter());

		try {
			Inbox phone = connect(client, viewer, path);
			Inbox tablet = connect(client, viewer, path);
			Inbox author = connect(client, sender, path);
			await().atMost(5, SECONDS).until(() ->
				registry.findSubscriptions(s -> ("/sub" + path).equals(s.getDestination())).size() == 3);

			author.session.send("/pub" + path, Map.of("message", "시.발"));
			assertThat(author.next().get("message").asText()).isEqualTo("***");
			assertThat(phone.next().get("message").asText()).isEqualTo("***");
			assertThat(tablet.next().get("message").asText()).isEqualTo("***");

			blocks.block(viewer.getId(), sender.getId());
			author.session.send("/pub" + path, Map.of("message", "hidden"));
			assertThat(author.next().get("senderId").longValue()).isEqualTo(sender.getId());

			phone.session.send("/pub" + path, Map.of("message", "reverse"));
			assertThat(author.next().get("message").asText()).isEqualTo("reverse");
			assertThat(phone.next().get("message").asText()).isEqualTo("reverse");
			assertThat(tablet.next().get("message").asText()).isEqualTo("reverse");

			blocks.unblock(viewer.getId(), sender.getId());
			author.session.send("/pub" + path, Map.of("message", "visible"));
			assertThat(phone.next().get("message").asText()).isEqualTo("visible");
			assertThat(tablet.next().get("message").asText()).isEqualTo("visible");
			phone.session.disconnect();
			tablet.session.disconnect();
			author.session.disconnect();
		} finally {
			client.stop();
			words.delete(rule);
			matches.delete(match);
			users.delete(viewer);
			users.delete(sender);
		}
	}

	private User user(String name) {
		return users.save(User.builder().status(UserStatus.ACTIVE).nickname(name).provider("test").socialId(name).build());
	}

	private Inbox connect(WebSocketStompClient client, User user, String path) throws Exception {
		StompHeaders headers = new StompHeaders();
		headers.add("Authorization", "Bearer " + jwt.createAccessToken(user.getId(), user.currentTokenVersion()));
		Inbox inbox = new Inbox();
		inbox.session = client.connectAsync("ws://127.0.0.1:" + port + "/ws",
			new WebSocketHttpHeaders(), headers, inbox).get(5, SECONDS);
		inbox.session.subscribe("/sub" + path, inbox);
		return inbox;
	}

	private static class Inbox extends StompSessionHandlerAdapter {
		private final BlockingQueue<JsonNode> frames = new LinkedBlockingQueue<>();
		private StompSession session;

		@Override
		public Type getPayloadType(StompHeaders headers) {
			return JsonNode.class;
		}

		@Override
		public void handleFrame(StompHeaders headers, Object payload) {
			frames.add((JsonNode) payload);
		}

		JsonNode next() throws InterruptedException {
			JsonNode frame = frames.poll(5, SECONDS);
			assertThat(frame).as("수신한 STOMP 메시지").isNotNull();
			return frame;
		}
	}
}
