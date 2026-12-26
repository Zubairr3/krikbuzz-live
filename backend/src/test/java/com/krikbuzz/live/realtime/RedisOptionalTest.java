package com.krikbuzz.live.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = "app.redis.enabled=false")
class RedisOptionalTest {

    @Autowired
    ApplicationContext context;

    @Test
    void disabledRedisDoesNotCreateRelayAndApplicationStillStarts() {
        assertThat(context.getBeansOfType(RedisBallRelay.class)).isEmpty();
        assertThat(context.containsBean("ballHub")).isTrue();
    }
}
