package org.example.assistant.ai;

import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ChatMessageDeserializer;
import dev.langchain4j.data.message.ChatMessageSerializer;
import dev.langchain4j.store.memory.chat.ChatMemoryStore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.assistant.entity.ChatSession;
import org.example.assistant.mapper.ChatSessionMapper;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 基于 MySQL JSON 字段（chat_session.memory_json）的 LangChain4j ChatMemoryStore 实现，
 * 保证多轮对话记忆在服务重启后可完整恢复。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PersistentChatMemoryStore implements ChatMemoryStore {

    private final ChatSessionMapper chatSessionMapper;

    @Override
    public List<ChatMessage> getMessages(Object memoryId) {
        Long sessionId = parseSessionId(memoryId);
        if (sessionId == null) {
            return new ArrayList<>();
        }
        ChatSession session = chatSessionMapper.selectById(sessionId);
        if (session == null || session.getMemoryJson() == null || session.getMemoryJson().isBlank()) {
            return new ArrayList<>();
        }
        try {
            return new ArrayList<>(ChatMessageDeserializer.messagesFromJson(session.getMemoryJson()));
        } catch (Exception e) {
            log.warn("反序列化会话 {} 记忆失败，返回空记忆", sessionId);
            return new ArrayList<>();
        }
    }

    @Override
    public void updateMessages(Object memoryId, List<ChatMessage> messages) {
        Long sessionId = parseSessionId(memoryId);
        if (sessionId == null) {
            return;
        }
        ChatSession session = chatSessionMapper.selectById(sessionId);
        if (session == null) {
            return;
        }
        String json = ChatMessageSerializer.messagesToJson(messages);
        session.setMemoryJson(json);
        chatSessionMapper.updateById(session);
    }

    @Override
    public void deleteMessages(Object memoryId) {
        Long sessionId = parseSessionId(memoryId);
        if (sessionId == null) {
            return;
        }
        ChatSession session = chatSessionMapper.selectById(sessionId);
        if (session != null) {
            session.setMemoryJson("[]");
            chatSessionMapper.updateById(session);
        }
    }

    private Long parseSessionId(Object memoryId) {
        if (memoryId instanceof Long l) {
            return l;
        }
        if (memoryId instanceof Number n) {
            return n.longValue();
        }
        if (memoryId instanceof String s) {
            try {
                return Long.parseLong(s);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }
}
