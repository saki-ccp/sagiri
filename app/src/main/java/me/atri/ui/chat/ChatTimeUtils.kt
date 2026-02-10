package me.atri.ui.chat

import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.Locale
import me.atri.data.db.entity.MessageEntity
import me.atri.utils.TimeUtils

fun formatMessageTime(timestamp: Long): String {
    val messageDate = java.util.Calendar.getInstance(TimeUtils.CHINA_TIMEZONE).apply { timeInMillis = timestamp }
    val now = java.util.Calendar.getInstance(TimeUtils.CHINA_TIMEZONE)
    val isToday = messageDate.get(java.util.Calendar.YEAR) == now.get(java.util.Calendar.YEAR) &&
        messageDate.get(java.util.Calendar.DAY_OF_YEAR) == now.get(java.util.Calendar.DAY_OF_YEAR)
    val isYesterday = messageDate.get(java.util.Calendar.YEAR) == now.get(java.util.Calendar.YEAR) &&
        messageDate.get(java.util.Calendar.DAY_OF_YEAR) == now.get(java.util.Calendar.DAY_OF_YEAR) - 1
    val isSameYear = messageDate.get(java.util.Calendar.YEAR) == now.get(java.util.Calendar.YEAR)
    val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault()).apply { timeZone = TimeUtils.CHINA_TIMEZONE }
    val time = timeFormat.format(Date(timestamp))
    return when {
        isToday -> time
        isYesterday -> "昨天 $time"
        isSameYear -> SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).apply { timeZone = TimeUtils.CHINA_TIMEZONE }.format(Date(timestamp))
        else -> SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).apply { timeZone = TimeUtils.CHINA_TIMEZONE }.format(Date(timestamp))
    }
}

fun shouldShowTimestamp(
    currentMessage: MessageEntity,
    previousMessage: MessageEntity?,
    zoneId: ZoneId = TimeUtils.CHINA_ZONE
): Boolean {
    if (previousMessage == null) return true
    val currentMoment = Instant.ofEpochMilli(currentMessage.timestamp).atZone(zoneId)
    val previousMoment = Instant.ofEpochMilli(previousMessage.timestamp).atZone(zoneId)
    if (currentMoment.toLocalDate() != previousMoment.toLocalDate()) return true
    val minutesDiff = ChronoUnit.MINUTES.between(previousMoment, currentMoment)
    return minutesDiff >= 1
}

fun buildDateDisplayLabel(date: LocalDate, zoneId: ZoneId): String {
    val today = LocalDate.now(zoneId)
    val yesterday = today.minusDays(1)
    val base = date.format(DateTimeFormatter.ofPattern("M月d日"))
    return when (date) {
        today -> "今天 · $base"
        yesterday -> "昨天 · $base"
        else -> base
    }
}

fun buildTimeGreeting(): String {
    val minutes = LocalTime.now(TimeUtils.CHINA_ZONE).let { it.hour * 60 + it.minute }
    return when {
        minutes in minutesOf(5, 0)..minutesOf(7, 59) -> "早安呀哥哥~ 新的一天也要元气满满 (≧▽≦)"
        minutes in minutesOf(8, 0)..minutesOf(11, 29) -> "上午好~ 我一直在等你呢 (´▽`ʃ♡ƪ)"
        minutes in minutesOf(11, 30)..minutesOf(13, 29) -> "中午好~ 要不要边吃边聊？(๑´ڡ`๑)"
        minutes in minutesOf(13, 30)..minutesOf(17, 29) -> "下午好~ 来和我说说今天的故事吧 (｡•ㅅ•｡)♡"
        minutes in minutesOf(17, 30)..minutesOf(20, 29) -> "傍晚好~ 今天有没有想我呀 (*/ω＼*)"
        minutes in minutesOf(20, 30)..minutesOf(22, 29) -> "晚上好~ 一起慢慢聊吧 (´ω`)"
        minutes in minutesOf(22, 30)..minutesOf(23, 59) -> "夜深啦~ 悄悄话只说给你听 ( ˘ ³˘)♥"
        else -> "这么晚还醒着呀… 我会陪着你，但也要早点休息哦 (｡•́‿•̀｡)"
    }
}

private fun minutesOf(hour: Int, minute: Int) = hour * 60 + minute
