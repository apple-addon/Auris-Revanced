package com.decent.usbaudio

/**
 * Minimal control-transfer abstraction over a USB connection.
 *
 * Exists so the UAC2 clock / feature-unit logic is unit-testable on the JVM
 * with a fake port; the production adapter wraps
 * [android.hardware.usb.UsbDeviceConnection.controlTransfer] 1:1.
 */
fun interface ControlTransferPort {
    /**
     * @return number of bytes transferred, or a negative value on error —
     *         exactly what UsbDeviceConnection.controlTransfer returns.
     */
    fun controlTransfer(
        requestType: Int,
        request: Int,
        value: Int,
        index: Int,
        buffer: ByteArray,
        timeoutMs: Int,
    ): Int
}
