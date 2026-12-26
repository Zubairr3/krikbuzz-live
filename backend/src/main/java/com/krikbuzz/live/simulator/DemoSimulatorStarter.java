package com.krikbuzz.live.simulator;

import com.krikbuzz.live.match.DemoMatchSeeder;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Starts the always-live demo match when the server boots. The first ball is bowled one interval
 * after startup, by which time {@link DemoMatchSeeder} has created the match.
 * Turn it off with app.simulator.demo-enabled=false (the tests do).
 */
@Component
@ConditionalOnProperty(name = "app.simulator.demo-enabled", havingValue = "true", matchIfMissing = true)
public class DemoSimulatorStarter implements ApplicationRunner {

    private final MatchSimulator simulator;

    public DemoSimulatorStarter(MatchSimulator simulator) {
        this.simulator = simulator;
    }

    @Override
    public void run(ApplicationArguments args) {
        simulator.start(DemoMatchSeeder.DEMO_ID);
        simulator.start("india-pakistan");
        simulator.start("india-australia");
        simulator.start("india-england");
        simulator.start("csk-mi");
        simulator.start("rcb-kkr");
    }
}
