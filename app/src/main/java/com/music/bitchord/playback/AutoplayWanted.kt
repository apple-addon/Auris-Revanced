package com.music.bitchord.playback

import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.perf.Marks

/**
 * Whether similar songs follow. `log.tag.AppixAlone` leaves them out on this phone alone, to see what a single song does
 * at its end or when it fails: the setting itself goes to the account's other devices.
 */
internal fun autoplayWanted(): Boolean = AppSettings.autoplay.value && !Marks.asked("AppixAlone")
