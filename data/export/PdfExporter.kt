package com.portfolio.app.data.export

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.portfolio.app.data.local.AssetEntity
import com.portfolio.app.data.local.DividendEntity
import com.portfolio.app.data.local.TradeEntity
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** Multi-page A4 portfolio report. All drawing is performed on the caller's IO dispatcher. */
object PdfExporter {
    fun write(
        output: OutputStream,
        assets: List<AssetEntity>,
        trades: List<TradeEntity>,
        dividends: List<DividendEntity>,
        usdTry: Double?
    ) {
        val document = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        val margin = 30f
        val normal = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF243247.toInt()
            textSize = 8.5f
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        }
        val bold = Paint(normal).apply { typeface = Typeface.create("sans-serif-medium", Typeface.BOLD); textSize = 9f }
        val titlePaint = Paint(bold).apply { textSize = 20f; color = 0xFF10243A.toInt() }
        val muted = Paint(normal).apply { color = 0xFF63748A.toInt(); textSize = 8f }
        val headerFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF14263D.toInt() }
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFDCE3EC.toInt(); strokeWidth = 0.6f }
        val dateFormat = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("tr", "TR"))
        val moneyFormat = java.text.NumberFormat.getNumberInstance(Locale("tr", "TR")).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }
        fun money(value: Double, currency: String) = moneyFormat.format(value) + " " + currency
        fun clipped(text: String, paint: Paint, width: Float): String {
            var value = text.replace('\n', ' ').replace('\r', ' ')
            while (value.isNotEmpty() && paint.measureText(value) > width - 8f) value = value.dropLast(1)
            return if (value == text || paint.measureText(value + "…") > width - 8f) value else value + "…"
        }

        var pageNumber = 0
        var page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, ++pageNumber).create())
        var canvas: Canvas = page.canvas
        var y = 0f
        fun startPage(section: String) {
            document.finishPage(page)
            page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, ++pageNumber).create())
            canvas = page.canvas
            y = 34f
            canvas.drawText("PORTFOLIO PRO  •  " + section, margin, y, bold)
            canvas.drawText("Sayfa " + pageNumber, pageWidth - margin - 42f, y, muted)
            y += 18f
            canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
            y += 18f
        }
        fun ensureSpace(required: Float, section: String) {
            if (y + required > pageHeight - 34f) startPage(section)
        }
        fun drawTable(section: String, headers: List<String>, rows: List<List<String>>, widths: List<Float>) {
            ensureSpace(48f, section)
            canvas.drawText(section, margin, y, bold)
            y += 15f
            fun drawRow(values: List<String>, header: Boolean) {
                val height = if (header) 25f else 22f
                ensureSpace(height + 2f, section)
                if (header) canvas.drawRect(margin, y - 13f, pageWidth - margin, y + 8f, headerFill)
                var x = margin
                values.forEachIndexed { index, value ->
                    val w = widths.getOrElse(index) { 40f }
                    val p = if (header) Paint(bold).apply { color = 0xFFFFFFFF.toInt(); textSize = 7.5f } else normal
                    canvas.save()
                    canvas.clipRect(x + 2f, y - 12f, x + w - 2f, y + 7f)
                    canvas.drawText(clipped(value, p, w), x + 4f, y, p)
                    canvas.restore()
                    x += w
                }
                y += height
                if (!header) canvas.drawLine(margin, y - 3f, pageWidth - margin, y - 3f, linePaint)
            }
            drawRow(headers, true)
            rows.forEach { drawRow(it, false) }
            y += 14f
        }

        y = 48f
        canvas.drawText("PORTFOLIO PRO", margin, y, muted)
        canvas.drawText("Portföy Raporu", margin, y + 30f, titlePaint)
        canvas.drawText("Oluşturulma: " + dateFormat.format(Date()), margin, y + 48f, muted)
        y += 78f
        canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
        y += 22f

        val active = assets.filter { it.quantity > 0.0 }
        val totals = active.groupBy { it.currency.uppercase(Locale.ROOT) }.mapValues { (_, rows) ->
            rows.sumOf { it.quantity * (it.lastPrice ?: it.costPrice) }
        }
        val invested = active.groupBy { it.currency.uppercase(Locale.ROOT) }.mapValues { (_, rows) ->
            rows.sumOf { it.quantity * it.costPrice }
        }
        val pnl = totals.mapValues { (code, value) -> value - (invested[code] ?: 0.0) }
        canvas.drawText("PORTFÖY ÖZETİ", margin, y, bold)
        y += 18f
        listOf("TRY", "USD", "USDT", "EUR").forEach { code ->
            val value = totals[code] ?: 0.0
            if (value != 0.0 || invested[code] != null) {
                canvas.drawText(code + " piyasa değeri: " + money(value, code), margin, y, normal)
                canvas.drawText("Maliyet: " + money(invested[code] ?: 0.0, code), 220f, y, normal)
                canvas.drawText("K/Z: " + money(pnl[code] ?: 0.0, code), 400f, y, normal)
                y += 17f
            }
        }
        if (usdTry != null && usdTry > 0.0) {
            val totalTry = (totals["TRY"] ?: 0.0) + (totals["USD"] ?: 0.0) * usdTry + (totals["USDT"] ?: 0.0) * usdTry
            canvas.drawText("USD/TRY: " + moneyFormat.format(usdTry) + "   •   TRY karşılığı toplam: " + money(totalTry, "TRY"), margin, y, bold)
            y += 20f
        }
        canvas.drawText("Varlık: " + assets.size + "   •   İşlem: " + trades.size + "   •   Temettü: " + dividends.size, margin, y, muted)
        y += 24f

        val assetRows = assets.sortedBy { it.ticker }.map { a ->
            listOf(a.name, a.ticker, a.category, moneyFormat.format(a.quantity),
                moneyFormat.format(a.costPrice), moneyFormat.format(a.lastPrice ?: a.costPrice),
                moneyFormat.format(a.quantity * (a.lastPrice ?: a.costPrice)), a.currency)
        }
        drawTable("VARLIKLAR", listOf("Varlık", "Sembol", "Kategori", "Miktar", "Maliyet", "Son fiyat", "Piyasa değeri", "PB"),
            assetRows, listOf(92f, 48f, 62f, 48f, 62f, 62f, 78f, 53f))

        val byId = assets.associateBy { it.id }
        val transactionRows = trades.sortedByDescending { it.executedAt }.map { t ->
            listOf(dateFormat.format(Date(t.executedAt)), byId[t.assetId]?.ticker ?: "—",
                actionLabel(t.action), moneyFormat.format(t.quantity), moneyFormat.format(t.unitPrice),
                t.currency, moneyFormat.format(t.fee), moneyFormat.format(t.realizedProfit), t.note)
        }.toMutableList()
        val linked = trades.mapNotNull { it.id.takeIf { id -> id > 0L } }.toSet()
        dividends.filter { it.tradeId == null || it.tradeId !in linked }.forEach { d ->
            transactionRows += listOf(dateFormat.format(Date(d.paymentDate)), d.ticker, "Temettü",
                moneyFormat.format(d.quantityAtPayment), moneyFormat.format(d.grossAmount), d.currency,
                moneyFormat.format(d.withholdingTax), moneyFormat.format(d.grossAmount),
                (d.note + " • Ödeme anındaki miktar").trim())
        }
        drawTable("İŞLEMLER VE TEMETTÜLER", listOf("Tarih", "Sembol", "Tür", "Miktar", "Birim fiyat", "PB", "Komisyon/stopaj", "Gerçekleşen K/Z", "Not"),
            transactionRows, listOf(64f, 40f, 50f, 42f, 62f, 34f, 54f, 62f, 125f))

        if (pageNumber == 1) {
            canvas.drawText("Rapor, uygulamadaki kayıtlı portföy verilerinden oluşturulmuştur.", margin, pageHeight - 28f, muted)
        } else {
            canvas.drawText("Rapor, uygulamadaki kayıtlı portföy verilerinden oluşturulmuştur.", margin, pageHeight - 28f, muted)
        }
        document.finishPage(page)
        document.writeTo(output)
        document.close()
    }

    private fun actionLabel(value: String) = when (value.uppercase(Locale.ROOT)) {
        "BUY" -> "Alış"
        "SELL" -> "Satış"
        "CASH_IN" -> "Para girişi"
        "CASH_OUT" -> "Para çıkışı"
        "TRANSFER" -> "Transfer"
        "DIVIDEND" -> "Temettü"
        else -> value
    }
}
