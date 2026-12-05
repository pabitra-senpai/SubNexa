package com.subnexa.app.data.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Vertical placement of the subtitle overlay. */
enum class SubtitlePosition { BOTTOM, CENTER, TOP }

/** Horizontal alignment inside the overlay. */
enum class SubtitleAlignment { START, CENTER, END }

/** WYSIWYG subtitle style, persisted as JSON in ProjectEntity. */
@Serializable
data class SubtitleStyle(
    val fontFamily: String = "system",
    val fontSizeSp: Int = 24,
    val colorArgb: Long = 0xFFE8EAFF,
    val outlineDp: Int = 2,
    val backgroundBox: Boolean = false,
    val backgroundColorArgb: Long = 0xB3000000,
    val position: SubtitlePosition = SubtitlePosition.BOTTOM,
    val alignment: SubtitleAlignment = SubtitleAlignment.CENTER
) {
    companion object {
        val Default = SubtitleStyle()
        val defaultJson: String get() = Json.encodeToString(Default)
    }
}
