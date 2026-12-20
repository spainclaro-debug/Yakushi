package dev.spainclaro.tanoshi.extensions.keiyoushi

/**
 * One Tachiyomi/Mihon extension listed in a Keiyoushi-compatible repository.
 * The extension itself is an Android APK/JAR built against the Tachiyomi
 * extension API; [apkUrl] is what the Android runtime installs.
 */
data class KeiyoushiExtension(
    val name: String,
    val packageName: String,
    val apkUrl: String,
    val iconUrl: String?,
    val jarUrl: String?,
    val extensionLib: String,
    val versionCode: Long,
    val versionName: String,
    val contentWarning: String,
    val sources: List<KeiyoushiSource>,
)

data class KeiyoushiSource(
    val id: Long,
    val name: String,
    val language: String,
    val homeUrl: String,
    val mirrorUrls: List<String> = emptyList(),
    val message: String? = null,
)

data class KeiyoushiIndex(
    val name: String,
    val badgeLabel: String,
    val signingKey: String,
    val iconUrl: String?,
    val extensions: List<KeiyoushiExtension>,
    val extensionListUrl: String? = null,
)

/** A user-added Keiyoushi-compatible extension repository. */
data class KeiyoushiRepository(
    val catalogUrl: String,
    val label: String,
    val isDefault: Boolean = false,
)
