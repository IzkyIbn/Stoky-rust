package com.stoky.kyy.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class OnlineReceiptTest {
    @Test fun authenticatesBeforeSendingAndReusesSession() = runBlocking {
        val calls = mutableListOf<Triple<String, String?, String?>>()
        val session = OnlineReceiptSession { url, body, token ->
            calls.add(Triple(url, body, token))
            when {
                url.endsWith("/client-config") -> """{"projectId":"stoky-ff1be","firebaseApiKey":"test_public_key_1234567890"}"""
                url.contains("accounts:signUp") -> """{"idToken":"test-id","expiresIn":"3600"}"""
                url.endsWith("/analyze") -> """{"ok":true,"items":[{"name":"LCD","qty":1,"buy_price":100}]}"""
                else -> error("Unexpected request")
            }
        }
        session.read("data:image/png;base64,AAAA")
        session.read("data:image/png;base64,BBBB")
        assertEquals(4, calls.size)
        assertTrue(calls[1].first.startsWith("https://identitytoolkit.googleapis.com/"))
        assertEquals(null, calls[1].third)
        assertEquals("test-id", calls[2].third)
        assertTrue(calls[2].second!!.contains("AAAA"))
        assertEquals("test-id", calls[3].third)
    }

    @Test fun rejectsUnexpectedFirebaseProjectBeforeUpload() = runBlocking {
        var calls = 0
        val session = OnlineReceiptSession { _, _, _ ->
            calls++
            """{"projectId":"other","firebaseApiKey":"test_public_key_1234567890"}"""
        }
        assertFails { session.read("data:image/png;base64,AAAA") }
        assertEquals(1, calls)
    }

    @Test fun expiredSessionIsClearedWithoutResendingPhoto() = runBlocking {
        var signups = 0
        var uploads = 0
        val session = OnlineReceiptSession { url, _, _ ->
            when {
                url.endsWith("/client-config") -> """{"projectId":"stoky-ff1be","firebaseApiKey":"test_public_key_1234567890"}"""
                url.contains("accounts:signUp") -> { signups++; """{"idToken":"test-id","expiresIn":"3600"}""" }
                else -> { uploads++; throw OnlineHttpError(401) }
            }
        }
        assertFails { session.read("data:image/png;base64,AAAA") }
        assertEquals(1, uploads)
        assertFails { session.read("data:image/png;base64,AAAA") }
        assertEquals(2, uploads)
        assertEquals(2, signups)
    }

    @Test fun readsProviderResultForManualReview() {
        val result = decodeOnlineReceipt("""{"ok":true,"items":[{"name":"LCD A12","qty":2,"buy_price":10000,"line_total":20000}],"photos":[{"printedTotal":20000}],"warnings":["Periksa"]}""")
        assertEquals(2L, result.lines.single().qty)
        assertEquals(20000L, result.printedTotal)
        assertEquals(listOf("Periksa"), result.warnings)
    }

    @Test fun rejectsInvalidOrEmptyResults() {
        assertFails { decodeOnlineReceipt("""{"ok":false}""") }
        assertFails { decodeOnlineReceipt("""{"ok":true,"items":[]}""") }
        assertFails { decodeOnlineReceipt("""{"ok":true,"items":[{"name":"LCD","qty":-1,"buy_price":1}]}""") }
    }
}
