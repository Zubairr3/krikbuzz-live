package com.krikbuzz.live.match;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin-only. The role check lives in SecurityConfig (POST /api/matches/&#42;/simulate requires ADMIN),
 * so it is enforced before this method runs. The real simulator arrives on Day 2.
 */
@RestController
@RequestMapping("/api/matches")
public class SimulationController {

    @PostMapping("/{id}/simulate")
    public ResponseEntity<Map<String, String>> simulate(@PathVariable String id) {
        return ResponseEntity.status(HttpStatus.NOT_IMPLEMENTED)
                .body(Map.of("error", "Simulator not built yet"));
    }
}
