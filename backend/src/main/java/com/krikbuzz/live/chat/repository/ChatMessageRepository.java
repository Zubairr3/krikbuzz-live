package com.krikbuzz.live.chat.repository;

import com.krikbuzz.live.chat.entity.ChatMessage;
import java.util.List;
import java.time.Instant;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    /** The newest messages of a match, newest first. */
    List<ChatMessage> findByMatchIdOrderByIdDesc(String matchId, Limit limit);

    /** Messages after the given id, oldest first: what a reconnecting fan missed. */
    List<ChatMessage> findByMatchIdAndIdGreaterThanOrderByIdAsc(String matchId, long id, Limit limit);

    long countByMatchId(String matchId);
    long countByUserIdAndCreatedAtGreaterThan(long userId, Instant createdAt);
}