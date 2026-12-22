package com.monkey453qw.duckmail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ImapProtocolTest {

    @Test
    fun quotesAndRejectsUnsafeFields() {
        assertEquals("\"simple\"", ImapProtocol.quote("simple"))
        assertEquals("\"a\\\"b\\\\c\"", ImapProtocol.quote("a\"b\\c"))
        assertThrows(ImapException::class.java) { ImapProtocol.quote("a\r\nLOGOUT") }
        assertThrows(ImapException::class.java) { ImapProtocol.quote("a\u0000b") }
        assertThrows(ImapException::class.java) {
            ImapClient(
                ImapConfig("imap.example.com", 993, "TLS", "user\r\nLOGOUT", "pass"),
            ).connectAndLogin()
        }
        assertThrows(ImapException::class.java) {
            ImapClient(ImapConfig("bad host", 993, "TLS", "user", "pass")).connectAndLogin()
        }
    }

    @Test
    fun parsesSearchResultsWithoutDuplicates() {
        val uids = ImapProtocol.parseSearchUids(
            listOf(
                "* OK [UIDVALIDITY 7] UIDs valid",
                "* SEARCH 1 2 5",
                "* search 5 9 12",
                "A1 OK SEARCH completed",
            ),
        )
        assertEquals(listOf(1L, 2L, 5L, 9L, 12L), uids)
        assertTrue(ImapProtocol.parseSearchUids(listOf("A1 OK SEARCH completed")).isEmpty())
    }

    @Test
    fun parsesFolderInfo() {
        val info = ImapProtocol.parseFolderInfo(
            listOf(
                "* 42 EXISTS",
                "* OK [UIDVALIDITY 123456] UIDs valid",
                "* OK [UIDNEXT 999] Predicted next UID",
            ),
        )
        assertEquals(123456L, info.uidValidity)
        assertEquals(999L, info.uidNext)
        assertEquals(42, info.exists)
        assertEquals(FolderInfo(0L, 0L, 0), ImapProtocol.parseFolderInfo(emptyList()))
    }

    @Test
    fun parsesFetchLiteralsByUid() {
        val marker = ImapProtocol.marker(0)
        val lines = listOf(
            "* 1 FETCH (UID 77 BODY[HEADER.FIELDS (FROM SUBJECT)] {21}$marker)",
            "A1 OK FETCH completed",
        )
        val literal = "From: a@example.com".toByteArray()
        val parsed = ImapProtocol.parseFetchLiterals(lines, listOf(literal))
        assertEquals(1, parsed.size)
        assertTrue(parsed[77]!!.contentEquals(literal))
        assertTrue(ImapProtocol.parseFetchLiterals(emptyList(), emptyList()).isEmpty())
    }

    @Test
    fun formatsImapSearchDates() {
        assertEquals("22-Dec-2026", ImapProtocol.dateForSearch(LocalDate.of(2026, 12, 22)))
    }
}
