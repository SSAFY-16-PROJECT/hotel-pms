package com.ssafy.hotelpms.ai.assistant.repository;

import com.ssafy.hotelpms.ai.assistant.domain.ConversationId;
import com.ssafy.hotelpms.ai.assistant.domain.MemoryEntry;
import com.ssafy.hotelpms.ai.assistant.domain.MemoryType;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class AssistantMemoryRepository {

    private final NamedParameterJdbcTemplate namedJdbcTemplate;

    public List<MemoryEntry> findMessages(long userId, LocalDate businessDate) {
        return namedJdbcTemplate.query("""
                SELECT type, content, "timestamp"
                FROM spring_ai_chat_memory
                WHERE conversation_id = :id AND type IN ('USER', 'ASSISTANT')
                ORDER BY sequence_id
                """, new MapSqlParameterSource("id", ConversationId.of(userId, businessDate)),
                (rs, rowNum) -> new MemoryEntry(MemoryType.valueOf(rs.getString("type")), rs.getString("content"),
                        rs.getTimestamp("timestamp").toLocalDateTime()));
    }

    public void append(long userId, LocalDate businessDate, MemoryType type, String content,
            LocalDateTime timestamp) {
        namedJdbcTemplate.update("""
                INSERT INTO spring_ai_chat_memory (conversation_id, content, type, "timestamp", sequence_id)
                SELECT :id, :content, :type, :timestamp, COALESCE(MAX(sequence_id), 0) + 1
                FROM spring_ai_chat_memory
                WHERE conversation_id = :id
                """, new MapSqlParameterSource()
                .addValue("id", ConversationId.of(userId, businessDate))
                .addValue("content", content)
                .addValue("type", type.name())
                .addValue("timestamp", timestamp));
    }

    public int deleteOtherDays(long userId, LocalDate businessDate) {
        return namedJdbcTemplate.update("""
                DELETE FROM spring_ai_chat_memory
                WHERE conversation_id LIKE :prefix AND conversation_id <> :id
                """, new MapSqlParameterSource()
                .addValue("prefix", ConversationId.userPrefix(userId) + "%")
                .addValue("id", ConversationId.of(userId, businessDate)));
    }

    public int deleteUser(long userId) {
        return namedJdbcTemplate.update("""
                DELETE FROM spring_ai_chat_memory
                WHERE conversation_id LIKE :prefix
                """, new MapSqlParameterSource("prefix", ConversationId.userPrefix(userId) + "%"));
    }
}
