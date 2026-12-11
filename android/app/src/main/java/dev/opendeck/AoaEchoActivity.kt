package dev.opendeck

import android.app.Activity
import android.hardware.usb.UsbAccessory
import android.hardware.usb.UsbManager
import android.os.Bundle
import android.widget.TextView
import java.io.FileInputStream
import java.io.FileOutputStream

// Standalone Android Open Accessory test; the deck uses the WebSocket connection.
class AoaEchoActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val status = TextView(this).apply {
            text = "Waiting for USB echo data"
            textSize = 24f
            setPadding(24, 24, 24, 24)
        }
        setContentView(status)
        @Suppress("DEPRECATION")
        val accessory = intent.getParcelableExtra<UsbAccessory>(UsbManager.EXTRA_ACCESSORY)
        val manager = getSystemService(USB_SERVICE) as UsbManager
        val descriptor = accessory?.let { manager.openAccessory(it) }
        if (descriptor == null) {
            status.text = "Could not open USB accessory"
            return
        }
        // USB reads block, so run the echo loop away from the UI thread.
        Thread {
            try {
                descriptor.use {
                    val input = FileInputStream(it.fileDescriptor)
                    val output = FileOutputStream(it.fileDescriptor)
                    val buffer = ByteArray(16384)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (count == 0) continue
                        output.write(buffer, 0, count)
                        output.flush()
                        runOnUiThread { status.text = "Echoed $count bytes" }
                    }
                }
                runOnUiThread { status.text = "USB disconnected" }
            } catch (error: Exception) {
                runOnUiThread { status.text = "USB error: ${error.message}" }
            }
        }.start()
    }
}
