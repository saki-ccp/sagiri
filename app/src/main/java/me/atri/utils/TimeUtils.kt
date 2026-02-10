package me.atri.utils

import java.time.ZoneId
import java.util.TimeZone

object TimeUtils {
    val CHINA_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")
    val CHINA_TIMEZONE: TimeZone = TimeZone.getTimeZone(CHINA_ZONE)
}
