package com.music.bitchord.ui

import com.music.bitchord.data.apple.AppleRatingResponse
import com.music.bitchord.data.model.LikeStatus
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppleRatingTest {
    @Test
    fun `an addon that knows only the star is told apart from one that knows both`() {
        val json = Json { ignoreUnknownKeys = true }
        // An older one takes "-1" for a star: it must never be sent there.
        assertNull(json.decodeFromString(AppleRatingResponse.serializer(), """{"liked":true}""").disliked)
        assertEquals(false, json.decodeFromString(AppleRatingResponse.serializer(), """{"liked":true,"disliked":false}""").disliked)
    }

    @Test
    fun `what another device changed is shown, what only this phone knows stays`() {
        assertEquals(LikeStatus.LIKE, appleRatingShown(liked = true, disliked = false, before = null))
        assertEquals(LikeStatus.DISLIKE, appleRatingShown(liked = false, disliked = true, before = LikeStatus.LIKE))
        assertEquals(LikeStatus.INDIFFERENT, appleRatingShown(liked = false, disliked = false, before = LikeStatus.LIKE))
        assertNull(appleRatingShown(liked = false, disliked = false, before = null))
        assertNull(appleRatingShown(liked = false, disliked = null, before = LikeStatus.LIKE))
    }
}
