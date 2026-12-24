package com.krikbuzz.live.match.service;

import com.krikbuzz.live.match.entity.Match;
import com.krikbuzz.live.match.repository.MatchRepository;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Looks matches up for the rest of the application, so controllers and other features never need to
 * talk to {@link MatchRepository} themselves, and "unknown match" is answered the same way everywhere.
 */
@Service
public class MatchService {

    private final MatchRepository matches;

    public MatchService(MatchRepository matches) {
        this.matches = matches;
    }

    public List<Match> list() {
        return matches.findAll();
    }

    /** The match, or a 404 "Match not found". */
    public Match require(String id) {
        return matches.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Match not found"));
    }

    public boolean exists(String id) {
        return matches.existsById(id);
    }
}