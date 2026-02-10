package me.atri.data.api.response

import kotlinx.serialization.Serializable

@Serializable
data class OpenAiModelListResponse(
    val data: List<ModelItem> = emptyList()
) {
    @Serializable
    data class ModelItem(
        val id: String
    )
}
