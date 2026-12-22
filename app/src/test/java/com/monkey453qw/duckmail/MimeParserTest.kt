package com.monkey453qw.duckmail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.util.Base64

class MimeParserTest {

    @Test
    fun parsesHeadersEncodedWordsAndAddresses() {
        val subject = "Vérification 482913"
        val encoded = "=?UTF-8?B?" +
            Base64.getEncoder().encodeToString(subject.toByteArray(Charsets.UTF_8)) + "?="
        val raw = (
            "From: \"Bank Alerts\" <alerts@bank.example>\r\n" +
                "To: user@example.com, second@example.com\r\n" +
                "Cc: other@example.com\r\n" +
                "Subject: $encoded\r\n" +
                "Date: Tue, 22 Dec 2026 10:30:00 +0000\r\n" +
                "Message-ID: <abc123@bank.example>\r\n" +
                "Delivered-To: alias@duck.com\r\n" +
                "Content-Type: text/plain; charset=UTF-8\r\n" +
                "\r\n" +
                "Your code is 482913\r\n"
            ).toByteArray(Charsets.UTF_8)

        val headers = MimeParser.parseHeadersOnly(raw)
        assertEquals(subject, MimeParser.decodeEncodedWords(headers.subject))
        assertEquals("Tue, 22 Dec 2026 10:30:00 +0000", headers.date)
        assertEquals("abc123@bank.example", headers.messageId.trim('<', '>'))
        assertEquals(
            listOf("user@example.com", "second@example.com"),
            MimeParser.extractEmails(headers.to),
        )
        assertEquals(
            setOf("user@example.com", "second@example.com", "other@example.com", "alias@duck.com"),
            MimeParser.allRecipientEmails(headers),
        )
        assertEquals("alias@duck.com", MimeParser.matchAlias(headers, listOf("alias@duck.com")))
        assertNull(MimeParser.matchAlias(headers, listOf("missing@duck.com")))
    }

    @Test
    fun decodesAdjacentAndQuotedPrintableEncodedWords() {
        assertEquals(
            "Code 482913",
            MimeParser.decodeEncodedWords("=?UTF-8?Q?Code_?= =?UTF-8?Q?482913?="),
        )
        assertEquals(
            "a b",
            MimeParser.decodeEncodedWords("=?UTF-8?Q?a=20b?="),
        )
    }

    @Test
    fun parsesMultipartAlternativeAndQuotedPrintableBody() {
        val raw = (
            "From: Bank <alerts@bank.example>\r\n" +
                "To: user@example.com\r\n" +
                "Subject: Your code\r\n" +
                "Date: Tue, 22 Dec 2026 10:30:00 +0000\r\n" +
                "Message-ID: <abc123@bank.example>\r\n" +
                "Content-Type: multipart/alternative; boundary=\"b1\"\r\n" +
                "\r\n" +
                "--b1\r\n" +
                "Content-Type: text/plain; charset=UTF-8\r\n" +
                "Content-Transfer-Encoding: quoted-printable\r\n" +
                "\r\n" +
                "Your code is=20=34=38=32=39=31=33\r\n" +
                "--b1\r\n" +
                "Content-Type: text/html; charset=UTF-8\r\n" +
                "\r\n" +
                "<html><body>Your code is <b>482913</b></body></html>\r\n" +
                "--b1--\r\n"
            ).toByteArray(Charsets.UTF_8)

        val parsed = MimeParser.parseMessage(raw)
        assertEquals("Your code", parsed.subject)
        assertEquals("Bank", parsed.fromName)
        assertEquals("alerts@bank.example", parsed.fromEmail)
        assertEquals("Your code is 482913", parsed.textPlain)
        assertTrue(parsed.textHtml!!.contains("<b>482913</b>"))
        assertEquals(Instant.parse("2026-12-22T10:30:00Z").toEpochMilli(), parsed.receivedAt)
        assertEquals("abc123@bank.example", parsed.messageId)
        assertTrue(parsed.attachments.isEmpty())
    }

    @Test
    fun parsesNestedMultipartAndAttachmentMetadata() {
        val raw = (
            "From: Bank <alerts@bank.example>\r\n" +
                "Subject: Statement\r\n" +
                "Message-ID: <stmt@bank.example>\r\n" +
                "Content-Type: multipart/mixed; boundary=\"m\"\r\n" +
                "\r\n" +
                "--m\r\n" +
                "Content-Type: multipart/alternative; boundary=\"a\"\r\n" +
                "\r\n" +
                "--a\r\n" +
                "Content-Type: text/plain; charset=UTF-8\r\n" +
                "\r\n" +
                "Plain body\r\n" +
                "--a\r\n" +
                "Content-Type: text/html; charset=UTF-8\r\n" +
                "\r\n" +
                "<b>Html body</b>\r\n" +
                "--a--\r\n" +
                "--m\r\n" +
                "Content-Type: application/pdf; name=\"report.pdf\"\r\n" +
                "Content-Disposition: attachment; filename=\"report.pdf\"\r\n" +
                "Content-Transfer-Encoding: base64\r\n" +
                "\r\n" +
                "aGVsbG8=\r\n" +
                "--m--\r\n"
            ).toByteArray(Charsets.UTF_8)

        val parsed = MimeParser.parseMessage(raw)
        assertEquals("Plain body", parsed.textPlain)
        assertTrue(parsed.textHtml!!.contains("Html body"))
        assertEquals(1, parsed.attachments.size)
        val a = parsed.attachments.first()
        assertEquals("2", a.partId)
        assertEquals("report.pdf", a.name)
        assertEquals("application/pdf", a.mime)
        assertEquals(5, a.sizeBytes)
    }

    @Test
    fun fallsBackToSimpleDatesAndHandlesBadInput() {
        assertTrue(MimeParser.parseDate("22 Dec 2026 10:30:00 +0000") > 0L)
        assertTrue(MimeParser.parseDate("2026-12-22T10:30:00Z") > 0L)
        assertEquals(0L, MimeParser.parseDate("not a date"))
        val empty = MimeParser.parseMessage("".toByteArray())
        assertEquals("(No subject)", empty.subject)
        assertNotNull(empty.attachments)
    }
}
