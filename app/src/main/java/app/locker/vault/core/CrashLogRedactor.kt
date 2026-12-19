package app.locker.vault.core

/** Serializes only crash metadata useful for diagnosis; never exception messages. */
internal object CrashLogRedactor {
    private val stamp = Regex("""^=== (\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2})(?: · [^\r\n]*)? ===$""")
    private val plainStamp = Regex("""\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}""")
    private val type = Regex("""(?:app\.locker\.vault|java|javax|android|androidx|kotlin|kotlinx)\.[A-Za-z0-9_.$]{1,200}""")
    private val frame = Regex(
        """^\s*at ((?:app\.locker\.vault|java|javax|android|androidx|kotlin|kotlinx)\.[A-Za-z0-9_.$<>-]{1,240})(?:\((?:[^()\r\n:]{0,200})(?::(\d{1,7}))?\)| line (\d{1,7}))?$"""
    )

    fun render(throwable: Throwable, timestamp: String): String = buildString {
        require(plainStamp.matches(timestamp))
        appendLine("=== $timestamp ===")
        val exceptionClass = throwable.javaClass.name
        appendLine("Type: " + (exceptionClass.takeIf(type::matches) ?: "Throwable"))
        throwable.stackTrace.asSequence().take(80).forEach { element ->
            val symbol = element.className + "." + element.methodName
            safeFrame("at " + symbol + if (element.lineNumber > 0) " line " + element.lineNumber else "")
                ?.let { appendLine(it) }
        }
        appendLine()
    }

    /** Legacy reports may contain arbitrary messages, thread names and source paths. */
    fun redact(raw: String): String = buildString {
        raw.lineSequence().forEach { line ->
            val timestamp = stamp.matchEntire(line)?.groupValues?.get(1)
            val exceptionType = line.removePrefix("Type: ").takeIf {
                line.startsWith("Type: ") && (it == "Throwable" || type.matches(it))
            }
            when {
                timestamp != null -> {
                    if (isNotEmpty()) appendLine()
                    appendLine("=== $timestamp ===")
                }
                exceptionType != null -> appendLine("Type: $exceptionType")
                else -> safeFrame(line)?.let { appendLine(it) }
            }
        }
    }.trimEnd().let { if (it.isEmpty()) "" else "$it\n\n" }

    private fun safeFrame(line: String): String? {
        // Avoid parsing attacker-controlled or accidentally huge lines on the crash path.
        if (line.length > 480) return null
        val parts = frame.matchEntire(line)?.groupValues ?: return null
        val number = parts[2].ifEmpty { parts[3] }.toIntOrNull()?.takeIf { it > 0 }
        return "    at " + parts[1] + (number?.let { " line $it" } ?: "")
    }
}
