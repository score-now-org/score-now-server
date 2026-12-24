package com.scorenow.scorenow_api.global.config;

import java.sql.Connection;
import java.sql.SQLException;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import db.migration.SchemaMigration;

@Configuration(proxyBeanMethods = false)
public class UserContentMigrations {

	@Bean
	V20261216_01__UserContent userContentMigration() {
		return new V20261216_01__UserContent();
	}

	public static class V20261216_01__UserContent extends BaseJavaMigration {
		@Override
		public void migrate(Context context) throws SQLException {
			Connection c = context.getConnection();
			widenProfileImage(c);
			SchemaMigration.addColumn(c, "users", "banner_image_url", "VARCHAR(2048) NULL");
			SchemaMigration.execute(c, """
				CREATE TABLE IF NOT EXISTS user_blocks (
					id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
					blocker_id BIGINT NOT NULL, blocked_id BIGINT NOT NULL,
					created_at DATETIME(6), updated_at DATETIME(6))
				""");
			SchemaMigration.requireColumns(c, "user_blocks", "id", "blocker_id", "blocked_id", "created_at", "updated_at");
			SchemaMigration.addIndex(c, "user_blocks", "uk_user_blocks_pair", "blocker_id, blocked_id", true);
			SchemaMigration.addIndex(c, "user_blocks", "idx_user_blocks_page", "blocker_id, id", false);
			SchemaMigration.addIndex(c, "user_blocks", "idx_user_blocks_sender", "blocked_id, blocker_id", false);
			SchemaMigration.ensureForeignKey(c, "user_blocks", "blocker_id", "fk_user_blocks_blocker", "users", "CASCADE");
			SchemaMigration.ensureForeignKey(c, "user_blocks", "blocked_id", "fk_user_blocks_blocked", "users", "CASCADE");

			SchemaMigration.execute(c, """
				CREATE TABLE IF NOT EXISTS user_fcm_tokens (
					token VARCHAR(512) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
					user_id BIGINT NOT NULL, platform VARCHAR(10) NOT NULL,
					created_at DATETIME(6), updated_at DATETIME(6))
				""");
			SchemaMigration.requireColumns(c, "user_fcm_tokens", "token", "user_id", "platform", "created_at", "updated_at");
			// 빈 DB에서는 Hibernate가 먼저 만든 토큰 키에도 대소문자 구분을 적용한다.
			SchemaMigration.execute(c, "ALTER TABLE user_fcm_tokens MODIFY token VARCHAR(512) CHARACTER SET ascii COLLATE ascii_bin NOT NULL");
			SchemaMigration.addIndex(c, "user_fcm_tokens", "idx_user_fcm_tokens_user", "user_id", false);
			SchemaMigration.ensureForeignKey(c, "user_fcm_tokens", "user_id", "fk_user_fcm_tokens_user", "users", "CASCADE");

			seedEmptyWordList(c);
		}

		private void widenProfileImage(Connection c) throws SQLException {
			boolean widen;
			try (var query = c.prepareStatement("""
				SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
				AND table_name = 'users' AND column_name = 'profile_image_url' AND data_type = 'varchar'
				AND character_maximum_length < 2048 AND is_nullable = 'YES'
				"""); var rows = query.executeQuery()) {
				widen = rows.next();
			}
			if (widen) {
				SchemaMigration.execute(c, "ALTER TABLE users MODIFY profile_image_url VARCHAR(2048) NULL");
			}
			SchemaMigration.addColumn(c, "users", "profile_image_url", "VARCHAR(2048) NULL");
		}

		private void seedEmptyWordList(Connection c) throws SQLException {
			try (var query = c.prepareStatement("SELECT 1 FROM forbidden_words LIMIT 1"); var rows = query.executeQuery()) {
				if (rows.next()) return;
			}
			SchemaMigration.execute(c, """
				INSERT INTO forbidden_words (word, replacement, created_at, updated_at) VALUES
				('씨발','***',NOW(),NOW()), ('시발','***',NOW(),NOW()), ('개새끼','***',NOW(),NOW()),
				('병신','***',NOW(),NOW()), ('좆','***',NOW(),NOW()), ('지랄','***',NOW(),NOW()),
				('뒤져라','***',NOW(),NOW()), ('fuck','***',NOW(),NOW()), ('bitch','***',NOW(),NOW())
				""");
		}
	}
}
