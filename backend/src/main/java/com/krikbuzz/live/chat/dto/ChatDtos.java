package com.krikbuzz.live.chat.dto;

import com.krikbuzz.live.chat.entity.ChatMessage;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

public final class ChatDtos {

    /** The longest message a fan may send. */
    public static final int MAX_TEXT_LENGTH = 280;

    private ChatDtos() {
    }

    public record SendChatRequest(@NotBlank @Size(max = MAX_TEXT_LENGTH) String text) {
    }

    /** A chat message as seen by fans: returned by the API and pushed over {@code /ws/events}. */
    public record ChatMessageDto(long id, String matchId, long userId, String name, String text, Instant createdAt) {

        public static ChatMessageDto from(ChatMessage m) {
            return new ChatMessageDto(m.getId(), m.getMatchId(), m.getUserId(), m.getUserName(),
                    m.getText(), m.getCreatedAt());
        }
    }

    /** Oldest first, so the client can append them in order. */
    public record ChatHistoryResponse(String matchId, List<ChatMessageDto> messages) {
    }
}