package com.friday.pos

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.graphics.*
import java.io.OutputStream
import java.util.UUID

/**
 * Initial Bluetooth Classic transport scaffold.
 * The LNX3-0 pairing/transport mode must be verified against the actual printer firmware.
 * This does not claim BLE or SPP compatibility until a real print test succeeds.
 */
class FridayPrinter {
    private var socket: BluetoothSocket? = null
    private val sppUuid: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    fun pairedDevices(): List<BluetoothDevice> =
        BluetoothAdapter.getDefaultAdapter()?.bondedDevices?.toList().orEmpty()

    fun connect(device: BluetoothDevice) {
        val s = device.createRfcommSocketToServiceRecord(sppUuid)
        s.connect()
        socket = s
    }

    fun disconnect() {
        runCatching { socket?.close() }
        socket = null
    }

    fun isConnected() = socket?.isConnected == true

    fun printArabicReceipt(lines: List<String>, paperWidthMm: Int = 80) {
        val output: OutputStream = socket?.outputStream
            ?: error("الطابعة غير متصلة")
        val widthDots = if (paperWidthMm <= 58) 384 else 576
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 28f
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            textAlign = Paint.Align.RIGHT
        }
        val lineHeight = 42
        val bitmap = Bitmap.createBitmap(widthDots, maxOf(120, lines.size * lineHeight + 30), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        lines.forEachIndexed { index, line ->
            canvas.drawText(line, widthDots - 12f, 38f + index * lineHeight, paint)
        }
        val bytesPerRow = widthDots / 8
        val raster = ByteArray(bytesPerRow * bitmap.height)
        for (y in 0 until bitmap.height) {
            for (x in 0 until widthDots) {
                if (Color.red(bitmap.getPixel(x, y)) < 128) {
                    val index = y * bytesPerRow + x / 8
                    raster[index] = (raster[index].toInt() or (0x80 shr (x % 8))).toByte()
                }
            }
        }
        // ESC/POS GS v 0 raster bit image command
        output.write(byteArrayOf(0x1B, 0x40))
        output.write(byteArrayOf(0x1D, 0x76, 0x30, 0x00,
            (bytesPerRow and 0xFF).toByte(), ((bytesPerRow shr 8) and 0xFF).toByte(),
            (bitmap.height and 0xFF).toByte(), ((bitmap.height shr 8) and 0xFF).toByte()))
        output.write(raster)
        output.write(byteArrayOf(0x0A, 0x0A, 0x0A))
        output.flush()
        bitmap.recycle()
    }
}
