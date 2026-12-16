package com.example.ai.chat

import com.example.ai.chat.model.ChatMessage
import com.example.ai.chat.provider.AIProvider
import com.example.ai.chat.provider.AIProviderResult

/** Test-only fallback for fake providers that implement only the one-shot API. */
interface NonStreamingTestProvider : AIProvider {
    override suspend fun generateStreamingResponse(
        messages: List<ChatMessage>,
        systemInstruction: String,
        onToken: (String) -> Unit
    ): AIProviderResult = generateResponse(messages, systemInstruction).also { result ->
        if (result is AIProviderResult.Success) onToken(result.text)
    }
}
