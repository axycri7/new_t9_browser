package com.t9mini.browser.web

import com.t9mini.browser.web.ExternalUriRouter.RouteAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalUriRouterTest {

    @Test
    fun extractsSchemesAndHostsCorrectly() {
        assertEquals("https", ExternalUriRouter.extractScheme("https://accounts.google.com/o/oauth2/auth"))
        assertEquals("com.googleusercontent.apps.12345", ExternalUriRouter.extractScheme("com.googleusercontent.apps.12345:/oauth2redirect?code=abc"))
        assertEquals("intent", ExternalUriRouter.extractScheme("intent://callback?code=1#Intent;scheme=myapp;end"))
        assertEquals("accounts.google.com", ExternalUriRouter.extractHost("https://user:pass@Accounts.Google.com:443/login?x=1"))
        assertEquals("localhost", ExternalUriRouter.extractHost("http://localhost:8080/cb"))
        assertNull(ExternalUriRouter.extractHost("mailto:test@example.com"))
    }

    @Test
    fun classifiesHttpNavigationAndRedirects() {
        assertEquals(
            RouteAction.LOAD_IN_WEBVIEW,
            ExternalUriRouter.classifyUri("https://example.com/page", isRedirect = false, isCustomTab = false, currentHost = "example.com")
        )
        assertEquals(
            RouteAction.TRY_NATIVE_APP_LINK_ELSE_WEBVIEW,
            ExternalUriRouter.classifyUri("https://app.example.com/oauth/cb?code=1", isRedirect = true, isCustomTab = false, currentHost = "auth.example.com")
        )
        assertEquals(
            RouteAction.TRY_NATIVE_APP_LINK_ELSE_WEBVIEW,
            ExternalUriRouter.classifyUri("https://app.example.com/done", isRedirect = false, isCustomTab = true, currentHost = "auth.example.com")
        )
        assertEquals(
            RouteAction.LOAD_IN_WEBVIEW,
            ExternalUriRouter.classifyUri("https://auth.example.com/step2", isRedirect = false, isCustomTab = true, currentHost = "auth.example.com")
        )
    }

    @Test
    fun classifiesCustomSchemesIntentAndBlockedSchemes() {
        assertEquals(
            RouteAction.LAUNCH_CUSTOM_SCHEME,
            ExternalUriRouter.classifyUri("com.googleusercontent.apps.12345:/oauth2redirect?code=xyz", isRedirect = true, isCustomTab = true, currentHost = "accounts.google.com")
        )
        assertEquals(
            RouteAction.LAUNCH_CUSTOM_SCHEME,
            ExternalUriRouter.classifyUri("discord://oauth/callback", isRedirect = false, isCustomTab = true, currentHost = "discord.com")
        )
        assertEquals(
            RouteAction.LAUNCH_INTENT_URI,
            ExternalUriRouter.classifyUri("intent://oauth?code=1#Intent;scheme=myapp;end", isRedirect = false, isCustomTab = false, currentHost = "auth.example.com")
        )
        assertEquals(
            RouteAction.LOAD_IN_WEBVIEW,
            ExternalUriRouter.classifyUri("blob:https://example.com/uuid-123", isRedirect = false, isCustomTab = false, currentHost = "example.com")
        )
        assertEquals(
            RouteAction.BLOCK,
            ExternalUriRouter.classifyUri("file:///etc/passwd", isRedirect = false, isCustomTab = false, currentHost = "example.com")
        )
        assertEquals(
            RouteAction.BLOCK,
            ExternalUriRouter.classifyUri("content://com.android.contacts/data", isRedirect = false, isCustomTab = false, currentHost = "example.com")
        )
        assertEquals(
            RouteAction.BLOCK,
            ExternalUriRouter.classifyUri("android-app://com.example.app", isRedirect = false, isCustomTab = false, currentHost = "example.com")
        )
    }

    @Test
    fun distinguishesUtilitySchemesFromOAuthCallbacks() {
        assertTrue(ExternalUriRouter.isUtilityScheme("tel"))
        assertTrue(ExternalUriRouter.isUtilityScheme("MAILTO"))
        assertTrue(ExternalUriRouter.isUtilityScheme("sms"))
        assertTrue(ExternalUriRouter.isUtilityScheme("geo"))
        assertTrue(ExternalUriRouter.isUtilityScheme("market"))
        assertFalse(ExternalUriRouter.isUtilityScheme("myapp"))
        assertFalse(ExternalUriRouter.isUtilityScheme("https"))
    }
}
