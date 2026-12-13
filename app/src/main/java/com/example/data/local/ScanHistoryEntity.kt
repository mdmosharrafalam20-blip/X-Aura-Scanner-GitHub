package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "scan_history")
data class ScanHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val extractedQuestion: String,
    val topic: String,
    val stepsJson: String,
    val finalAnswer: String,
    val isSamplePreview: Boolean,
    val thumbnailPath: String?,
    val createdAtMillis: Long
)
