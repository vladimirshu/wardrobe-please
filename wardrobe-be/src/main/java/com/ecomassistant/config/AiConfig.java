package com.ecomassistant.config;

import com.ecomassistant.memory.ExpiringInMemoryChatMemoryRepository;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.ChatMemoryRepository;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class AiConfig {
    public static final int MAX_MESSAGES = 20;

    /**
     * Conversation memory model: the client owns the token ({@code conversationId}, a random
     * UUID recommended), history is kept per token for the query-analysis call only, windowed
     * to the last {@link #MAX_MESSAGES} messages, and dropped after 24 hours (configurable)
     * without a new turn. Memory is in-process only: lost on restart and not shared between
     * instances. Replace this bean with a persistent repository to change that.
     */
    @Bean
    public ChatMemoryRepository chatMemoryRepository(Clock clock, EcomMemoryProperties properties) {
        return new ExpiringInMemoryChatMemoryRepository(clock, properties);
    }

    @Bean
    public ChatMemory chatMemory(ChatMemoryRepository chatMemoryRepository) {
        return MessageWindowChatMemory.builder().maxMessages(MAX_MESSAGES).chatMemoryRepository(chatMemoryRepository).build();
    }
}
