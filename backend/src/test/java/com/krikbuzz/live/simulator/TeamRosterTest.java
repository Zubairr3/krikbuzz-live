package com.krikbuzz.live.simulator;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;

class TeamRosterTest {

    @Test
    void everyFixtureTeamHasAnXIWithoutDuplicates() {
        List<String> teams = List.of("India", "Pakistan", "Australia", "England",
                "Chennai Super Kings", "Mumbai Indians", "Royal Challengers Bengaluru", "Kolkata Knight Riders");
        for (String team : teams) {
            List<String> roster = TeamRoster.forTeam("fixture", team, 1);
            assertThat(roster).as(team).hasSize(11);
            assertThat(new HashSet<>(roster)).as(team).hasSize(11);
        }
    }

    @Test
    void demoAndFixturesReturnDistinctUsableRosters() {
        assertThat(TeamRoster.forTeam("demo", "Blue Falcons", 1)).hasSize(11);
        assertThat(TeamRoster.forTeam("demo", "Green Lions", 2)).hasSize(11);
        assertThat(TeamRoster.forTeam("india-pakistan", "India", 1))
                .contains("Rohit Sharma", "Virat Kohli");
        assertThat(TeamRoster.forTeam("india-pakistan", "Pakistan", 2))
                .contains("Babar Azam", "Shaheen Shah Afridi");
    }
}
