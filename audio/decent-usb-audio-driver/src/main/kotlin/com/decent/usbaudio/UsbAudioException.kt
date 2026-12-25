package com.decent.usbaudio

/**
 * Exceptions thrown by the USB audio driver.
 */
sealed class UsbAudioException(message: String, cause: Throwable? = null) : Exception(message, cause) {
}
