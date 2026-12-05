package com.subnexa.app.data.update

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateLogicTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `stable and beta version codes follow the documented formula`() {
        val stable = UpdateLogic.parseVersionName("1.2.0")!!
        assertEquals(10200, UpdateLogic.versionCode(stable))

        val beta = UpdateLogic.parseVersionName("v1.2.0-beta.3")!!
        assertEquals(3, beta.beta)
        assertEquals(1_020_003, UpdateLogic.versionCode(beta))
    }

    @Test
    fun `invalid version names are rejected`() {
        assertNull(UpdateLogic.parseVersionName("1.2"))
        assertNull(UpdateLogic.parseVersionName("release-1.2.0"))
        assertNull(UpdateLogic.parseVersionName("1.2.0-beta.x"))
    }

    @Test
    fun `newer ignores the skipped version code`() {
        assertTrue(UpdateLogic.isNewer(remote = 10201, installed = 10200, skipped = 0))
        assertFalse(UpdateLogic.isNewer(remote = 10200, installed = 10200, skipped = 0))
        assertFalse(UpdateLogic.isNewer(remote = 10201, installed = 10200, skipped = 10201))
    }

    @Test
    fun `minimum version comparison`() {
        assertTrue(UpdateLogic.isBelowMinimum(installed = 9999, minimum = 10000))
        assertFalse(UpdateLogic.isBelowMinimum(installed = 10000, minimum = 10000))
    }

    @Test
    fun `variant guard never falls back to another apk`() {
        val info = UpdateInfo(
            versionName = "1.2.0",
            versionCode = 10200,
            variants = mapOf(
                "standard" to VariantAsset("SubNexa-1.2.0-standard-arm64-v8a.apk", "abc", 10)
            )
        )
        assertEquals("abc", UpdateLogic.assetFor("standard", info)?.sha256)
        assertNull(UpdateLogic.assetFor("lite", info))
        assertEquals(
            "https://github.com/owner/repo/releases/download/v1.2.0/" +
                "SubNexa-1.2.0-standard-arm64-v8a.apk",
            UpdateLogic.downloadUrl("owner/repo", info, info.variants.getValue("standard"))
        )
    }

    @Test
    fun `update json parses variants notes and unknown fields`() {
        val raw = """
            {
              "versionName": "1.2.0-beta.2",
              "versionCode": 1020002,
              "minVersionCode": 10000,
              "notes": "Fixes and polish",
              "publishedAt": "2026-12-01T00:00:00Z",
              "variants": {
                "standard": {
                  "file": "SubNexa-1.2.0-beta.2-standard-arm64-v8a.apk",
                  "sha256": "deadbeef",
                  "size": 38000000
                }
              }
            }
        """.trimIndent()
        val info = json.decodeFromString<UpdateInfo>(raw)
        assertEquals("1.2.0-beta.2", info.versionName)
        assertEquals(1_020_002, info.versionCode)
        assertEquals("Fixes and polish", info.notes)
        assertEquals(38_000_000L, info.variants.getValue("standard").size)
    }
}
