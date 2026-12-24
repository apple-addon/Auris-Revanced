package com.music.bitchord

/**
 * The app's window as Android knows it. All of it lives in [MainActivity]; only
 * the registered name is new, because `com.music.bitchord.MainActivity` is now
 * the home screen entry of the standard icon (see [com.music.bitchord.data.settings.AppIcon])
 * and is switched off while another icon is chosen. Intents inside the app
 * therefore name this class.
 */
class AppActivity : MainActivity()
