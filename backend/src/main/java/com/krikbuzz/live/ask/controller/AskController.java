package com.krikbuzz.live.ask.controller;

import com.krikbuzz.live.ask.dto.AskDtos.AskRequest;
import com.krikbuzz.live.ask.dto.AskDtos.AskResponse;
import com.krikbuzz.live.ask.service.AskService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * POST /api/matches/:id/ask {question} returns {answer, grounded, topic}.
 * 200 answered or refused (see grounded); 400 blank or over-long question; 401 not logged in; 404 unknown match.
 */
@RestController
@RequestMapping("/api/matches")
public class AskController {

    private final AskService service;

    public AskController(AskService service) {
        this.service = service;
    }

    @PostMapping("/{id}/ask")
    public AskResponse ask(@PathVariable String id, @Valid @RequestBody AskRequest request) {
        return service.ask(id, request.question().trim());
    }
}