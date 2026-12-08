package com.music.bitchord

import coil3.map.Mapper
import coil3.request.Options

/**
 * Apple's artist-circle artwork (`…/600x600ac.jpg`) is the album cover drawn
 * small on a blurred dark plate: Apple uses it for an artist with no photo of
 * their own. In a round or square thumbnail it reads as a picture that does
 * not fit its box. `cc` is the same cover centre-cropped to fill the square,
 * so every artwork Coil loads is asked for that instead.
 */
internal class AppleArtworkMapper : Mapper<String, String> {
    override fun map(data: String, options: Options): String? =
        if (data.contains("mzstatic.com") && APPLE_ARTIST_CIRCLE.containsMatchIn(data)) {
            APPLE_ARTIST_CIRCLE.replace(data, "$1cc.$2")
        } else {
            null
        }

    private companion object {
        val APPLE_ARTIST_CIRCLE = Regex("""(/\d+x\d+)ac\.(jpg|png|webp)(?=$|\?)""")
    }
}
