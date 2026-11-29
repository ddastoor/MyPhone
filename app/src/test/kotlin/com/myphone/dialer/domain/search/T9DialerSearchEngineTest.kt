package com.myphone.dialer.domain.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class T9DialerSearchEngineTest {

    private val sampleContacts = listOf(
        SearchableContact(id = 1L, displayName = "Mom", phoneNumbers = listOf("+14155550101"), isFavorite = true),
        SearchableContact(id = 2L, displayName = "José García", phoneNumbers = listOf("+14155550102")),
        SearchableContact(id = 3L, displayName = "Alice Smith", phoneNumbers = listOf("+18005559999")),
        SearchableContact(id = 4L, displayName = "Bob Jones", phoneNumbers = listOf("5550144")),
    )

    @Test
    fun `t9 digit search matches names, word starts, and diacritics`() {
        val momMatches = T9DialerSearchEngine.search("666", sampleContacts)
        assertEquals(1L, momMatches.first().contact.id)

        // José -> 5673
        val joseMatches = T9DialerSearchEngine.search("5673", sampleContacts)
        assertEquals(2L, joseMatches.first().contact.id)

        // Smith -> 76484 (second word start)
        val smithMatches = T9DialerSearchEngine.search("76484", sampleContacts)
        assertEquals(3L, smithMatches.first().contact.id)
    }

    @Test
    fun `t9 search matches phone number substrings and prioritizes exact over substring`() {
        val numMatches = T9DialerSearchEngine.search("5550144", sampleContacts)
        assertEquals(4L, numMatches.first().contact.id)

        val prefixMatches = T9DialerSearchEngine.search("800555", sampleContacts)
        assertTrue(prefixMatches.any { it.contact.id == 3L })
    }

    @Test
    fun `text search filters by name or digits`() {
        assertEquals(1, T9DialerSearchEngine.filterContactsByText("alice", sampleContacts).size)
        assertEquals(1, T9DialerSearchEngine.filterContactsByText("9999", sampleContacts).size)
        assertEquals(sampleContacts.size, T9DialerSearchEngine.filterContactsByText("  ", sampleContacts).size)
    }
}
