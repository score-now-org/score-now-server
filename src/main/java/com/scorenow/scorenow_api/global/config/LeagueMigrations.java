package com.scorenow.scorenow_api.global.config;

import db.migration.SchemaMigration;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.sql.SQLException;

@Configuration(proxyBeanMethods = false)
public class LeagueMigrations {

    @Bean
    V20261202_01__AppMatchPriority appMatchPriorityMigration() {
        return new V20261202_01__AppMatchPriority();
    }

    public static class V20261202_01__AppMatchPriority extends BaseJavaMigration {
        @Override
        public void migrate(Context context) throws SQLException {
            SchemaMigration.addColumn(context.getConnection(), "leagues", "app_match_priority", "INT NOT NULL DEFAULT 30");
        }
    }
}
