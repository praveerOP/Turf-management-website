package com.turfmanagement.config;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DatabaseUrlEnvironmentPostProcessorTest {

    @Test
    void convertsHostedPostgresUrlToJdbc() {
        Map<String, Object> props = DatabaseUrlEnvironmentPostProcessor.toSpringProperties(
                "postgresql://app_user:p%40ss@ep-cool-name.us-east-2.aws.neon.tech/turf?sslmode=require&channel_binding=require");

        assertThat(props)
                .containsEntry("spring.datasource.url", "jdbc:postgresql://ep-cool-name.us-east-2.aws.neon.tech/turf?sslmode=require")
                .containsEntry("spring.datasource.username", "app_user")
                .containsEntry("spring.datasource.password", "p@ss");
    }

    @Test
    void keepsExplicitPort() {
        assertThat(DatabaseUrlEnvironmentPostProcessor.toSpringProperties("postgres://u:p@localhost:5433/db"))
                .containsEntry("spring.datasource.url", "jdbc:postgresql://localhost:5433/db");
    }

    @Test
    void rejectsOtherSchemes() {
        assertThatThrownBy(() -> DatabaseUrlEnvironmentPostProcessor.toSpringProperties("mysql://u:p@h/db"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
