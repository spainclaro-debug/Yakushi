package eu.kanade.tachiyomi

/**
 * App metadata exposed to Tachiyomi extensions (extension-lib 1.3+).
 */
object AppInfo {
    fun getVersionCode(): Int = 109

    fun getVersionName(): String = "0.16.109"

    fun getSupportedImageMimeTypes(): List<String> =
        listOf("image/jpeg", "image/png", "image/webp", "image/gif", "image/avif")
}
