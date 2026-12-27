package com.krikbuzz.live.chat.service;

import com.krikbuzz.live.chat.dto.ChatDtos.ChatHistoryResponse;
import com.krikbuzz.live.chat.dto.ChatDtos.ChatMessageDto;
import com.krikbuzz.live.chat.entity.ChatMessage;
import com.krikbuzz.live.chat.repository.ChatMessageRepository;
import com.krikbuzz.live.match.service.MatchService;
import com.krikbuzz.live.realtime.EventHub;
import com.krikbuzz.live.realtime.EventTypes;
import com.krikbuzz.live.security.AuthUser;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import org.springframework.data.domain.Limit;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Fan chat. A message is checked in a fixed order, and it is stored and broadcast only if it passes
 * every step:
 * <ol>
 *   <li>the match exists (404)</li>
 *   <li>the fan is under the rate limit (429)</li>
 *   <li>moderation allows the text (422)</li>
 * </ol>
 * (Login, and a non-empty text of at most 280 characters, are checked before this class is reached: 401
 * and 400.) Nothing is written to the database and nothing is sent to any socket unless all of them pass.
 */
@Service
public class ChatService {

    public static final int DEFAULT_LIMIT = 50;
    public static final int MAX_LIMIT = 200;

    private final MatchService matches;
    private final ChatMessageRepository repository;
    private final ChatRateLimiter rateLimiter;
    private final ChatModerationService moderation;
    private final EventHub events;

    /**
     * One lock per match, held while a message is saved and broadcast. It makes the order in which
     * messages reach the sockets the same as their ids, even when two fans send at the same moment.
     */
    private final ConcurrentMap<String, Lock> sendLocks = new ConcurrentHashMap<>();
    private final ConcurrentMap<Long, Lock> userLocks = new ConcurrentHashMap<>();

    public ChatService(MatchService matches, ChatMessageRepository repository, ChatRateLimiter rateLimiter,
                       ChatModerationService moderation, EventHub events) {
        this.matches = matches;
        this.repository = repository;
        this.rateLimiter = rateLimiter;
        this.moderation = moderation;
        this.events = events;
    }

    public ChatMessageDto send(String matchId, AuthUser fan, String rawText) {
        matches.require(matchId);
        Lock userLock = userLocks.computeIfAbsent(fan.id(), id -> new ReentrantLock());
        userLock.lock();
        try {
            if (!rateLimiter.tryAcquire(fan.id())) {
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                        "You have reached the 5-message limit. Please try again shortly.");
            }

            String text = rawText == null ? "" : rawText.trim();
            if (text.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Message text is required");
            }
            ModerationService.Verdict verdict = moderation.check(text);
            if (!verdict.allowed()) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, verdict.reason());
            }

            Lock matchLock = sendLocks.computeIfAbsent(matchId, id -> new ReentrantLock());
            matchLock.lock();
            try {
                ChatMessage saved = repository.save(new ChatMessage(matchId, fan.id(), fan.name(), text));
                ChatMessageDto dto = ChatMessageDto.from(saved);
                events.publish(matchId, EventTypes.CHAT, dto); // never throws
                return dto;
            } finally {
                matchLock.unlock();
            }
        } finally {
            userLock.unlock();
        }
    }

    /**
     * Without {@code since}: the latest {@code limit} messages. With it: the messages with a higher id,
     * which is what a fan who reconnected needs. Either way, oldest first.
     */
    public ChatHistoryResponse history(String matchId, Long since, Integer limit) {
        matches.require(matchId);
        int count = limit == null ? DEFAULT_LIMIT : limit;
        if (count < 1 || count > MAX_LIMIT) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "limit must be between 1 and " + MAX_LIMIT);
        }
        if (since != null && since < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "since must be 0 or more");
        }

        List<ChatMessage> rows;
        if (since == null) {
            rows = new ArrayList<>(repository.findByMatchIdOrderByIdDesc(matchId, Limit.of(count)));
            Collections.reverse(rows);
        } else {
            rows = repository.findByMatchIdAndIdGreaterThanOrderByIdAsc(matchId, since, Limit.of(count));
        }
        return new ChatHistoryResponse(matchId, rows.stream().map(ChatMessageDto::from).toList());
    }
}
