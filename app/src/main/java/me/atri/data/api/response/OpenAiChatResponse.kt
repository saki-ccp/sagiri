package me.atri.data.api.response

import kotlinx.serialization.Serializable

@Serializable
data class OpenAiChatResponse(
    val choices: List<Choice> = emptyList(),
    val error: OpenAiError? = null
) {
    @Serializable
    data class Choice(
        val message: Message? = null
    )

    @Serializable
    data class Message(
        val role: String? = null,
        val content: String? = null
    )

    @Serializable
    data class OpenAiError(
        val message: String? = null,
        val type: String? = null,
        val code: String? = null
    )
}
