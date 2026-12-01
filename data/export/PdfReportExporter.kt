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

/** Landscape, multi-page report with repeated table headers and safe page breaks. */
object PdfReportExporter {
    private const val PAGE_W = 842
    private const val PAGE_H = 595
    private const val LEFT = 30f
    private const val RIGHT = 812f

    fun write(output: OutputStream, assets: List<AssetEntity>, trades: List<TradeEntity>, fxRates: Map<String, Double>) {
        val doc = PdfDocument()
        val money = NumberFormat.getNumberInstance(Locale("tr", "TR")).apply { maximumFractionDigits = 2; minimumFractionDigits = 2 }
        val date = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("tr", "TR"))
        val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF202938.toInt(); textSize = 8.5f }
        val muted = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF667085.toInt(); textSize = 8f }
        val title = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF101828.toInt(); textSize = 20f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val section = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF176B58.toInt(); textSize = 12f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val whiteHeader = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textSize = 8f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val rule = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE4E7EC.toInt(); strokeWidth = .7f }
        val usdTry = fxRates["USD"] ?: fxRates["USDT"]
        fun toTry(value: Double, currency: String): Double = when (currency.uppercase()) {
            "TRY" -> value
            "USD", "USDT" -> value * (usdTry ?: 0.0)
            else -> value * (fxRates[currency.uppercase()] ?: 0.0)
        }
        val totalTry = assets.sumOf { toTry(it.quantity * (it.lastPrice ?: it.costPrice), it.currency) }
        val costTry = assets.sumOf { toTry(it.quantity * it.costPrice, it.currency) }
        var pageNumber = 0
        var page: PdfDocument.Page? = null
        var canvas: android.graphics.Canvas? = null
        var y = 0f

        fun finishPage() {
            val current = page ?: return
            val footer = Paint(muted).apply { textAlign = Paint.Align.RIGHT }
            canvas?.drawText("Portfolio Pro • ${pageNumber}", RIGHT, PAGE_H - 16f, footer)
            doc.finishPage(current)
            page = null
            canvas = null
        }
        fun startPage(heading: String, cover: Boolean = false) {
            finishPage()
            pageNumber++
            page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNumber).create())
            canvas = page!!.canvas
            y = 34f
            if (cover) {
                canvas!!.drawText("PORTFOLIO PRO", LEFT, y, muted); y += 28f
                canvas!!.drawText("Portföy Raporu", LEFT, y, title); y += 18f
                canvas!!.drawText("Oluşturulma: ${date.format(Date())}", LEFT, y, muted); y += 22f
                canvas!!.drawText("Piyasa değeri (TRY karşılığı): ${money.format(totalTry)} ₺", LEFT, y, section)
                canvas!!.drawText("Maliyet (TRY karşılığı): ${money.format(costTry)} ₺", 420f, y, section); y += 18f
                canvas!!.drawText("Açık kâr / zarar: ${money.format(totalTry - costTry)} ₺", LEFT, y, section); y += 24f
            }
            canvas!!.drawText(heading, LEFT, y, section); y += 18f
        }
        fun drawHeader(labels: List<String>, widths: List<Float>) {
            val bg = Paint().apply { color = 0xFF25364A.toInt() }
            canvas!!.drawRect(LEFT, y, RIGHT, y + 22f, bg)
            var x = LEFT
            labels.forEachIndexed { i, label ->
                canvas!!.drawText(label.take(26), x + 4f, y + 14f, whiteHeader)
                x += widths[i]
            }
            y += 22f
        }
        fun drawRow(values: List<String>, widths: List<Float>, index: Int) {
            if (y + 22f > PAGE_H - 32f) return
            if (index % 2 == 1) {
                val bg = Paint().apply { color = 0xFFF7F9FC.toInt() }
                canvas!!.drawRect(LEFT, y, RIGHT, y + 22f, bg)
            }
            var x = LEFT
            values.forEachIndexed { i, raw ->
                val maxWidth = widths[i] - 8f
                var value = raw.replace('\n', ' ')
                while (value.isNotEmpty() && body.measureText(value) > maxWidth) value = value.dropLast(1)
                if (value.length < raw.length && value.isNotEmpty()) value = value.dropLast(1) + "…"
                canvas!!.drawText(value, x + 4f, y + 14f, body)
                x += widths[i]
            }
            canvas!!.drawLine(LEFT, y + 21f, RIGHT, y + 21f, rule)
            y += 22f
        }
        fun drawTable(sectionTitle: String, labels: List<String>, widths: List<Float>, rows: List<List<String>>) {
            startPage(sectionTitle)
            drawHeader(labels, widths)
            rows.forEachIndexed { index, row ->
                if (y + 22f > PAGE_H - 32f) {
                    startPage("$sectionTitle • devam")
                    drawHeader(labels, widths)
                }
                drawRow(row, widths, index)
            }
        }

        try {
            startPage("Varlıklar", cover = true)
            val assetWidths = listOf(112f, 58f, 84f, 58f, 76f, 76f, 88f, 88f, 142f)
            drawHeader(listOf("Varlık", "Sembol", "Hesap", "Miktar", "Birim fiyat", "Ort. maliyet", "Piyasa değeri", "K/Z", "Para birimi"), assetWidths)
            assets.forEachIndexed { index, a ->
                if (y + 22f > PAGE_H - 32f) {
                    startPage("Varlıklar • devam")
                    drawHeader(listOf("Varlık", "Sembol", "Hesap", "Miktar", "Birim fiyat", "Ort. maliyet", "Piyasa değeri", "K/Z", "Para birimi"), assetWidths)
                }
                val value = a.quantity * (a.lastPrice ?: a.costPrice)
                drawRow(listOf(a.name, a.ticker, a.broker, money.format(a.quantity), money.format(a.lastPrice ?: a.costPrice),
                    money.format(a.costPrice), money.format(value), money.format(value - a.quantity * a.costPrice), a.currency), assetWidths, index)
            }
            val assetNames = assets.associateBy { it.id }
            val txWidths = listOf(88f, 72f, 142f, 62f, 76f, 82f, 92f, 168f)
            val txRows = trades.sortedByDescending { it.executedAt }.map { t ->
                val asset = assetNames[t.assetId]
                listOf(date.format(Date(t.executedAt)), actionLabel(t.action), asset?.let { "${it.ticker} • ${it.name}" } ?: "ID ${t.assetId}",
                    money.format(t.quantity), money.format(t.unitPrice), money.format(t.quantity * t.unitPrice),
                    money.format(t.realizedProfit), "${t.currency} • ${t.note}")
            }
            drawTable("İşlemler", listOf("Tarih", "İşlem", "Varlık", "Miktar", "Birim fiyat", "Tutar", "Gerçekleşen K/Z", "Para birimi / Not"), txWidths, txRows)
            finishPage()
            doc.writeTo(output)
        } finally {
            doc.close()
        }
    }

    private fun actionLabel(action: String) = when (action.uppercase(Locale.ROOT)) {
        "BUY" -> "Alış"; "SELL" -> "Satış"; "CASH_IN" -> "Para girişi"
        "CASH_OUT" -> "Para çıkışı"; "TRANSFER" -> "Transfer"; "DIVIDEND" -> "Temettü"
        else -> action
    }
}
