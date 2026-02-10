package me.atri.data.api.request

import kotlinx.serialization.Serializable

@Serializable
data class OpenAiChatRequest(
    val model: String,
    val messages: List<Message>,
    val temperature: Double? = null,
    val stream: Boolean = false
) {
    @Serializable
    data class Message(
        val role: String,
        val content: String
    )
}
