package com.portfolio.app.data.export

import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.portfolio.app.data.local.AssetEntity
import com.portfolio.app.data.local.TradeEntity
import java.io.OutputStream
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

/** Multi-page, landscape portfolio report. Uses Android's native PDF renderer. */
object PdfReportExporter {
    private const val PAGE_W = 842
    private const val PAGE_H = 595
    private const val LEFT = 30f
    private const val RIGHT = 812f

    fun write(output: OutputStream, assets: List<AssetEntity>, trades: List<TradeEntity>, fxRates: Map<String, Double>) {
        val document = PdfDocument()
        val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF202938.toInt(); textSize = 8.5f }
        val muted = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF667085.toInt(); textSize = 8f }
        val title = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF101828.toInt(); textSize = 20f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val section = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF176B58.toInt(); textSize = 12f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val header = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textSize = 8f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE4E7EC.toInt(); strokeWidth = 0.7f }
        val dateFormat = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("tr", "TR"))
        val money = NumberFormat.getNumberInstance(Locale("tr", "TR")).apply { maximumFractionDigits = 2; minimumFractionDigits = 2 }
        val usdTry = fxRates["USD"] ?: fxRates["USDT"]
        val totalTry = assets.sumOf { a ->
            val value = a.quantity * (a.lastPrice ?: a.costPrice)
            when (a.currency.uppercase()) {
                "TRY" -> value
                "USD", "USDT" -> value * (usdTry ?: 0.0)
                else -> value * (fxRates[a.currency.uppercase()] ?: 0.0)
            }
        }
        val costTry = assets.sumOf { a ->
            val value = a.quantity * a.costPrice
            when (a.currency.uppercase()) {
                "TRY" -> value
                "USD", "USDT" -> value * (usdTry ?: 0.0)
                else -> value * (fxRates[a.currency.uppercase()] ?: 0.0)
            }
        }
        var pageNo = 0
        var page: PdfDocument.Page? = null
        var canvas: android.graphics.Canvas? = null
        var y = 0f

        fun startPage(heading: String, first: Boolean = false) {
            page?.let { document.finishPage(it) }
            pageNo++
            page = document.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNo).create())
            canvas = page!!.canvas
            val c = canvas!!
            y = 34f
            if (first) {
                c.drawText("PORTFOLIO PRO", LEFT, y, muted); y += 28f
                c.drawText("Portföy Raporu", LEFT, y, title); y += 18f
                c.drawText("Oluşturulma: ${dateFormat.format(Date())}", LEFT, y, muted); y += 20f
                c.drawText("Toplam piyasa değeri (TRY karşılığı): ${money.format(totalTry)} ₺", LEFT, y, section)
                c.drawText("Toplam maliyet (TRY karşılığı): ${money.format(costTry)} ₺", 420f, y, section); y += 16f
                c.drawText("Açık kâr / zarar: ${money.format(totalTry - costTry)} ₺", LEFT, y, section); y += 24f
            }
            c.drawText(heading, LEFT, y, section); y += 17f
        }

        fun cellText(value: String, x: Float, width: Float, paint: Paint = body) {
            var text = value.replace('\n', ' ')
            while (text.isNotEmpty() && paint.measureText(text) > width - 8f) text = text.dropLast(1)
            if (text.length < value.length) text = text.dropLast(1) + "…"
            canvas!!.drawText(text, x + 4f, y + 14f, paint)
        }

        fun drawTableHeader(labels: List<String>, widths: List<Float>) {
            var x = LEFT
            val p = Paint(header).apply { color = 0xFF25364A.toInt() }
            canvas!!.drawRect(LEFT, y, RIGHT, y + 22f, p)
            labels.forEachIndexed { i, label -> cellText(label, x, widths[i], header); x += widths[i] }
            y += 22f
        }

        fun drawRow(values: List<String>, widths: List<Float>, index: Int) {
            if (y + 22f > PAGE_H - 34f) {
                startPage(if (index == 0) "Devam" else "Devam")
            }
            if (index % 2 == 1) {
                val p = Paint().apply { color = 0xFFF7F9FC.toInt() }
                canvas!!.drawRect(LEFT, y, RIGHT, y + 22f, p)
            }
            var x = LEFT
            values.forEachIndexed { i, value -> cellText(value, x, widths[i]); x += widths[i] }
            canvas!!.drawLine(LEFT, y + 21f, RIGHT, y + 21f, line)
            y += 22f
        }

        try {
            startPage("Varlıklar", first = true)
            val assetWidths = listOf(116f, 62f, 92f, 62f, 78f, 78f, 92f, 92f, 110f)
            drawTableHeader(listOf("Varlık", "Sembol", "Hesap", "Miktar", "Birim fiyat", "Ort. maliyet", "Piyasa değeri", "K/Z", "Para birimi"), assetWidths)
            assets.forEachIndexed { index, a ->
                val value = a.quantity * (a.lastPrice ?: a.costPrice)
                val cost = a.quantity * a.costPrice
                drawRow(listOf(a.name, a.ticker, a.broker, money.format(a.quantity), money.format(a.lastPrice ?: a.costPrice),
                    money.format(a.costPrice), money.format(value), money.format(value - cost), a.currency), assetWidths, index)
            }

            startPage("İşlemler")
            val txWidths = listOf(92f, 78f, 150f, 72f, 84f, 94f, 94f, 116f)
            drawTableHeader(listOf("Tarih", "İşlem", "Varlık ID", "Miktar", "Birim fiyat", "Tutar", "Gerçekleşen K/Z", "Para birimi / Not"), txWidths)
            val assetNames = assets.associateBy { it.id }
            trades.sortedByDescending { it.executedAt }.forEachIndexed { index, t ->
                val total = t.quantity * t.unitPrice
                val asset = assetNames[t.assetId]
                val name = asset?.let { "${it.ticker} • ${it.name}" } ?: "ID ${t.assetId}"
                drawRow(listOf(dateFormat.format(Date(t.executedAt)), actionLabel(t.action), name, money.format(t.quantity),
                    money.format(t.unitPrice), money.format(total), money.format(t.realizedProfit), "${t.currency} • ${t.note}"), txWidths, index)
            }
            page?.let { document.finishPage(it); page = null }
            document.writeTo(output)
        } finally {
            document.close()
        }
    }

    private fun actionLabel(action: String) = when (action.uppercase(Locale.ROOT)) {
        "BUY" -> "Alış"; "SELL" -> "Satış"; "CASH_IN" -> "Para girişi"
        "CASH_OUT" -> "Para çıkışı"; "TRANSFER" -> "Transfer"; "DIVIDEND" -> "Temettü"
        else -> action
    }
}
