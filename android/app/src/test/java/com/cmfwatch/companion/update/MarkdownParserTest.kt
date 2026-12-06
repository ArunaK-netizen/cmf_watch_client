package com.cmfwatch.companion.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {

    @Test
    fun parsesReleaseNotesHeadingsBulletsBoldCodeAndLinks() {
        val md = """
            ### What's Changed
            - **Google Drive Sync** now merges data instead of overwriting
            * Fixed `sleep` date in Today & Vitals
              - Indented bullet item
            1. First check
            ---
            > Important migration note with [release tag](https://github.com/ArunaK-netizen/cmf_watch_client/releases)
        """.trimIndent()

        val blocks = ReleaseMarkdown.parseBlocks(md)

        assertTrue(blocks[0] is ReleaseMarkdown.Block.Heading)
        val heading = blocks[0] as ReleaseMarkdown.Block.Heading
        assertEquals(3, heading.level)
        assertEquals(listOf(ReleaseMarkdown.Span.Plain("What's Changed")), heading.spans)

        val b1 = blocks[1] as ReleaseMarkdown.Block.Bullet
        assertEquals(0, b1.indent)
        assertEquals(ReleaseMarkdown.Span.Bold("Google Drive Sync"), b1.spans[0])

        val b2 = blocks[2] as ReleaseMarkdown.Block.Bullet
        assertTrue(b2.spans.contains(ReleaseMarkdown.Span.Code("sleep")))

        val b3 = blocks[3] as ReleaseMarkdown.Block.Bullet
        assertEquals(1, b3.indent)

        val num = blocks[4] as ReleaseMarkdown.Block.Numbered
        assertEquals("1.", num.number)

        assertTrue(blocks[5] is ReleaseMarkdown.Block.Divider)

        val quote = blocks[6] as ReleaseMarkdown.Block.Quote
        assertTrue(quote.spans.any { it is ReleaseMarkdown.Span.Link && it.label == "release tag" })
    }
}
