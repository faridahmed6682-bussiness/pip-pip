package com.example

import com.example.data.BrowserSettings
import com.example.data.SearchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchEngineTest {

    @Test
    fun supportedSearchEnginesMatchSpecificationAndDefaultIsGoogle() {
        assertEquals(
            listOf(SearchEngine.GOOGLE, SearchEngine.DUCKDUCKGO, SearchEngine.BING),
            SearchEngine.entries
        )
        assertEquals(SearchEngine.GOOGLE, BrowserSettings().searchEngine)
    }

    @Test
    fun queryUrlsUseSelectedEngineAndEncodeUtf8() {
        assertEquals(
            "https://www.google.com/search?q=pip+pip+browser",
            SearchEngine.GOOGLE.buildSearchUrl("  pip pip browser ")
        )
        assertEquals(
            "https://duckduckgo.com/?q=privacy+tips",
            SearchEngine.DUCKDUCKGO.buildSearchUrl("privacy tips")
        )
        assertEquals(
            "https://www.bing.com/search?q=android+kotlin",
            SearchEngine.BING.buildSearchUrl("android kotlin")
        )
        val bnUrl = SearchEngine.GOOGLE.buildSearchUrl("খবর")
        assertTrue(bnUrl.startsWith("https://www.google.com/search?q="))
        assertTrue(bnUrl.contains("%"))
    }
}
