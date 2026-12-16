package com.scorenow.scorenow_api.global.config;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.broker.AbstractBrokerMessageHandler;
import org.springframework.messaging.simp.broker.SimpleBrokerMessageHandler;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

import com.scorenow.scorenow_api.domain.user.repository.UserBlockRepository;
import com.scorenow.scorenow_api.global.websocket.ChatSubscriptionRegistry;
import com.scorenow.scorenow_api.global.websocket.interceptor.StompAuthChannelInterceptor;

@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

	private final StompAuthChannelInterceptor stompAuthChannelInterceptor;

	public WebSocketConfig(StompAuthChannelInterceptor stompAuthChannelInterceptor) {
		this.stompAuthChannelInterceptor = stompAuthChannelInterceptor;
	}

	@Override
	public void registerStompEndpoints(StompEndpointRegistry registry) {
		registry.addEndpoint("/ws")
			.setAllowedOriginPatterns("*");
	}

	@Override
	public void configureMessageBroker(MessageBrokerRegistry registry) {
		registry.enableSimpleBroker("/sub", "/queue");
		registry.setApplicationDestinationPrefixes("/pub");
		registry.setUserDestinationPrefix("/user");
	}

	@Override
	public void configureClientInboundChannel(ChannelRegistration registration) {
		registration.interceptors(stompAuthChannelInterceptor);
	}

	@Bean
	ChatSubscriptionRegistry chatSubscriptionRegistry(
		@Qualifier("simpleBrokerMessageHandler") AbstractBrokerMessageHandler broker, UserBlockRepository blocks) {
		ChatSubscriptionRegistry subscriptions = new ChatSubscriptionRegistry(blocks);
		((SimpleBrokerMessageHandler) broker).setSubscriptionRegistry(subscriptions);
		return subscriptions;
	}
}
