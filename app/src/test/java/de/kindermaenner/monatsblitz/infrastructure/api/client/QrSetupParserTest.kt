package de.kindermaenner.monatsblitz.infrastructure.api.client

import de.kindermaenner.monatsblitz.domain.model.ModePreselectionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class QrSetupParserTest {

    @Test
    fun `parses valid json setup payload`() {
        val json = """{"url":"https://sg-koenigslutter.de","key":"secret-key-123"}"""
        val config = QrSetupParser.parse(json)

        assertNotNull(config)
        assertEquals("https://sg-koenigslutter.de", config?.serverUrl)
        assertEquals("secret-key-123", config?.apiKey)
        assertNull(config?.modePreselectionType)
        assertNull(config?.fixedMode)
        assertNull(config?.rotationModes)
    }

    @Test
    fun `parses json setup payload with fixed mode preselection`() {
        val json = """{
            "url": "https://sg-koenigslutter.de",
            "key": "secret-key-123",
            "mode_type": "fixed",
            "fixed_mode": "3+2"
        }"""
        val config = QrSetupParser.parse(json)

        assertNotNull(config)
        assertEquals("https://sg-koenigslutter.de", config?.serverUrl)
        assertEquals("secret-key-123", config?.apiKey)
        assertEquals(ModePreselectionType.FIXED, config?.modePreselectionType)
        assertEquals("3+2", config?.fixedMode)
        assertNull(config?.rotationModes)
    }

    @Test
    fun `parses json setup payload with rotation mode preselection`() {
        val json = """{
            "url": "https://sg-koenigslutter.de",
            "key": "secret-key-123",
            "mode_type": "rotation",
            "rotation_modes": ["3+2", "5+0"]
        }"""
        val config = QrSetupParser.parse(json)

        assertNotNull(config)
        assertEquals("https://sg-koenigslutter.de", config?.serverUrl)
        assertEquals("secret-key-123", config?.apiKey)
        assertEquals(ModePreselectionType.ROTATION, config?.modePreselectionType)
        assertEquals(listOf("3+2", "5+0"), config?.rotationModes)
        assertNull(config?.fixedMode)
    }

    @Test
    fun `parses uri setup payload with mode preselection`() {
        val uri = "monatsblitz://setup?url=https%3A%2F%2Fsg-koenigslutter.de&key=secret-key-123&mode_type=rotation&rotation_modes=3%2B2%2C5%2B0"
        val config = QrSetupParser.parse(uri)

        assertNotNull(config)
        assertEquals("https://sg-koenigslutter.de", config?.serverUrl)
        assertEquals("secret-key-123", config?.apiKey)
        assertEquals(ModePreselectionType.ROTATION, config?.modePreselectionType)
        assertEquals(listOf("3+2", "5+0"), config?.rotationModes)
    }

    @Test
    fun `parses valid json with whitespace and extra fields`() {
        val json = """
            {
               "url": "  https://mein-schachverein.de/  ",
               "key": "  abc-xyz-789  ",
               "version": 1
            }
        """.trimIndent()
        val config = QrSetupParser.parse(json)

        assertNotNull(config)
        assertEquals("https://mein-schachverein.de/", config?.serverUrl)
        assertEquals("abc-xyz-789", config?.apiKey)
    }

    @Test
    fun `parses valid uri setup payload`() {
        val uri = "monatsblitz://setup?url=https%3A%2F%2Fsg-koenigslutter.de&key=secret-key-123"
        val config = QrSetupParser.parse(uri)

        assertNotNull(config)
        assertEquals("https://sg-koenigslutter.de", config?.serverUrl)
        assertEquals("secret-key-123", config?.apiKey)
    }

    @Test
    fun `normalizes blank optional json fields and none mode`() {
        val json = """{"url":"https://example.com","key":"secret","mode_type":"none","fixed_mode":"  ","rotation_modes":[" ",""]}"""

        val config = QrSetupParser.parse(json)

        assertNotNull(config)
        assertEquals(ModePreselectionType.NONE, config?.modePreselectionType)
        assertNull(config?.fixedMode)
        assertNull(config?.rotationModes)
    }

    @Test
    fun `returns null for malformed json and malformed encoded uri`() {
        assertNull(QrSetupParser.parse("""{"url":42,"key":"secret"}"""))
        assertNull(QrSetupParser.parse("monatsblitz://setup?url=%ZZ&key=secret"))
    }

    @Test
    fun `ignores unknown uri mode type and empty rotation entries`() {
        val uri = "monatsblitz://setup?url=https%3A%2F%2Fexample.com&key=secret&mode_type=unexpected&rotation_modes=%20%2C%20"

        val config = QrSetupParser.parse(uri)

        assertNotNull(config)
        assertNull(config?.modePreselectionType)
        assertNull(config?.rotationModes)
    }

    @Test
    fun `returns null for empty or blank input`() {
        assertNull(QrSetupParser.parse(""))
        assertNull(QrSetupParser.parse("   "))
    }

    @Test
    fun `returns null for json with missing key or url`() {
        assertNull(QrSetupParser.parse("""{"url":"https://example.com"}"""))
        assertNull(QrSetupParser.parse("""{"key":"secret"}"""))
        assertNull(QrSetupParser.parse("""{"url":"","key":""}"""))
    }

    @Test
    fun `returns null for uri with missing parameters`() {
        assertNull(QrSetupParser.parse("monatsblitz://setup?url=https%3A%2F%2Fexample.com"))
        assertNull(QrSetupParser.parse("monatsblitz://setup?key=secret"))
        assertNull(QrSetupParser.parse("monatsblitz://setup"))
    }

    @Test
    fun `returns null for non-setup random text`() {
        assertNull(QrSetupParser.parse("Hello World"))
        assertNull(QrSetupParser.parse("WIFI:S:MyNetwork;T:WPA;P:MyPassword;;"))
    }

    @Test
    fun `parses uri setup payload with fixed mode and valueless parameter`() {
        val uri = "monatsblitz://setup?url=https%3A%2F%2Fexample.com&key=secret&mode_type=fixed&fixed_mode=3%2B2&debug"
        val config = QrSetupParser.parse(uri)

        assertNotNull(config)
        assertEquals("https://example.com", config?.serverUrl)
        assertEquals("secret", config?.apiKey)
        assertEquals(ModePreselectionType.FIXED, config?.modePreselectionType)
        assertEquals("3+2", config?.fixedMode)
        assertNull(config?.rotationModes)
    }

    @Test
    fun `parses json setup payload with explicitly null optional fields`() {
        val json = """{"url":"https://example.com","key":"secret","mode_type":null,"fixed_mode":null,"rotation_modes":null}"""
        val config = QrSetupParser.parse(json)

        assertNotNull(config)
        assertEquals("https://example.com", config?.serverUrl)
        assertEquals("secret", config?.apiKey)
        assertNull(config?.modePreselectionType)
        assertNull(config?.fixedMode)
        assertNull(config?.rotationModes)
    }

    @Test
    fun `parses case-insensitive mode types and filters blank entries in json rotation modes`() {
        val json = """{
            "url": "https://example.com",
            "key": "secret",
            "mode_type": "  RoTaTiOn  ",
            "fixed_mode": "  5+0  ",
            "rotation_modes": [" 3+2 ", "", "  ", "5+0"]
        }"""
        val config = QrSetupParser.parse(json)

        assertNotNull(config)
        assertEquals(ModePreselectionType.ROTATION, config?.modePreselectionType)
        assertEquals("5+0", config?.fixedMode)
        assertEquals(listOf("3+2", "5+0"), config?.rotationModes)
    }

    @Test
    fun `returns null for unmatched braces and blank uri credentials`() {
        assertNull(QrSetupParser.parse("""{"url":"https://example.com","key":"secret""""))
        assertNull(QrSetupParser.parse("""url":"https://example.com","key":"secret"}"""))
        assertNull(QrSetupParser.parse("monatsblitz://setup?url=%20%20&key=secret"))
        assertNull(QrSetupParser.parse("monatsblitz://setup?url=https%3A%2F%2Fexample.com&key=%20"))
    }

    @Test
    fun `parses uri with none mode, blank fixed mode, and mixed rotation modes`() {
        val uri = "monatsblitz://setup?url=https%3A%2F%2Fexample.com&key=secret&mode_type=NONE&fixed_mode=%20%20&rotation_modes=3%2B2%2C%20%2C5%2B0"
        val config = QrSetupParser.parse(uri)

        assertNotNull(config)
        assertEquals(ModePreselectionType.NONE, config?.modePreselectionType)
        assertNull(config?.fixedMode)
        assertEquals(listOf("3+2", "5+0"), config?.rotationModes)
    }
}
