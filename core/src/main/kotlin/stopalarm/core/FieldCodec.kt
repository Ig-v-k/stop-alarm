package stopalarm.core

/**
 * Packs text fields into one line ("a|b|c") and rows into lines, escaping the separator,
 * backslash and line breaks. Enough for settings storage without a JSON library.
 */
object FieldCodec {
    private const val SEPARATOR = '|'

    fun encode(fields: List<String>): String = fields.joinToString(SEPARATOR.toString()) { escape(it) }

    fun decode(line: String): List<String> {
        val fields = mutableListOf<String>()
        val current = StringBuilder()
        var index = 0
        while (index < line.length) {
            val character = line[index]
            if (character == '\\' && index + 1 < line.length) {
                current.append(
                    when (val escaped = line[index + 1]) {
                        'n' -> '\n'
                        'r' -> '\r'
                        else -> escaped
                    },
                )
                index += 2
                continue
            }
            if (character == SEPARATOR) {
                fields += current.toString()
                current.clear()
            } else {
                current.append(character)
            }
            index++
        }
        fields += current.toString()
        return fields
    }

    fun encodeRows(rows: List<List<String>>): String = rows.joinToString("\n") { encode(it) }

    fun decodeRows(text: String): List<List<String>> =
        if (text.isEmpty()) emptyList() else text.split('\n').map { decode(it) }

    private fun escape(value: String) = buildString {
        for (character in value) {
            when (character) {
                '\\' -> append("\\\\")
                SEPARATOR -> append("\\|")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                else -> append(character)
            }
        }
    }
}
