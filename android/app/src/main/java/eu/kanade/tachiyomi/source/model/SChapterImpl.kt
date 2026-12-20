@file:Suppress("ktlint:standard:property-naming")

package eu.kanade.tachiyomi.source.model

import kotlinx.serialization.json.JsonObject

class SChapterImpl : SChapter {
    override lateinit var url: String

    override lateinit var name: String

    override var thumbnail: SChapter.Thumbnail? = null

    override var chapter_number: Float = -1f

    @Deprecated("Provide SChapter.scanlators instead")
    override var scanlator: String?
        get() = scanlators.joinToString().ifEmpty { null }
        set(value) {
            scanlators = listOfNotNull(value?.trim()?.ifEmpty { null })
        }

    override var scanlators: List<String> = emptyList()

    override var date_upload: Long = 0

    override var hasMusic: Boolean = false

    override var memo: JsonObject = JsonObject(emptyMap())
}
