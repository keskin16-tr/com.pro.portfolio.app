package com.portfolio.app.data.export

import com.portfolio.app.data.local.AssetEntity
import com.portfolio.app.data.local.DividendEntity
import com.portfolio.app.data.local.TradeEntity
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Two-sheet XLSX backup compatible with the portfolio import template. */
object ExcelExporter {
    fun write(output: OutputStream, assets: List<AssetEntity>, trades: List<TradeEntity>, dividends: List<DividendEntity>) {
        ZipOutputStream(output).use { zip ->
            entry(zip, "[Content_Types].xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
<Default Extension="xml" ContentType="application/xml"/>
<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
<Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
</Types>""")
            entry(zip, "_rels/.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>""")
            entry(zip, "xl/workbook.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
<sheets><sheet name="Varlıklar" sheetId="1" r:id="rId1"/><sheet name="İşlemler" sheetId="2" r:id="rId2"/></sheets>
</workbook>""")
            entry(zip, "xl/_rels/workbook.xml.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>
<Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>""")
            entry(zip, "xl/styles.xml", stylesXml())
            val dateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
            val assetRows = mutableListOf<List<Any?>>()
            assetRows += listOf("id", "name", "symbol", "category", "account", "quantity", "unit_price", "currency", "cost_per_unit", "notes", "created_at", "updated_at", "price_source", "market_symbol")
            assets.forEach { a ->
                assetRows += listOf(a.id, a.name, a.ticker, categoryLabel(a.category), a.portfolioName,
                    a.quantity, a.lastPrice ?: a.costPrice, a.currency, a.costPrice, a.notes,
                    a.createdAt?.let { dateFormat.format(Date(it)) }, a.updatedAt?.let { dateFormat.format(Date(it)) },
                    sourceLabel(a.priceSource), a.marketSymbol)
            }
            val byId = assets.associateBy { it.id }
            val tradeRows = mutableListOf<List<Any?>>()
            tradeRows += listOf("id", "asset_id", "asset_name", "transaction_type", "quantity", "unit_price", "currency", "transaction_date", "notes", "created_at", "applied", "realized_pnl", "realized_pnl_try", "fee")
            trades.forEach { t ->
                val asset = byId[t.assetId]
                tradeRows += listOf(t.id, t.assetId, asset?.name?.takeIf { it.isNotBlank() } ?: asset?.ticker.orEmpty(),
                    actionLabel(t.action), t.quantity, t.unitPrice, t.currency, dateFormat.format(Date(t.executedAt)),
                    t.note, t.createdAt?.let { dateFormat.format(Date(it)) }, if (t.applied) 1 else 0,
                    t.realizedProfit, if (t.currency.equals("TRY", true)) t.realizedProfit else t.realizedProfitTry, t.fee)
            }
            val linkedIds = trades.mapNotNull { it.id.takeIf { id -> id > 0L } }.toSet()
            dividends.filter { it.tradeId == null || it.tradeId !in linkedIds }.forEach { d ->
                tradeRows += listOf(d.id, d.assetId, byId[d.assetId]?.name ?: d.ticker, "Temettü",
                    1.0, d.grossAmount, d.currency, dateFormat.format(Date(d.paymentDate)),
                    (d.note + " • Ödeme anındaki miktar: " + d.quantityAtPayment).trim(), dateFormat.format(Date(d.paymentDate)),
                    1, d.grossAmount, if (d.currency.equals("TRY", true)) d.grossAmount else 0.0, d.withholdingTax)
            }
            entry(zip, "xl/worksheets/sheet1.xml", sheetXml(assetRows, listOf(14, 26, 18, 20, 22, 14, 16, 12, 16, 30, 22, 22, 16, 22)))
            entry(zip, "xl/worksheets/sheet2.xml", sheetXml(tradeRows, listOf(12, 12, 26, 18, 14, 16, 12, 22, 30, 22, 12, 16, 18, 14)))
            zip.finish()
        }
    }

    private fun sheetXml(rows: List<List<Any?>>, widths: List<Int>): String {
        val body = rows.mapIndexed { ri, row ->
            val cells = row.mapIndexed { ci, value ->
                val ref = columnName(ci + 1) + (ri + 1)
                when (value) {
                    null -> ""
                    is Number -> "<c r=\"" + ref + "\" s=\"" + (if (ri == 0) 1 else 2) + "\"><v>" + value + "</v></c>"
                    else -> "<c r=\"" + ref + "\" s=\"" + (if (ri == 0) 1 else 0) + "\" t=\"inlineStr\"><is><t xml:space=\"preserve\">" + escape(value.toString()) + "</t></is></c>"
                }
            }.joinToString("")
            "<row r=\"" + (ri + 1) + "\"" + (if (ri == 0) " ht=\"25\" customHeight=\"1\"" else "") + ">" + cells + "</row>"
        }.joinToString("")
        val cols = widths.mapIndexed { i, w -> "<col min=\"" + (i + 1) + "\" max=\"" + (i + 1) + "\" width=\"" + w + "\" customWidth=\"1\"/>" }.joinToString("")
        val lastCol = columnName(rows.firstOrNull()?.size ?: 1)
        val lastRow = rows.size.coerceAtLeast(1)
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
<sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>
<cols>$cols</cols><sheetData>$body</sheetData><autoFilter ref="A1:$lastCol$lastRow"/>
</worksheet>"""
    }

    private fun stylesXml() = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
<fonts count="2"><font><sz val="10"/><name val="Aptos"/></font><font><b/><color rgb="FFFFFFFF"/><sz val="10"/><name val="Aptos"/></font></fonts>
<fills count="3"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill><fill><patternFill patternType="solid"><fgColor rgb="FF14263D"/><bgColor indexed="64"/></patternFill></fill></fills>
<borders count="2"><border><left/><right/><top/><bottom/><diagonal/></border><border><left style="thin"><color rgb="FFE1E7EF"/></left><right style="thin"><color rgb="FFE1E7EF"/></right><top style="thin"><color rgb="FFE1E7EF"/></top><bottom style="thin"><color rgb="FFE1E7EF"/></bottom><diagonal/></border></borders>
<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
<cellXfs count="3"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/><xf numFmtId="0" fontId="1" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/><xf numFmtId="4" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1"/></cellXfs>
<cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>"""

    private fun categoryLabel(value: String) = when (value.uppercase(Locale.ROOT)) {
        "STOCK", "BIST", "HISSE" -> "BIST Hisse"
        "US_STOCK" -> "ABD Hisse / ETF"
        "FUND" -> "Yatırım Fonu"
        "CRYPTO", "KRIPTO" -> "Kripto"
        "FX" -> "Döviz"
        "GOLD" -> "Altın"
        "COMMODITY", "SILVER" -> "Emtia"
        "BOND" -> "Tahvil / Bono"
        "BANK" -> "Banka"
        "CASH" -> "Nakit"
        else -> value
    }
    private fun sourceLabel(value: String) = when (value.uppercase(Locale.ROOT)) {
        "YAHOO_FINANCE", "YAHOO" -> "yahoo"
        "COINGECKO" -> "coingecko"
        "FRANKFURTER" -> "frankfurter"
        "MANUAL" -> "manual"
        else -> "auto"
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
    private fun columnName(number: Int): String {
        var n = number
        val result = StringBuilder()
        while (n > 0) { val rem = (n - 1) % 26; result.insert(0, ('A'.code + rem).toChar()); n = (n - 1) / 26 }
        return result.toString()
    }
    private fun escape(value: String): String = value
        .filter { it == '\t' || it == '\n' || it == '\r' || it.code >= 0x20 }
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replace("\"", "&quot;").replace("'", "&apos;")
    private fun entry(zip: ZipOutputStream, name: String, content: String) {
        zip.putNextEntry(ZipEntry(name)); zip.write(content.toByteArray(Charsets.UTF_8)); zip.closeEntry()
    }
}
