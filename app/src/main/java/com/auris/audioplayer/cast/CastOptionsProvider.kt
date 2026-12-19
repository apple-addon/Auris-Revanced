package com.auris.audioplayer.cast

import android.content.Context
import com.google.android.gms.cast.framework.CastOptions
import com.google.android.gms.cast.framework.OptionsProvider
import com.google.android.gms.cast.framework.SessionProvider
import com.music.bitchord.playback.cast.CastOptionsProvider as BitChordCastOptionsProvider

/**
 * Shim for the vendor host's Cast provider name.
 *
 * The PAWS Chromecast output (output.cc) initializes the vendor Cast helper,
 * which loads the manifest's OPTIONS_PROVIDER_CLASS_NAME with the vendor host
 * classloader and casts it to com.auris.audioplayer.cast.CastOptionsProvider.
 * Declaring that name in the manifest therefore resolves to the vendor class
 * for the helper, and to this app-loader shim for the normal Cast SDK.
 */
class CastOptionsProvider : OptionsProvider {
    private val delegate = BitChordCastOptionsProvider()

    override fun getCastOptions(context: Context): CastOptions =
        delegate.getCastOptions(context)

    override fun getAdditionalSessionProviders(context: Context): List<SessionProvider>? =
        delegate.getAdditionalSessionProviders(context)
}
