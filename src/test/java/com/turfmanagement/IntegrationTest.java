package com.turfmanagement;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;

/** One Spring context + one Postgres + one Redis container, shared by every integration test. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfig.class)
public abstract class IntegrationTest {

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected StringRedisTemplate redis;

    @BeforeEach
    void cleanState() {
        jdbc.update("delete from booking");
        jdbc.update("delete from order_item");
        jdbc.update("delete from customer_order");
        jdbc.update("update equipment set stock = 10");
        redis.getRequiredConnectionFactory().getConnection().serverCommands().flushDb();
    }
}
