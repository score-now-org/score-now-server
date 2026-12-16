package com.scorenow.scorenow_api.global.config;

import java.io.IOException;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;
import com.scorenow.scorenow_api.domain.push.service.FavoriteMatchPushListener;
import com.scorenow.scorenow_api.domain.user.repository.FavoriteMatchRepository;
import com.scorenow.scorenow_api.domain.user.repository.UserFcmTokenRepository;

@Configuration
@ConditionalOnProperty(
	name = "firebase.enabled",
	havingValue = "true"
)
public class FirebaseConfig {

	@Bean
	ThreadPoolTaskExecutor favoriteMatchPushExecutor() {
		// 점수와 종료 이벤트의 순서를 유지하고 경기 처리 스레드에서 FCM 응답을 기다리지 않는다.
		ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
		executor.setCorePoolSize(1);
		executor.setMaxPoolSize(1);
		executor.setQueueCapacity(1000);
		executor.setThreadNamePrefix("favorite-push-");
		executor.setWaitForTasksToCompleteOnShutdown(true);
		executor.setAwaitTerminationSeconds(10);
		return executor;
	}

	@Bean
	FavoriteMatchPushListener favoriteMatchPushListener(
		@Qualifier("favoriteMatchPushExecutor") ThreadPoolTaskExecutor executor,
		FavoriteMatchRepository favorites, UserFcmTokenRepository tokens, FirebaseMessaging messaging) {
		return new FavoriteMatchPushListener(executor, favorites, tokens, messaging);
	}

	@Value("${firebase.project-id}")
	private String firebaseProjectId;

	@Bean
	public FirebaseApp firebaseApp() throws IOException {

		if (!FirebaseApp.getApps().isEmpty()) {
			return FirebaseApp.getInstance();
		}

		FirebaseOptions options = FirebaseOptions.builder()
			.setCredentials(GoogleCredentials.getApplicationDefault())
			.setProjectId(firebaseProjectId)
			.build();

		return FirebaseApp.initializeApp(options);
	}

	@Bean
	public FirebaseMessaging firebaseMessaging(FirebaseApp firebaseApp) {
		return FirebaseMessaging.getInstance(firebaseApp);
	}
}
