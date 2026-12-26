package com.krikbuzz.live.simulator;

import com.krikbuzz.live.match.entity.Ball;
import com.krikbuzz.live.match.entity.ExtraType;
import java.util.List;

/**
 * Where an innings stands, rebuilt from the stored balls. Because it is derived from the database
 * every time, the simulator can be stopped and restarted without losing its place.
 *
 * <p>Batters are tracked as positions in the batting order: the two at the crease and the next one in.
 */
record InningsState(int runs, int wickets, int legalBalls, int strikerIdx, int nonStrikerIdx, int nextBatterIdx) {

    static InningsState fresh() {
        return new InningsState(0, 0, 0, 0, 1, 2);
    }

    static InningsState replay(List<Ball> inningsBalls) {
        int runs = 0;
        int wickets = 0;
        int legal = 0;
        int striker = 0;
        int nonStriker = 1;
        int next = 2;
        for (Ball b : inningsBalls) {
            runs += b.totalRuns();
            if (b.isLegal()) {
                legal++;
            }
            // Runs the batters actually ran: off the bat, plus byes and leg byes.
            int ran = b.getRuns();
            if (b.getExtraType() == ExtraType.BYE || b.getExtraType() == ExtraType.LEG_BYE) {
                ran += b.getExtras();
            }
            if (b.isWicket()) {
                wickets++;
                if (next < 11) {
                    striker = next++;
                } else {
                    striker = nonStriker;
                }
            } else if (ran % 2 == 1) {
                int t = striker;
                striker = nonStriker;
                nonStriker = t;
            }
            if (b.isLegal() && b.getBallInOver() == 6) { // end of the over: batters change ends
                int t = striker;
                striker = nonStriker;
                nonStriker = t;
            }
        }
        return new InningsState(runs, wickets, legal, striker, nonStriker, next);
    }
}
