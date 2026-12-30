package com.imm.yongyaotixing.data.model

import androidx.compose.runtime.Immutable
import java.util.UUID

@Immutable
data class ReviewItem(
    val name: String = "",
    val value: String = "",
    val unit: String = "",
    val referenceRange: String = ""
)

@Immutable
data class Review(
    val id: String = UUID.randomUUID().toString(),
    val date: String = "",
    val hospital: String = "",
    val department: String = "",
    val doctor: String = "",
    val items: List<ReviewItem> = emptyList(),
    val notes: String = ""
)
