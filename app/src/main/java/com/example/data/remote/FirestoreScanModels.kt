package com.example.data.remote

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class FirestoreScanStep(
    val stepNumber: Long = 1L,
    val title: String = "",
    val explanation: String = "",
    val expression: String = ""
)

@Keep
@IgnoreExtraProperties
data class FirestoreMathScan(
    @DocumentId val id: String = "",
    val userId: String = "",
    val extractedQuestion: String = "",
    val topic: String = "",
    val steps: List<FirestoreScanStep> = emptyList(),
    val finalAnswer: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
