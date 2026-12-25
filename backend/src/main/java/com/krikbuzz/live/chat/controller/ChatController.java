package com.krikbuzz.live.chat.controller;

import com.krikbuzz.live.chat.dto.ChatDtos.ChatHistoryResponse;
import com.krikbuzz.live.chat.dto.ChatDtos.ChatMessageDto;
import com.krikbuzz.live.chat.dto.ChatDtos.SendChatRequest;
import com.krikbuzz.live.chat.service.ChatService;
import com.krikbuzz.live.security.AuthUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Chat for one match. Anyone can read the history (every GET under /api/matches is public); sending
 * needs a login (every other /api route does, see SecurityConfig).
 *
 * <p>Status codes for sending: 201 sent; 400 empty or over-long text; 401 not logged in; 404 unknown
 * match; 422 blocked by moderation; 429 too many messages.
 */
@RestController
@RequestMapping("/api/matches")
public class ChatController {

    private final ChatService service;

    public ChatController(ChatService service) {
        this.service = service;
    }

    @PostMapping("/{id}/chat")
    public ResponseEntity<ChatMessageDto> send(@PathVariable String id,
                                               @Valid @RequestBody SendChatRequest request,
                                               @AuthenticationPrincipal AuthUser fan) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.send(id, fan, request.text()));
    }

    @GetMapping("/{id}/chat")
    public ChatHistoryResponse history(@PathVariable String id,
                                       @RequestParam(required = false) Long since,
                                       @RequestParam(required = false) Integer limit) {
        return service.history(id, since, limit);
    }
}