package app.locker.vault.core

import java.util.Locale

/** File types Locker can preview in-app without handing a decrypted copy to another app. */
enum class InAppFilePreview { TEXT, ARCHIVE, NONE }

object FilePreviewKinds {
    private val TEXT_EXTENSIONS = setOf(
        "txt", "text", "md", "markdown", "json", "xml", "csv", "tsv", "log",
        "ini", "conf", "cfg", "properties", "yml", "yaml", "srt", "vtt", "js", "css", "html", "htm"
    )
    private val ARCHIVE_EXTENSIONS = setOf("zip", "rar")
    private val TEXT_MIMES = setOf(
        "application/json", "application/xml", "application/x-yaml", "application/yaml",
        "application/javascript", "application/x-sh", "application/csv"
    )

    fun extensionOf(name: String): String {
        val base = name.substringAfterLast('/').substringAfterLast('\\')
        if (!base.contains('.')) return ""
        return base.substringAfterLast('.').lowercase(Locale.US)
    }

    fun kindFor(mimeType: String, fileName: String, title: String): InAppFilePreview {
        val name = fileName.ifBlank { title }
        val extension = extensionOf(name)
        val mime = mimeType.trim().lowercase(Locale.US)
        if (extension in ARCHIVE_EXTENSIONS ||
            mime == "application/zip" ||
            mime == "application/x-zip-compressed" ||
            mime == "application/vnd.rar" ||
            mime == "application/x-rar-compressed"
        ) {
            return InAppFilePreview.ARCHIVE
        }
        if (mime.startsWith("text/") || mime in TEXT_MIMES || extension in TEXT_EXTENSIONS) {
            return InAppFilePreview.TEXT
        }
        return InAppFilePreview.NONE
    }

    fun isTextEntry(entryName: String): Boolean {
        val extension = extensionOf(entryName)
        return extension in TEXT_EXTENSIONS
    }

    fun decodeText(bytes: ByteArray): String {
        val text = String(bytes, Charsets.UTF_8).trimStart('\uFEFF')
        if (text.indexOf('\u0000') >= 0) {
            return text.replace("\u0000", "")
        }
        return text
    }
}
