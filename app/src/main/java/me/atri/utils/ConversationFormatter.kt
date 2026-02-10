package me.atri.utils

import me.atri.data.db.entity.MessageEntity
import me.atri.utils.TimeUtils

object ConversationFormatter {
    fun buildConversationLog(messages: List<MessageEntity>): String {
        if (messages.isEmpty()) return ""
        val zone = TimeUtils.CHINA_ZONE
        val formatter = java.time.format.DateTimeFormatter.ofPattern("HH:mm")
        val builder = StringBuilder()
        val maxChars = 3000
        for (message in messages.takeLast(60)) {
            val time = java.time.Instant.ofEpochMilli(message.timestamp)
                .atZone(zone)
                .toLocalTime()
                .format(formatter)
            val speaker = if (message.isFromAtri) "纱雾" else "哥哥"
            val content = message.content.trim()
            if (content.isBlank()) continue
            builder.append("[").append(time).append(" ").append(speaker).append("] ")
                .append(content)
                .append('\n')
            if (builder.length >= maxChars) break
        }
        return builder.toString().trim()
    }
}