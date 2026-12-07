package stopalarm.core

import kotlin.test.Test
import kotlin.test.assertEquals

class FieldCodecTest {
    @Test
    fun `given fields with separators and line breaks when encoded and decoded then they are unchanged`() {
        // given
        val fields = listOf("Trąbki | Wielkie", "back\\slash", "two\nlines", "", "end")

        // when
        val decoded = FieldCodec.decode(FieldCodec.encode(fields))

        // then
        assertEquals(fields, decoded)
    }

    @Test
    fun `given rows when encoded and decoded then rows are unchanged`() {
        // given
        val rows = listOf(listOf("a", "b|c"), listOf("d\ne", "f"))

        // when
        val decoded = FieldCodec.decodeRows(FieldCodec.encodeRows(rows))

        // then
        assertEquals(rows, decoded)
    }
}
