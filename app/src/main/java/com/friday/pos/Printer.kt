package com.friday.pos

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.graphics.*
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import java.io.OutputStream
import java.util.Locale
import java.util.UUID

data class ReceiptItem(
    val name: String,
    val sku: String,
    val qty: Int,
    val unit: String = "Carton",
    val unitPrice: Double,
    val lineTotal: Double,
    val discount: Double = 0.0
)

data class RepInfo(
    val code: String = "0063300018",
    val name: String = "محمد شلبي ابراهيم عبدالغفار",
    val phone: String = "01063610831"
)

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

    private fun fmt(v: Double): String = String.format(Locale.US, "%.2f", v)

    fun printDeliveryNote(
        date: String,
        customer: String,
        addressOrPhone: String,
        items: List<ReceiptItem>,
        total: Double,
        totalDiscount: Double = 0.0,
        rep: RepInfo = RepInfo(),
        paperWidthMm: Int = 80
    ) {
        val widthDots = if (paperWidthMm <= 58) 384 else 576
        val margin = 12f
        val rightX = widthDots - margin
        val leftX = margin

        val col1Width = 205
        val col2CenterX = 305f
        val col3CenterX = 195f

        val boldCenter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val normalRight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            textAlign = Paint.Align.RIGHT
        }
        val boldRight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        val normalCenter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
        }
        val normalLeft = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            textAlign = Paint.Align.LEFT
        }
        val boldLeft = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            textAlign = Paint.Align.LEFT
        }
        val itemNamePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 23f
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        }
        val ackPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 22f
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        }
        val dashedLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            strokeWidth = 2f
            style = Paint.Style.STROKE
            pathEffect = DashPathEffect(floatArrayOf(8f, 6f), 0f)
        }

        val itemLayouts = items.map { item ->
            StaticLayout.Builder.obtain(item.name, 0, item.name.length, itemNamePaint, col1Width)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_RTL)
                .build()
        }

        val ackText = "أستلمت انا الموقع أدناه البضاعة المبينة بعاليه بعد المعاينة"
        val ackLayout = StaticLayout.Builder.obtain(ackText, 0, ackText.length, ackPaint, widthDots - 32)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_RTL)
            .build()

        val itemsHeight = itemLayouts.sumOf { maxOf(34, it.height) + 46 }
        val totalHeight = 360 + itemsHeight + 420 + ackLayout.height

        val bitmap = Bitmap.createBitmap(widthDots, totalHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        var y = 38f

        // Title
        boldCenter.textSize = 30f
        canvas.drawText("اذن تسليم بضاعة", widthDots / 2f, y, boldCenter)

        // Metadata
        y += 52f
        normalRight.textSize = 23f
        normalCenter.textSize = 23f
        canvas.drawText("تاريخ الاصدار :", rightX, y, normalRight)
        canvas.drawText(date, 240f, y, normalCenter)

        y += 42f
        canvas.drawText("اسم العميل :", rightX, y, normalRight)
        canvas.drawText(customer.ifBlank { "-" }, rightX - 150f, y, normalRight)

        if (addressOrPhone.isNotBlank()) {
            y += 34f
            canvas.drawText("العنوان :", rightX, y, normalRight)
            canvas.drawText(addressOrPhone, rightX - 115f, y, normalRight)
        }

        y += 34f
        canvas.drawText("كود المندوب :", rightX, y, normalRight)
        canvas.drawText(rep.code, rightX - 155f, y, normalRight)

        y += 34f
        canvas.drawText("أسم المندوب :", rightX, y, normalRight)
        canvas.drawText(rep.name, rightX - 155f, y, normalRight)

        y += 34f
        canvas.drawText("رقم هاتف المندوب :", rightX, y, normalRight)
        canvas.drawText(rep.phone, rightX - 205f, y, normalRight)

        y += 18f
        canvas.drawLine(leftX, y, rightX, y, dashedLine)

        // Table Header
        boldRight.textSize = 22f
        boldCenter.textSize = 22f
        boldLeft.textSize = 22f

        y += 30f
        canvas.drawText("الصنف", rightX, y, boldRight)
        canvas.drawText("الكمية", col2CenterX, y, boldCenter)
        canvas.drawText("سعر وحدة", col3CenterX, y, boldCenter)
        canvas.drawText("إجمالي", leftX, y, boldLeft)

        y += 28f
        canvas.drawText("رقم الصنف", rightX, y, boldRight)
        canvas.drawText("وحدة", col2CenterX, y, boldCenter)
        canvas.drawText("الإجمالي", col3CenterX, y, boldCenter)
        canvas.drawText("الخصم", leftX, y, boldLeft)

        y += 14f
        canvas.drawLine(leftX, y, rightX, y, dashedLine)

        // Items
        items.forEachIndexed { idx, item ->
            val layout = itemLayouts[idx]
            val rowTop = y + 8f

            canvas.save()
            canvas.translate(rightX - col1Width, rowTop)
            layout.draw(canvas)
            canvas.restore()

            val firstLineY = rowTop + 24f
            normalCenter.textSize = 22f
            normalLeft.textSize = 22f
            canvas.drawText(fmt(item.qty.toDouble()), col2CenterX, firstLineY, normalCenter)
            canvas.drawText(fmt(item.unitPrice), col3CenterX, firstLineY, normalCenter)
            canvas.drawText(fmt(item.discount), leftX, firstLineY, normalLeft)

            val secondLineY = rowTop + maxOf(32, layout.height) + 24f
            normalRight.textSize = 21f
            canvas.drawText(item.sku.ifBlank { "-" }, rightX, secondLineY, normalRight)
            canvas.drawText(item.unit, col2CenterX, secondLineY, normalCenter)
            canvas.drawText(fmt(item.lineTotal), col3CenterX, secondLineY, normalCenter)
            canvas.drawText(fmt(item.discount), leftX, secondLineY, normalLeft)

            y = secondLineY + 14f
            canvas.drawLine(leftX, y, rightX, y, dashedLine)
        }

        // Cartons count
        val totalQty = items.sumOf { it.qty }
        y += 32f
        boldRight.textSize = 23f
        boldCenter.textSize = 23f
        canvas.drawText("عدد الكراتين :", rightX, y, boldRight)
        canvas.drawText("$totalQty", col2CenterX, y, boldCenter)

        y += 16f
        canvas.drawLine(leftX, y, rightX, y, dashedLine)

        // Summary
        y += 32f
        boldRight.textSize = 24f
        canvas.drawText("ملخص الفاتورة", rightX, y, boldRight)

        y += 14f
        canvas.drawLine(leftX, y, rightX, y, dashedLine)

        val netTotal = total - totalDiscount
        val summaryRows = listOf(
            "الإجمالي:" to fmt(total),
            "إجمالي الخصومات :" to fmt(totalDiscount),
            "بيان سداد" to "",
            "نقدي" to fmt(netTotal),
            "مردودات" to "0.00",
            "اشعارات خصم" to "0.00",
            "أجمالي المستحق :" to fmt(netTotal)
        )

        normalRight.textSize = 22f
        normalLeft.textSize = 22f
        boldRight.textSize = 23f
        boldLeft.textSize = 23f

        summaryRows.forEachIndexed { idx, (label, value) ->
            y += 32f
            val isLast = idx == summaryRows.lastIndex
            canvas.drawText(label, rightX, y, if (isLast) boldRight else normalRight)
            if (value.isNotEmpty()) {
                canvas.drawText(value, leftX + 40f, y, if (isLast) boldLeft else normalLeft)
            }
        }

        y += 18f
        canvas.drawLine(leftX, y, rightX, y, dashedLine)

        // Acknowledgment
        y += 10f
        canvas.save()
        canvas.translate(16f, y)
        ackLayout.draw(canvas)
        canvas.restore()

        y += ackLayout.height + 36f
        normalRight.textSize = 23f
        canvas.drawText("توقيع العميل : .................", rightX, y, normalRight)

        sendBitmapToPrinter(bitmap)
    }

    fun printArabicReceipt(lines: List<String>, paperWidthMm: Int = 80) {
        val widthDots = if (paperWidthMm <= 58) 384 else 576
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 28f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val lineHeight = 42
        val bitmap = Bitmap.createBitmap(widthDots, maxOf(120, lines.size * lineHeight + 30), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        lines.forEachIndexed { index, line ->
            canvas.drawText(line, widthDots / 2f, 38f + index * lineHeight, paint)
        }
        sendBitmapToPrinter(bitmap)
    }

    private fun sendBitmapToPrinter(bitmap: Bitmap) {
        val output: OutputStream = socket?.outputStream
            ?: error("الطابعة غير متصلة")
        val widthDots = bitmap.width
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
        output.write(byteArrayOf(0x1B, 0x40))
        output.write(
            byteArrayOf(
                0x1D, 0x76, 0x30, 0x00,
                (bytesPerRow and 0xFF).toByte(), ((bytesPerRow shr 8) and 0xFF).toByte(),
                (bitmap.height and 0xFF).toByte(), ((bitmap.height shr 8) and 0xFF).toByte()
            )
        )
        output.write(raster)
        output.write(byteArrayOf(0x0A, 0x0A, 0x0A))
        output.flush()
        bitmap.recycle()
    }
}
