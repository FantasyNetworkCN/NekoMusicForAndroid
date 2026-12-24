package com.neko.music.ui.screens

import com.neko.music.data.model.LyricsPayload
import com.neko.music.data.model.RichLyricLine
import com.neko.music.data.model.RichLyricRuby
import com.neko.music.data.model.RichLyricWord
import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsPayloadParseTest {
    @Test
    fun usesRichWordTimestampsAndFallsBackToLrc() {
        val payload = LyricsPayload(
            lyrics = "[00:09.00]fallback",
            richLines = listOf(
                RichLyricLine(
                    startMs = 1_000,
                    endMs = 2_200,
                    text = "逐字",
                    translation = "word by word",
                    romanization = "chiku ji",
                    words = listOf(
                        RichLyricWord(1_000, 1_500, "逐"),
                        RichLyricWord(1_500, 2_200, "字"),
                    ),
                )
            ),
        )

        val parsed = parseLyricsPayload(payload)

        assertEquals(1, parsed.size)
        assertEquals(1f, parsed[0].time)
        assertEquals(2.2f, parsed[0].endTime!!)
        assertEquals(2, parsed[0].syllables.size)
        assertEquals(1.5f, parsed[0].syllables[1].time)
        assertEquals(1.5f, parsed[0].syllables[0].endTime)
        assertEquals(2.2f, parsed[0].syllables[1].endTime)
        assertEquals("word by word", parsed[0].translation)
        assertEquals("chiku ji", parsed[0].romanization)

        val fallback = parseLyricsPayload(LyricsPayload("[00:09.00]fallback"))
        assertEquals(1, fallback.size)
        assertEquals(9f, fallback[0].time)
    }

    @Test
    fun hidesNullLikeLyricFields() {
        val parsed = parseLyricsPayload(
            LyricsPayload(
                lyrics = "",
                richLines = listOf(
                    RichLyricLine(
                        startMs = 0,
                        endMs = 1_000,
                        text = "歌词",
                        translation = "null",
                        romanization = "null",
                    )
                ),
            )
        )

        assertEquals("", parsed.single().translation)
        assertEquals("", parsed.single().romanization)
    }

    @Test
    fun stripsParenthesesFromRichBackgroundVocalText() {
        val parsed = parseLyricsPayload(
            LyricsPayload(
                lyrics = "",
                richLines = listOf(
                    RichLyricLine(
                        startMs = 1_000,
                        endMs = 2_500,
                        text = "(背景和声)",
                        background = true,
                    )
                ),
            )
        )

        assertEquals("背景和声", parsed.single().text)
        assertEquals(true, parsed.single().background)
    }

    @Test
    fun preservesAmllBackgroundDuetAndWordMetadata() {
        val parsed = parseLyricsPayload(
            LyricsPayload(
                lyrics = "",
                richLines = listOf(
                    RichLyricLine(
                        startMs = 1_000,
                        endMs = 2_500,
                        text = "漢",
                        translation = "汉字",
                        romanization = "kanji",
                        background = true,
                        duet = true,
                        words = listOf(
                            RichLyricWord(
                                startMs = 1_000,
                                endMs = 2_500,
                                text = "漢",
                                romanization = "kan",
                                obscene = true,
                                ruby = listOf(
                                    RichLyricRuby(1_100, 1_600, "かん"),
                                ),
                            )
                        ),
                    )
                ),
            )
        )

        val line = parsed.single()
        assertEquals(true, line.background)
        assertEquals(true, line.duet)
        assertEquals("kanji", line.romanization)
        val word = line.syllables.single()
        assertEquals("kan", word.romanization)
        assertEquals(true, word.obscene)
        assertEquals(listOf("かん"), word.ruby.map { it.text })
    }

    @Test
    fun parsesLrcBackgroundOffsetMultipleTimesAndEnhancedWords() {
        val parsed = parseLrcLyrics(
            """
            [offset:500]
            [00:01.5](和声)
            {"harmony"}
            [00:03.00][00:05.00]重复
            [00:07.00]<00:07.00>逐<00:08.00>字<00:09.00>
            """.trimIndent()
        )

        assertEquals(4, parsed.size)
        assertEquals(2f, parsed[0].time, 0.0001f)
        assertEquals("和声", parsed[0].text)
        assertEquals("harmony", parsed[0].translation)
        assertEquals(true, parsed[0].background)
        assertEquals(listOf(3.5f, 5.5f), parsed.subList(1, 3).map { it.time })
        assertEquals(listOf("重复", "重复"), parsed.subList(1, 3).map { it.text })
        assertEquals("逐字", parsed[3].text)
        assertEquals(listOf(7f, 8f), parsed[3].syllables.map { it.time })
        assertEquals(listOf(8f, 9f), parsed[3].syllables.map { it.endTime })
    }

    @Test
    fun parsesBothQuotedAndPlainLrcTranslations() {
        val parsed = parseLrcLyrics(
            """
            [00:01.00]第一条
            {"quoted"}
            [00:02.00]第二条
            {直接翻译}
            """.trimIndent()
        )

        assertEquals(listOf("quoted", "直接翻译"), parsed.map { it.translation })
    }

    @Test
    fun shiftsEnhancedWordTimesForRepeatedLineTimestamps() {
        val parsed = parseLrcLyrics(
            "[00:03.00][00:05.00]<00:03.00>逐<00:03.50>字<00:04.00>",
        )

        assertEquals(listOf(3f, 5f), parsed.map { it.time })
        assertEquals(listOf(3f, 3.5f), parsed[0].syllables.map { it.time })
        assertEquals(listOf(5f, 5.5f), parsed[1].syllables.map { it.time })
        assertEquals(listOf(4f, 6f), parsed.map { it.syllables.last().endTime })
    }
}
