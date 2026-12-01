package com.okulyonetim.optikokuyucu.school

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PortalRetryPolicyTest {
    @Test
    fun `transient server errors are retried for GET and PATCH only`() {
        assertTrue(PortalRetryPolicy.shouldRetryHttp("GET", 503, attempt = 1))
        assertTrue(PortalRetryPolicy.shouldRetryHttp("PATCH", 429, attempt = 2))
        assertFalse(PortalRetryPolicy.shouldRetryHttp("POST", 503, attempt = 1))
    }

    @Test
    fun `client errors are never retried`() {
        assertFalse(PortalRetryPolicy.shouldRetryHttp("GET", 400, attempt = 1))
        assertFalse(PortalRetryPolicy.shouldRetryHttp("GET", 403, attempt = 1))
        assertFalse(PortalRetryPolicy.shouldRetryHttp("GET", 404, attempt = 1))
    }

    @Test
    fun `retries stop after the maximum number of attempts`() {
        assertTrue(PortalRetryPolicy.shouldRetryNetwork(attempt = 1))
        assertTrue(PortalRetryPolicy.shouldRetryNetwork(attempt = 2))
        assertFalse(PortalRetryPolicy.shouldRetryNetwork(attempt = PortalRetryPolicy.MAX_ATTEMPTS))
        assertFalse(PortalRetryPolicy.shouldRetryHttp("GET", 500, attempt = PortalRetryPolicy.MAX_ATTEMPTS))
    }

    @Test
    fun `delay grows with each attempt`() {
        assertEquals(600L, PortalRetryPolicy.delayMs(1))
        assertEquals(1200L, PortalRetryPolicy.delayMs(2))
    }
}
