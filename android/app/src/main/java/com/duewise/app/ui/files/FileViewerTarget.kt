package com.duewise.app.ui.files

/** Pass the stored path and either an already-resolved signed HTTPS URL or an empty URL to use the BFF. */
data class FileViewerTarget(
    val path: String,
    val url: String = "",
)

internal fun fileViewerTitle(path: String): String {
    val name = path.trim().substringAfterLast('/').substringAfterLast('\\')
        .map { character -> if (character.isISOControl()) ' ' else character }
        .joinToString("")
        .trim()
        .take(120)
    return name.ifEmpty { "Attachment" }
}
