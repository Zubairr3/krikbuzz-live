package com.krikbuzz.live.match;

import static org.assertj.core.api.Assertions.assertThat;

import com.krikbuzz.live.match.repository.MatchRepository;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class FixtureSeederTest {

    @Autowired MatchRepository matches;
    @Autowired DemoMatchSeeder seeder;

    @Test
    void demoAndEveryFixtureRemainAvailable() {
        for (String id : List.of("demo", "india-pakistan", "india-australia", "india-england", "csk-mi", "rcb-kkr")) {
            assertThat(matches.findById(id)).as(id).isPresent();
        }
    }
}
