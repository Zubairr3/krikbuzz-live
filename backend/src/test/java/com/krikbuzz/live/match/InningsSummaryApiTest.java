package com.krikbuzz.live.match;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.live.match.dto.BallInput;
import com.krikbuzz.live.match.entity.ExtraType;
import com.krikbuzz.live.match.entity.Match;
import com.krikbuzz.live.match.entity.MatchStatus;
import com.krikbuzz.live.match.repository.MatchRepository;
import com.krikbuzz.live.match.service.BallService;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class InningsSummaryApiTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired MatchRepository matches;
    @Autowired BallService balls;

    @Test
    void fallbackSummaryContainsThreeStoredDataHighlights() throws Exception {
        String id = "summary-" + UUID.randomUUID();
        matches.save(new Match(id, "Summary test", "A", "B", MatchStatus.LIVE, 5));
        balls.append(id, new BallInput(1, "Aarav Nair", "Zain Qureshi", 4, 0, ExtraType.NONE, false, null));
        balls.append(id, new BallInput(1, "Aarav Nair", "Zain Qureshi", 6, 0, ExtraType.NONE, false, null));
        balls.append(id, new BallInput(1, "Rohan Mehta", "Zain Qureshi", 0, 0, ExtraType.NONE, true, "bowled"));

        String body = mvc.perform(get("/api/matches/" + id + "/innings/1/1/summary"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode summary = json.readTree(body);

        assertThat(summary.path("highlights").size()).isEqualTo(3);
        assertThat(summary.path("highlights").get(0).asText()).contains("10/1");
        assertThat(summary.path("highlights").get(1).asText()).contains("Aarav Nair");
        assertThat(summary.path("highlights").get(2).asText()).contains("four").contains("six");
    }
}
