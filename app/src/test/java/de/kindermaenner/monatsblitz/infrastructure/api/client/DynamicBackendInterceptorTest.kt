package de.kindermaenner.monatsblitz.infrastructure.api.client

import android.util.Log
import de.kindermaenner.monatsblitz.infrastructure.api.MonatsblitzApi
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class DynamicBackendInterceptorTest {

    @Before
    fun setup() {
        mockkStatic(Log::class)
        every { Log.i(any(), any()) } returns 0
    }

    @Test
    fun `rewrites URL and adds api key header`() {
        val interceptor = DynamicBackendInterceptor(
            serverUrlProvider = { "https://sg-koenigslutter.de" },
            apiKeyProvider = { "secret-key-123" }
        )

        val request = Request.Builder()
            .url("https://dynamic.monatsblitz.invalid/wp-json/monatsblitz/v1/players")
            .build()

        val chain = mockk<Interceptor.Chain>()
        every { chain.request() } returns request
        every { chain.proceed(any()) } answers {
            val intercepted = arg<Request>(0)
            assertEquals("https://sg-koenigslutter.de/wp-json/monatsblitz/v1/players", intercepted.url.toString())
            assertEquals("secret-key-123", intercepted.header("X-MB-Key"))
            assertEquals(MonatsblitzApi.API_VERSION.toString(), intercepted.header("X-MB-Api-Version"))
            mockk<Response>()
        }

        interceptor.intercept(chain)
    }

    @Test
    fun `preserves query parameters during URL rewrite`() {
        val interceptor = DynamicBackendInterceptor(
            serverUrlProvider = { "https://sg-koenigslutter.de" },
            apiKeyProvider = { "secret-key-123" }
        )

        val request = Request.Builder()
            .url("https://dynamic.monatsblitz.invalid/wp-json/monatsblitz/v1/games/42?limit=10")
            .build()

        val chain = mockk<Interceptor.Chain>()
        every { chain.request() } returns request
        every { chain.proceed(any()) } answers {
            val intercepted = arg<Request>(0)
            assertEquals("https://sg-koenigslutter.de/wp-json/monatsblitz/v1/games/42?limit=10", intercepted.url.toString())
            mockk<Response>()
        }

        interceptor.intercept(chain)
    }

    @Test
    fun `leaves URL unchanged if serverUrlProvider is empty`() {
        val interceptor = DynamicBackendInterceptor(
            serverUrlProvider = { "" },
            apiKeyProvider = { "" }
        )

        val request = Request.Builder()
            .url("https://dynamic.monatsblitz.invalid/wp-json/monatsblitz/v1/players")
            .build()

        val chain = mockk<Interceptor.Chain>()
        every { chain.request() } returns request
        every { chain.proceed(any()) } answers {
            val intercepted = arg<Request>(0)
            assertEquals("https://dynamic.monatsblitz.invalid/wp-json/monatsblitz/v1/players", intercepted.url.toString())
            mockk<Response>()
        }

        interceptor.intercept(chain)
    }

    @Test
    fun `rewrites URL correctly when path does not have standard wp-json prefix`() {
        val interceptor = DynamicBackendInterceptor(
            serverUrlProvider = { "https://sg-koenigslutter.de" },
            apiKeyProvider = { "secret-key-123" }
        )

        val request = Request.Builder()
            .url("https://dynamic.monatsblitz.invalid/custom-endpoint/ping")
            .build()

        val chain = mockk<Interceptor.Chain>()
        every { chain.request() } returns request
        every { chain.proceed(any()) } answers {
            val intercepted = arg<Request>(0)
            assertEquals("https://sg-koenigslutter.de/wp-json/monatsblitz/v1/custom-endpoint/ping", intercepted.url.toString())
            mockk<Response>()
        }

        interceptor.intercept(chain)
    }

    @Test
    fun `leaves URL unchanged if serverUrlProvider returns malformed url`() {
        val interceptor = DynamicBackendInterceptor(
            serverUrlProvider = { "not a valid url at all" },
            apiKeyProvider = { "key-123" }
        )

        val request = Request.Builder()
            .url("https://dynamic.monatsblitz.invalid/wp-json/monatsblitz/v1/players")
            .build()

        val chain = mockk<Interceptor.Chain>()
        every { chain.request() } returns request
        every { chain.proceed(any()) } answers {
            val intercepted = arg<Request>(0)
            assertEquals("https://dynamic.monatsblitz.invalid/wp-json/monatsblitz/v1/players", intercepted.url.toString())
            assertEquals("key-123", intercepted.header("X-MB-Key"))
            mockk<Response>()
        }

        interceptor.intercept(chain)
    }

    @Test
    fun `blocks request in standalone offline mode without reading credentials or proceeding`() {
        var serverUrlRead = false
        var apiKeyRead = false
        val interceptor = DynamicBackendInterceptor(
            serverUrlProvider = {
                serverUrlRead = true
                "https://sg-koenigslutter.de"
            },
            apiKeyProvider = {
                apiKeyRead = true
                "secret-key-123"
            },
            isOfflineModeProvider = { true }
        )

        val request = Request.Builder()
            .url("https://dynamic.monatsblitz.invalid/wp-json/monatsblitz/v1/players")
            .build()

        val chain = mockk<Interceptor.Chain>()
        every { chain.request() } returns request

        var thrown: Throwable? = null
        try {
            interceptor.intercept(chain)
        } catch (e: StandaloneOfflineModeException) {
            thrown = e
        }

        org.junit.Assert.assertNotNull("Expected StandaloneOfflineModeException", thrown)
        org.junit.Assert.assertFalse("serverUrlProvider must not be called in offline mode", serverUrlRead)
        org.junit.Assert.assertFalse("apiKeyProvider must not be called in offline mode", apiKeyRead)
        io.mockk.verify(exactly = 0) { chain.proceed(any()) }
    }
}
