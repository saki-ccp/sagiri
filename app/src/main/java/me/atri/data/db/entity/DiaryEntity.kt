package me.atri.data.db.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "diary")
data class DiaryEntity(
    @PrimaryKey
    val date: String,
    val summary: String,
    val content: String,
    val mood: String?,
    val timestamp: Long
)
