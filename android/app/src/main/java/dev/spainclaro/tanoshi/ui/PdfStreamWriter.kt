package dev.spainclaro.tanoshi.ui

import java.io.OutputStream
import java.util.HashMap
import java.util.Locale

/**
 * Small streaming PDF writer for JPEG pages.
 *
 * Each page is written as a JPEG XObject immediately, so the whole document is
 * never held in memory (unlike PdfDocument, which caused the app to be killed
 * while finalizing large manga PDFs).
 */
class PdfStreamWriter(private val output: OutputStream) {
    private var position = 0L
    private val offsets = HashMap<Int, Long>()
    private val kids = ArrayList<Int>()
    private var nextObject = 3
    private var maxObject = 2

    init {
        writeString("%PDF-1.4\n%\u00e2\u00e3\u00cf\u00d3\n")
    }

    fun addJpegPage(jpeg: ByteArray, width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        val imageObject = nextObject++
        val contentObject = nextObject++
        val pageObject = nextObject++
        maxObject = pageObject

        offsets[imageObject] = position
        writeString(
            "$imageObject 0 obj\n" +
                "<< /Type /XObject /Subtype /Image /Width $width /Height $height " +
                "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode " +
                "/Length ${jpeg.size} >>\nstream\n"
        )
        writeBytes(jpeg)
        writeString("\nendstream\nendobj\n")

        val pageWidth = 595.0
        val pageHeight = 842.0
        val scale = minOf(pageWidth / width, pageHeight / height)
        val drawWidth = width * scale
        val drawHeight = height * scale
        val x = (pageWidth - drawWidth) / 2.0
        val y = (pageHeight - drawHeight) / 2.0
        val content = String.format(
            Locale.US,
            "q\n%.3f 0 0 %.3f %.3f %.3f cm\n/Im0 Do\nQ\n",
            drawWidth,
            drawHeight,
            x,
            y,
        ).toByteArray(Charsets.US_ASCII)
        offsets[contentObject] = position
        writeString(
            "$contentObject 0 obj\n<< /Length ${content.size} >>\nstream\n"
        )
        writeBytes(content)
        writeString("endstream\nendobj\n")

        kids.add(pageObject)
        offsets[pageObject] = position
        writeString(
            "$pageObject 0 obj\n" +
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] " +
                "/Resources << /XObject << /Im0 $imageObject 0 R >> >> " +
                "/Contents $contentObject 0 R >>\nendobj\n"
        )
    }

    fun finish() {
        offsets[1] = position
        writeString("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
        val kidList = kids.joinToString(" ") { "$it 0 R" }
        offsets[2] = position
        writeString(
            "2 0 obj\n<< /Type /Pages /Kids [ $kidList ] /Count ${kids.size} >>\nendobj\n"
        )
        val xrefOffset = position
        writeString("xref\n0 ${maxObject + 1}\n")
        writeString("0000000000 65535 f \n")
        for (number in 1..maxObject) {
            val offset = offsets[number] ?: 0L
            writeString(String.format(Locale.US, "%010d 00000 n \n", offset))
        }
        writeString(
            "trailer\n<< /Size ${maxObject + 1} /Root 1 0 R >>\n" +
                "startxref\n$xrefOffset\n%%EOF\n"
        )
        output.flush()
    }

    private fun writeString(value: String) = writeBytes(value.toByteArray(Charsets.US_ASCII))

    private fun writeBytes(bytes: ByteArray) {
        output.write(bytes)
        position += bytes.size
    }
}
