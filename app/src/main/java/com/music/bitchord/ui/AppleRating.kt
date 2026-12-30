package com.music.bitchord.ui

import com.music.bitchord.data.model.LikeStatus

/**
 * What the star and "Suggest less" show after Apple's answer about a song, or null to leave them.
 *
 * "Neither" only takes back what stood there: a star kept on this phone alone is not Apple's to remove, and an older addon
 * that says nothing about "suggest less" is not asked about it.
 */
internal fun appleRatingShown(liked: Boolean, disliked: Boolean?, before: LikeStatus?): LikeStatus? = when {
    liked -> LikeStatus.LIKE
    disliked == true -> LikeStatus.DISLIKE
    before == null || disliked == null -> null
    else -> LikeStatus.INDIFFERENT
}
