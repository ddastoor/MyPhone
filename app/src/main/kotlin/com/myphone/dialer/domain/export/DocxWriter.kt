package com.myphone.dialer.domain.export

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Pure-Kotlin, zero-dependency OOXML (.docx) generator so Google Docs and
 * Word-compatible Android editors import call dossiers as real editable documents.
 */
object DocxWriter {

    const val DOCX_MIME_TYPE =
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document"

    private const val CONTENT_TYPES_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
</Types>"""

    private const val ROOT_RELS_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

    /**
     * Converts plain text or Markdown (headings `#` / `##`, bullet items `- ` / `* `,
     * and regular lines) into a valid `.docx` ZIP byte array.
     */
    fun fromMarkdown(
        title: String,
        markdownContent: String,
    ): ByteArray {
        val documentXml = buildDocumentXml(title = title, markdownContent = markdownContent)
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            writeZipEntry(zip, "[Content_Types].xml", CONTENT_TYPES_XML)
            writeZipEntry(zip, "_rels/.rels", ROOT_RELS_XML)
            writeZipEntry(zip, "word/document.xml", documentXml)
        }
        return out.toByteArray()
    }

    internal fun buildDocumentXml(
        title: String,
        markdownContent: String,
    ): String {
        val lines = markdownContent.replace("\r\n", "\n").split("\n")
        val hasLeadingHeading = lines.firstOrNull { it.isNotBlank() }?.trimStart()?.startsWith("#") == true
        val sb = StringBuilder(markdownContent.length + 512)
        sb.append(
            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:body>
"""
        )

        val cleanTitle = title.trim()
        if (cleanTitle.isNotEmpty() && !hasLeadingHeading) {
            appendParagraph(sb, cleanTitle, bold = true, fontSizeHalfPoints = 32)
        }

        for (rawLine in lines) {
            val trimmed = rawLine.trim()
            when {
                trimmed.isEmpty() -> {
                    sb.append("    <w:p/>\n")
                }
                trimmed.startsWith("### ") -> {
                    appendParagraph(sb, stripInlineMarkdown(trimmed.removePrefix("### ")), bold = true, fontSizeHalfPoints = 24)
                }
                trimmed.startsWith("## ") -> {
                    appendParagraph(sb, stripInlineMarkdown(trimmed.removePrefix("## ")), bold = true, fontSizeHalfPoints = 28)
                }
                trimmed.startsWith("# ") -> {
                    appendParagraph(sb, stripInlineMarkdown(trimmed.removePrefix("# ")), bold = true, fontSizeHalfPoints = 32)
                }
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                    val bulletText = "\u2022 " + stripInlineMarkdown(trimmed.substring(2).trim())
                    appendParagraph(sb, bulletText, bold = false, fontSizeHalfPoints = 22)
                }
                else -> {
                    appendParagraph(sb, stripInlineMarkdown(trimmed), bold = false, fontSizeHalfPoints = 22)
                }
            }
        }

        sb.append("    <w:sectPr/>\n  </w:body>\n</w:document>")
        return sb.toString()
    }

    private fun appendParagraph(
        sb: StringBuilder,
        text: String,
        bold: Boolean,
        fontSizeHalfPoints: Int,
    ) {
        sb.append("    <w:p><w:r><w:rPr>")
        if (bold) {
            sb.append("<w:b/>")
        }
        sb.append("<w:sz w:val=\"").append(fontSizeHalfPoints).append("\"/>")
        sb.append("</w:rPr><w:t xml:space=\"preserve\">")
        sb.append(escapeXml(text))
        sb.append("</w:t></w:r></w:p>\n")
    }

    private fun stripInlineMarkdown(line: String): String =
        line.replace("**", "").replace("__", "").replace("`", "")

    private fun escapeXml(input: String): String {
        val sb = StringBuilder(input.length + 16)
        for (ch in input) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                else -> {
                    // Strip invalid XML 1.0 control characters
                    if (ch == '\t' || ch == '\n' || ch == '\r' || ch.code >= 0x20) {
                        sb.append(ch)
                    }
                }
            }
        }
        return sb.toString()
    }

    private fun writeZipEntry(zip: ZipOutputStream, entryName: String, content: String) {
        val entry = ZipEntry(entryName)
        zip.putNextEntry(entry)
        zip.write(content.toByteArray(StandardCharsets.UTF_8))
        zip.closeEntry()
    }
}
