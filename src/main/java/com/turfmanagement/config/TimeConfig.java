package com.turfmanagement.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class TimeConfig {

    /** Injected everywhere "now" matters, so tests can pin time. */
    @Bean
    public Clock clock(AppProperties props) {
        return Clock.system(props.zone());
    }
}
