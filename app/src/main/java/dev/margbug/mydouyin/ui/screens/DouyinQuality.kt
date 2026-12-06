package dev.margbug.mydouyin.ui.screens

import androidx.compose.runtime.compositionLocalOf
import dev.margbug.mydouyin.data.model.DyQuality

internal val LocalDouyinQualityChange = compositionLocalOf<(Int) -> Unit> { {} }

private val resolutionLabel = Regex("""(\d{3,4})[Pp]""")

internal fun DyQuality.resolution(): Int = when (name.uppercase()) {
    "8K" -> 4320
    "4K" -> 2160
    "2K" -> 1440
    else -> resolutionLabel.find(name)?.groupValues?.get(1)?.toIntOrNull() ?: 0
}

internal fun selectDouyinQuality(qualities: List<DyQuality>, highest: Boolean, preferred: Int): Int {
    if (!highest && preferred <= 0) return 0
    val ranked = qualities.withIndex().filter { it.value.resolution() > 0 }
    val choice = if (highest) {
        ranked.maxByOrNull { it.value.resolution() }
    } else {
        ranked.filter { it.value.resolution() <= preferred }.maxByOrNull { it.value.resolution() }
            ?: ranked.minByOrNull { it.value.resolution() }
    }
    return choice?.index?.plus(1) ?: 0
}
