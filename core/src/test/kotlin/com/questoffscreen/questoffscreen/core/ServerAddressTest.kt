package com.questoffscreen.questoffscreen.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** The refusal that [read] throws. */
private fun refusal(read: () -> Unit): ServerAddressRefusal =
    assertThrows(ServerAddressRefused::class.java, read).reason

class ServerOriginTest {
    @Test
    fun `addresses are reduced to their origin`() {
        mapOf(
            "https://questoffscreen.com" to "https://questoffscreen.com",
            "https://questoffscreen.com/" to "https://questoffscreen.com",
            "  HTTPS://QuestOffscreen.COM  " to "https://questoffscreen.com",
            "questoffscreen.com" to "https://questoffscreen.com",
            "staging.questoffscreen.com" to "https://staging.questoffscreen.com",
            "https://questoffscreen.com:443" to "https://questoffscreen.com",
            "http://localhost:80/" to "http://localhost",
            "http://localhost:3000" to "http://localhost:3000",
            "http://192.168.1.20:3000" to "http://192.168.1.20:3000",
            "http://[::1]:3000" to "http://[::1]:3000",
        ).forEach { (typed, origin) -> assertEquals(typed, origin, ServerOrigin.parse(typed).url) }
    }

    @Test
    fun `Production and This computer, typed, are those servers`() {
        assertEquals(ServerOrigin.PRODUCTION, ServerOrigin.parse("https://play.questoffscreen.com/"))
        assertEquals(ServerOrigin.THIS_COMPUTER, ServerOrigin.parse("http://localhost:3000"))
    }

    @Test
    fun `anything but an origin is refused`() {
        mapOf(
            "" to ServerAddressRefusal.NOT_AN_ADDRESS,
            "   " to ServerAddressRefusal.NOT_AN_ADDRESS,
            "https://" to ServerAddressRefusal.NOT_AN_ADDRESS,
            "not an address" to ServerAddressRefusal.NOT_AN_ADDRESS,
            "https://evil%2equestoffscreen.com" to ServerAddressRefusal.NOT_AN_ADDRESS,
            "https://.questoffscreen.com" to ServerAddressRefusal.NOT_AN_ADDRESS,
            "https://questoffscreen..com" to ServerAddressRefusal.NOT_AN_ADDRESS,
            "https://-x.questoffscreen.com" to ServerAddressRefusal.NOT_AN_ADDRESS,
            "https://questoffscreen.com:99999" to ServerAddressRefusal.NOT_AN_ADDRESS,
            "https://the_puzzlequest.com" to ServerAddressRefusal.NOT_AN_ADDRESS,
            "ftp://questoffscreen.com" to ServerAddressRefusal.NOT_A_WEB_ADDRESS,
            "javascript://questoffscreen.com" to ServerAddressRefusal.NOT_A_WEB_ADDRESS,
            "https://user@questoffscreen.com" to ServerAddressRefusal.HAS_USER_INFO,
            "https://user:secret@questoffscreen.com" to ServerAddressRefusal.HAS_USER_INFO,
            "https://questoffscreen.com@evil.example" to ServerAddressRefusal.HAS_USER_INFO,
            "https://questoffscreen.com/api/v1" to ServerAddressRefusal.NOT_JUST_THE_SERVER,
            "https://questoffscreen.com?x=1" to ServerAddressRefusal.NOT_JUST_THE_SERVER,
            "https://questoffscreen.com/#top" to ServerAddressRefusal.NOT_JUST_THE_SERVER,
        ).forEach { (typed, expected) -> assertEquals(typed, expected, refusal { ServerOrigin.parse(typed) }) }
    }

    @Test
    fun `it's named by its host, and its port if it has one`() {
        mapOf(
            "https://play.questoffscreen.com" to "play.questoffscreen.com",
            "https://staging.questoffscreen.com/" to "staging.questoffscreen.com",
            "http://localhost:3000" to "localhost:3000",
        ).forEach { (typed, name) -> assertEquals(typed, name, ServerOrigin.parse(typed).displayName) }
    }

    @Test
    fun `its privacy policy and support page are on its website`() {
        assertEquals("https://play.questoffscreen.com/policies/support.html", ServerOrigin.PRODUCTION.support)
        assertEquals("https://play.questoffscreen.com/policies/privacy.html", ServerOrigin.PRODUCTION.privacyPolicy)
        assertEquals(
            "http://localhost:3000/policies/privacy.html",
            ServerOrigin.parse("http://localhost:3000").privacyPolicy,
        )
        assertEquals(
            "https://staging.questoffscreen.com/policies/support.html",
            ServerOrigin.parse("https://staging.questoffscreen.com").support,
        )
    }

    @Test
    fun `its website is its origin`() {
        assertEquals("https://play.questoffscreen.com", ServerOrigin.PRODUCTION.website)
        assertEquals("https://play.questoffscreen.com", ServerOrigin.parse("play.questoffscreen.com").website)
        assertEquals("https://staging.questoffscreen.com", ServerOrigin.parse("staging.questoffscreen.com").website)
        assertEquals("http://localhost:3000", ServerOrigin.THIS_COMPUTER.website)
    }
}

class ServerAddressPolicyTest {
    @Test
    fun `release builds allow Quest Offscreen's own servers over HTTPS`() {
        listOf(
            "https://questoffscreen.com",
            "questoffscreen.com",
            "https://play.questoffscreen.com",
            "https://staging.questoffscreen.com",
            "https://a.b.questoffscreen.com",
            "https://QUESTOFFSCREEN.COM:443/",
        ).forEach { typed ->
            assertEquals(typed, "https", ServerAddressPolicy.QUEST_OFFSCREEN_DOMAIN.check(typed).scheme)
        }
        ServerAddressPolicy.QUEST_OFFSCREEN_DOMAIN.admit(ServerOrigin.PRODUCTION)
    }

    @Test
    fun `release builds refuse anything else`() {
        mapOf(
            "http://questoffscreen.com" to ServerAddressRefusal.NOT_SECURE,
            "http://staging.questoffscreen.com" to ServerAddressRefusal.NOT_SECURE,
            "https://questoffscreen.com:8443" to ServerAddressRefusal.HAS_PORT,
            "https://staging.questoffscreen.com:3000" to ServerAddressRefusal.HAS_PORT,
            "https://questoffscreen.com.evil.example" to ServerAddressRefusal.NOT_QUEST_OFFSCREEN_SERVER,
            "https://evilquestoffscreen.com" to ServerAddressRefusal.NOT_QUEST_OFFSCREEN_SERVER,
            "https://questoffscreen.co" to ServerAddressRefusal.NOT_QUEST_OFFSCREEN_SERVER,
            "https://questoffscreen.com." to ServerAddressRefusal.NOT_AN_ADDRESS,
            "https://example.com" to ServerAddressRefusal.NOT_QUEST_OFFSCREEN_SERVER,
            "https://localhost" to ServerAddressRefusal.NOT_QUEST_OFFSCREEN_SERVER,
            "http://localhost:3000" to ServerAddressRefusal.NOT_SECURE,
            "https://203.0.113.7" to ServerAddressRefusal.NOT_QUEST_OFFSCREEN_SERVER,
            "https://[2001:db8::1]" to ServerAddressRefusal.NOT_QUEST_OFFSCREEN_SERVER,
            "https://user@questoffscreen.com" to ServerAddressRefusal.HAS_USER_INFO,
            "https://questoffscreen.com?next=evil.example" to ServerAddressRefusal.NOT_JUST_THE_SERVER,
            "https://questoffscreen.com#evil.example" to ServerAddressRefusal.NOT_JUST_THE_SERVER,
        ).forEach { (typed, expected) ->
            assertEquals(typed, expected, refusal { ServerAddressPolicy.QUEST_OFFSCREEN_DOMAIN.check(typed) })
        }
    }

    @Test
    fun `debug builds allow any http or https server`() {
        listOf(
            "http://localhost:3000",
            "http://192.168.1.20:3000",
            "https://example.com",
            "http://questoffscreen.com",
            "https://questoffscreen.com:8443",
            "http://[::1]:3000",
        ).forEach { ServerAddressPolicy.ANY_ADDRESS.check(it) }
    }

    @Test
    fun `debug builds still refuse what isn't a server's address`() {
        mapOf(
            "ftp://example.com" to ServerAddressRefusal.NOT_A_WEB_ADDRESS,
            "http://user:pw@localhost:3000" to ServerAddressRefusal.HAS_USER_INFO,
            "http://localhost:3000/api" to ServerAddressRefusal.NOT_JUST_THE_SERVER,
            "" to ServerAddressRefusal.NOT_AN_ADDRESS,
        ).forEach { (typed, expected) ->
            assertEquals(typed, expected, refusal { ServerAddressPolicy.ANY_ADDRESS.check(typed) })
        }
    }

    @Test
    fun `both builds allow Production`() {
        ServerAddressPolicy.QUEST_OFFSCREEN_DOMAIN.admit(ServerOrigin.PRODUCTION)
        ServerAddressPolicy.ANY_ADDRESS.admit(ServerOrigin.PRODUCTION)
        assertEquals(
            ServerAddressRefusal.NOT_SECURE,
            refusal { ServerAddressPolicy.QUEST_OFFSCREEN_DOMAIN.admit(ServerOrigin.THIS_COMPUTER) },
        )
    }
}
