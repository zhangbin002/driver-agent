package io.github.zhangbin002.driveragent.adapter.cloud

import io.github.zhangbin002.driveragent.ports.model.ModelErrorKind
import io.github.zhangbin002.driveragent.ports.model.ModelException
import java.io.Reader

/** Bounds lines before the decoder buffers them and accepts LF, CRLF, and lone CR. */
internal class SseLineReader(private val reader: Reader) {
    private var skipLineFeed = false

    fun readLine(): String? {
        val line = StringBuilder()
        while (true) {
            val character = reader.read()
            if (character == -1) return if (line.isEmpty()) null else line.toString()
            if (consumeLineFeed(character)) continue
            if (character == '\r'.code || character == '\n'.code) {
                skipLineFeed = character == '\r'.code
                return line.toString()
            }
            if (line.length == MAX_LINE_CHARS) throw ModelException(ModelErrorKind.PROTOCOL)
            line.append(character.toChar())
        }
    }

    private fun consumeLineFeed(character: Int): Boolean {
        val skip = skipLineFeed && character == '\n'.code
        skipLineFeed = false
        return skip
    }

    private companion object {
        const val MAX_LINE_CHARS = 1_048_576
    }
}
