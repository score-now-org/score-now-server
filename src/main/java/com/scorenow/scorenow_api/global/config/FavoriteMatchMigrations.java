package com.scorenow.scorenow_api.global.config;

import java.sql.SQLException;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import db.migration.SchemaMigration;

@Configuration(proxyBeanMethods = false)
public class FavoriteMatchMigrations {
	@Bean
	V20261216_02__FavoriteMatches favoriteMatchMigration() {
		return new V20261216_02__FavoriteMatches();
	}

	public static class V20261216_02__FavoriteMatches extends BaseJavaMigration {
		@Override
		public void migrate(Context context) throws SQLException {
			var c = context.getConnection();
			String table = "user_favorite_matches";
			SchemaMigration.execute(c, """
				CREATE TABLE IF NOT EXISTS user_favorite_matches (
					id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
					user_id BIGINT NOT NULL, match_id BIGINT NOT NULL,
					created_at DATETIME(6), updated_at DATETIME(6))
				""");
			SchemaMigration.requireColumns(c, table, "id", "user_id", "match_id", "created_at", "updated_at");
			SchemaMigration.addIndex(c, table, "uk_favorite_user_match", "user_id, match_id", true);
			SchemaMigration.addIndex(c, table, "idx_favorite_user_page", "user_id, id", false);
			SchemaMigration.addIndex(c, table, "idx_favorite_match_user", "match_id, user_id", false);
			SchemaMigration.ensureForeignKey(c, table, "user_id", "fk_favorite_user", "users", "CASCADE");
			SchemaMigration.ensureForeignKey(c, table, "match_id", "fk_favorite_match", "matches", "CASCADE");
		}
	}
}
