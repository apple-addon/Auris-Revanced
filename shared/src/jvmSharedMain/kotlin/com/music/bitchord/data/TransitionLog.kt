package com.music.bitchord.data

/**
 * What the screen did and why, in order: which page or panel opened, and when
 * its picture, its clip and its colour arrived and from where. A recording
 * shows that something is wrong; these lines say what caused it.
 *
 * Nobody listens in normal use, and a note is then one read of [sink]: its
 * text is never even put together. See the phone's
 * [com.music.bitchord.perf.TransitionTrace] for how it is turned on.
 */
object TransitionLog {
    fun interface Sink {
        /** One line; [opens] when it is the start of a movement, whose frames are then timed. */
        fun line(text: String, opens: Boolean)
    }

    @Volatile
    var sink: Sink? = null

    inline fun note(text: () -> String) {
        sink?.line(text(), false)
    }

    inline fun open(text: () -> String) {
        sink?.line(text(), true)
    }

    fun hex(argb: Int): String = "#" + (argb and 0xFFFFFF).toString(16).padStart(6, '0')
}
