package de.kindermaenner.monatsblitz.infrastructure.diagnostics

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLogCollectorTest {

    @Test
    fun redactSensitiveData_masksApiKeysAndHeaders() {
        val raw = """
            I/ApiKeyInterceptor: X-MB-Key: super-secret-key-123
            I/Maintenance: X-MB-Maintenance-Key: admin-secret-456
            I/Http: Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.payload.sig
            I/Qr: api_key=myKey789&server=https://example.com
            I/Normal: Turnier erfolgreich synchronisiert
        """.trimIndent()

        val sanitized = AppLogCollector.redactSensitiveData(raw)

        assertFalse(sanitized.contains("super-secret-key-123"))
        assertFalse(sanitized.contains("admin-secret-456"))
        assertFalse(sanitized.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertFalse(sanitized.contains("myKey789"))
        assertTrue(sanitized.contains("X-MB-Key: [REDACTED]"))
        assertTrue(sanitized.contains("X-MB-Maintenance-Key: [REDACTED]"))
        assertTrue(sanitized.contains("Authorization: [REDACTED]"))
        assertTrue(sanitized.contains("api_key=[REDACTED]"))
        assertTrue(sanitized.contains("Turnier erfolgreich synchronisiert"))
    }
}
