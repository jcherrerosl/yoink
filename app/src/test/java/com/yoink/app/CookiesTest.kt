package com.yoink.app

import org.junit.Assert.assertEquals
import org.junit.Test

class CookiesTest {
    @Test
    fun netscapeFileFromBrowserExtension() {
        val text = "# Netscape HTTP Cookie File\r\n# comentario\r\n\r\n" +
            ".youtube.com\tTRUE\t/\tTRUE\t1790000000\tSAPISID\tabc\r\n" +
            "#HttpOnly_.youtube.com\tTRUE\t/\tTRUE\t1790000000\tLOGIN_INFO\txyz\r\n"
        assertEquals(2, Cookies.cookieLines(text).size)
    }

    @Test
    fun otherFilesHaveNoCookies() {
        assertEquals(0, Cookies.cookieLines("Title,Artist,Duration,Link\nA,B,3:00,https://x").size)
        assertEquals(0, Cookies.cookieLines("""[{"name":"SAPISID","value":"abc"}]""").size)
    }
}
