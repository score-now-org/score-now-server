package com.scorenow.scorenow_api.global.config;

import java.io.IOException;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;
import com.scorenow.scorenow_api.domain.push.service.FavoriteMatchPushExecutor;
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
	FavoriteMatchPushExecutor favoriteMatchPushExecutor() {
		return new FavoriteMatchPushExecutor();
	}

	@Bean
	FavoriteMatchPushListener favoriteMatchPushListener(
		FavoriteMatchPushExecutor executor,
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
