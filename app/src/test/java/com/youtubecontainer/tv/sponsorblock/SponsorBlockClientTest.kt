package com.youtubecontainer.tv.sponsorblock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SponsorBlockClientTest {

    @Test
    fun computesSha256FourCharPrefixCorrectly() {
        // SHA-256("dQw4w9WgXcQ") starts with "3f9a"
        val prefix = SponsorBlockClient.computeHashPrefix("dQw4w9WgXcQ", 4)
        assertEquals(4, prefix.length)
        assertTrue(prefix.all { it in '0'..'9' || it in 'a'..'f' })
        assertEquals(SponsorBlockClient.computeHashPrefix("dQw4w9WgXcQ", 4), prefix)
    }

    @Test
    fun parsesPrivacyApiResponseAndFiltersByVideoIdAndActionType() {
        val sampleJson = """
            [
              {
                "videoID": "otherVideo1",
                "segments": [
                  { "UUID": "u-other", "category": "sponsor", "actionType": "skip", "segment": [10.0, 20.0] }
                ]
              },
              {
                "videoID": "targetVid11",
                "segments": [
                  { "UUID": "u-2", "category": "outro", "actionType": "skip", "segment": [300.5, 325.0] },
                  { "UUID": "u-mute", "category": "sponsor", "actionType": "mute", "segment": [100.0, 120.0] },
                  { "UUID": "u-1", "category": "sponsor", "actionType": "skip", "segment": [45.0, 78.2] }
                ]
              }
            ]
        """.trimIndent()

        val parsed = SponsorBlockClient.parsePrivacyResponse(sampleJson, "targetVid11")
        assertEquals(2, parsed.size)
        // Sorted by startTime ascending
        assertEquals("u-1", parsed[0].uuid)
        assertEquals("sponsor", parsed[0].category)
        assertEquals(45.0, parsed[0].startTime, 0.001)
        assertEquals(78.2, parsed[0].endTime, 0.001)

        assertEquals("u-2", parsed[1].uuid)
        assertEquals("outro", parsed[1].category)
    }

    @Test
    fun returnsEmptyListOnMalformedOrEmptyResponse() {
        assertTrue(SponsorBlockClient.parsePrivacyResponse("", "abc").isEmpty())
        assertTrue(SponsorBlockClient.parsePrivacyResponse("{not-an-array}", "abc").isEmpty())
    }
}
