package com.krikbuzz.live.match;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;


import com.krikbuzz.live.match.entity.Match;
import com.krikbuzz.live.match.entity.MatchStatus;
import com.krikbuzz.live.match.repository.MatchRepository;
/** Makes sure the always-live "demo" match exists. The simulator (Day 2) drives it. */
@Component
public class DemoMatchSeeder implements ApplicationRunner {

    public static final String DEMO_ID = "demo";

    private final MatchRepository matches;

    public DemoMatchSeeder(MatchRepository matches) {
        this.matches = matches;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!matches.existsById(DEMO_ID)) {
            matches.save(new Match(DEMO_ID, "Demo T20: Blue Falcons vs Green Lions",
                    "Blue Falcons", "Green Lions", MatchStatus.LIVE, 5));
        }
        saveFixture("india-pakistan", "Demo Simulation: India vs Pakistan",
                "India", "Pakistan");
        saveFixture("india-australia", "Demo Simulation: India vs Australia",
                "India", "Australia");
        saveFixture("india-england", "Demo Simulation: India vs England",
                "India", "England");
        saveFixture("csk-mi", "Demo Simulation: Chennai Super Kings vs Mumbai Indians",
                "Chennai Super Kings", "Mumbai Indians");
        saveFixture("rcb-kkr", "Demo Simulation: Royal Challengers Bengaluru vs Kolkata Knight Riders",
                "Royal Challengers Bengaluru", "Kolkata Knight Riders");
    }

    private void saveFixture(String id, String title, String teamA, String teamB) {
        if (!matches.existsById(id)) {
            matches.save(new Match(id, title, teamA, teamB, MatchStatus.LIVE, 5));
        }
    }
}
