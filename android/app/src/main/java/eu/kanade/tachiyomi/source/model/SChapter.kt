@file:Suppress("ktlint:standard:property-naming")

package eu.kanade.tachiyomi.source.model

import kotlinx.serialization.json.JsonObject
import java.io.Serializable

interface SChapter : Serializable {
    var url: String

    var name: String

    /** Thumbnail image of the chapter, when the source provides one. */
    var thumbnail: Thumbnail?

    var chapter_number: Float

    @Deprecated("Provide SChapter.scanlators instead")
    var scanlator: String?

    var scanlators: List<String>

    var date_upload: Long

    /** Whether the chapter has background music. */
    var hasMusic: Boolean

    /**
     * Extra metadata associated with the chapter.
     *
     * The JSON object is not visible to users and intended for internal or source-specific
     * purposes. Apps may define their own namespaced keys (e.g., `"mihon.*"`) for sources to populate.
     *
     * @since tachiyomix 1.6
     */
    var memo: JsonObject

    fun copyFrom(other: SChapter) {
        name = other.name
        url = other.url
        date_upload = other.date_upload
        chapter_number = other.chapter_number
        scanlator = other.scanlator
        scanlators = other.scanlators
        thumbnail = other.thumbnail
        hasMusic = other.hasMusic
        memo = other.memo
    }

    class Thumbnail(
        val url: String,
        val aspectRatio: Double = 1.0,
    )

    companion object {
        fun create(): SChapter = SChapterImpl()
    }
}
