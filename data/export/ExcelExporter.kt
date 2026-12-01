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

/** Excel-compatible two-sheet backup. Headers are intentionally stable for round-trip import. */
object ExcelExporter {
    fun write(output: OutputStream, assets: List<AssetEntity>, trades: List<TradeEntity>, dividends: List<DividendEntity>) {
        ZipOutputStream(output.buffered()).use { zip ->
            entry(zip, "[Content_Types].xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
 <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
 <Default Extension="xml" ContentType="application/xml"/>
 <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
 <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
 <Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
 <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
 <Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>
</Types>""")
            entry(zip, "_rels/.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
 <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
 <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" Target="docProps/core.xml"/>
</Relationships>""")
            entry(zip, "docProps/core.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/">
 <dc:title>Portfolio Pro - Portföy Yedeği</dc:title><dc:creator>Portfolio Pro</dc:creator>
</cp:coreProperties>""")
            entry(zip, "xl/workbook.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
 <bookViews><workbookView activeTab="0"/></bookViews>
 <sheets><sheet name="Varlıklar" sheetId="1" r:id="rId1"/><sheet name="İşlemler" sheetId="2" r:id="rId2"/></sheets>
 <calcPr calcId="191029"/>
</workbook>""")
            entry(zip, "xl/_rels/workbook.xml.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
 <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
 <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>
 <Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>""")
            entry(zip, "xl/styles.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
 <fonts count="2"><font><sz val="11"/><name val="Aptos"/></font><font><b/><color rgb="FFFFFFFF"/><sz val="10"/><name val="Aptos"/></font></fonts>
 <fills count="3"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill><fill><patternFill patternType="solid"><fgColor rgb="FF20364B"/><bgColor indexed="64"/></patternFill></fill></fills>
 <borders count="2"><border/><border><bottom style="thin"><color rgb="FFE4E7EC"/></bottom></border></borders>
 <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
 <cellXfs count="2"><xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1"/><xf numFmtId="0" fontId="1" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/></cellXfs>
 <cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>
</styleSheet>""")

            val dateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
            val assetRows = mutableListOf<List<Any?>>()
            assetRows += listOf("id", "name", "symbol", "category", "account", "quantity", "unit_price", "currency",
                "cost_per_unit", "notes", "created_at", "updated_at", "price_source", "market_symbol")
            assets.forEach { a ->
                assetRows += listOf(a.id, a.name, a.ticker, categoryLabel(a.category), a.broker, a.quantity,
                    a.lastPrice ?: a.costPrice, a.currency, a.costPrice, a.notes,
                    a.createdAt?.let { dateFormat.format(Date(it)) }, a.updatedAt?.let { dateFormat.format(Date(it)) },
                    sourceLabel(a.priceSource), a.marketSymbol)
            }

            val assetById = assets.associateBy { it.id }
            val transactionRows = mutableListOf<List<Any?>>()
            transactionRows += listOf("id", "asset_id", "asset_name", "transaction_type", "quantity", "unit_price",
                "currency", "transaction_date", "notes", "created_at", "applied", "realized_pnl", "realized_pnl_try")
            trades.sortedBy { it.executedAt }.forEach { t ->
                transactionRows += listOf(t.id, t.assetId, assetById[t.assetId]?.name ?: "", actionLabel(t.action),
                    t.quantity, t.unitPrice, t.currency, dateFormat.format(Date(t.executedAt)), t.note,
                    t.createdAt?.let { dateFormat.format(Date(it)) }, if (t.applied) 1 else 0,
                    t.realizedProfit, t.realizedProfitTry)
            }
            // Preserve legacy dividend rows that have no linked transaction without creating a third sheet.
            val linkedDividendIds = trades.mapNotNull { it.id }.toSet()
            dividends.filter { it.tradeId == null || it.tradeId !in linkedDividendIds }.forEach { d ->
                transactionRows += listOf("DIV-${d.id}", d.assetId, assetById[d.assetId]?.name ?: d.ticker, "Temettü",
                    1.0, d.grossAmount, d.currency, dateFormat.format(Date(d.paymentDate)), d.note,
                    dateFormat.format(Date(d.paymentDate)), 0, d.grossAmount,
                    if (d.currency.equals("TRY", true)) d.grossAmount else 0.0)
            }

            entry(zip, "xl/worksheets/sheet1.xml", sheetXml(assetRows, listOf(10, 24, 16, 20, 22, 14, 16, 12, 16, 30, 22, 22, 16, 20)))
            entry(zip, "xl/worksheets/sheet2.xml", sheetXml(transactionRows, listOf(12, 12, 24, 18, 14, 16, 12, 22, 30, 22, 10, 16, 18)))
            zip.finish()
        }
    }

    private fun categoryLabel(v: String) = when (v.uppercase(Locale.ROOT)) {
        "STOCK", "BIST" -> "BIST Hisse"; "US_STOCK" -> "ABD Hisse / ETF"; "FUND" -> "Yatırım Fonu"
        "CRYPTO" -> "Kripto"; "FX" -> "Döviz"; "GOLD", "COMMODITY" -> "Altın / Emtia"
        "BOND" -> "Tahvil / Bono"; "BANK" -> "Banka"; "CASH" -> "Nakit"; else -> v
    }
    private fun sourceLabel(v: String) = when (v.uppercase(Locale.ROOT)) {
        "YAHOO_FINANCE", "YAHOO" -> "yahoo"; "COINGECKO" -> "coingecko"
        "FRANKFURTER" -> "frankfurter"; "MANUAL" -> "manual"; else -> "auto"
    }
    private fun actionLabel(v: String) = when (v.uppercase(Locale.ROOT)) {
        "BUY" -> "Alış"; "SELL" -> "Satış"; "CASH_IN" -> "Para girişi"; "CASH_OUT" -> "Para çıkışı"
        "TRANSFER" -> "Transfer"; "DIVIDEND" -> "Temettü"; else -> v
    }

    private fun sheetXml(rows: List<List<Any?>>, widths: List<Int>): String {
        val lastColumn = columnName(rows.firstOrNull()?.size ?: 1)
        val lastRow = rows.size
        val columns = widths.mapIndexed { i, width -> """<col min="${i + 1}" max="${i + 1}" width="$width" customWidth="1"/>""" }.joinToString("")
        val body = rows.mapIndexed { rowIndex, row ->
            val cells = row.mapIndexed { colIndex, value ->
                val ref = columnName(colIndex + 1) + (rowIndex + 1)
                val style = if (rowIndex == 0) 1 else 0
                when (value) {
                    null -> """<c r="$ref" s="$style"/>"""
                    is Number -> {
                        val number = value.toDouble()
                        if (!number.isFinite()) """<c r="$ref" s="$style"/>"""
                        else """<c r="$ref" s="$style"><v>$number</v></c>"""
                    }
                    else -> """<c r="$ref" s="$style" t="inlineStr"><is><t xml:space="preserve">${escape(value.toString())}</t></is></c>"""
                }
            }.joinToString("")
            """<row r="${rowIndex + 1}">$cells</row>"""
        }.joinToString("")
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
 <dimension ref="A1:${lastColumn}$lastRow"/>
 <sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>
 <sheetFormatPr defaultRowHeight="18"/>
 <cols>$columns</cols>
 <sheetData>$body</sheetData>
 <autoFilter ref="A1:${lastColumn}$lastRow"/>
 <pageMargins left="0.25" right="0.25" top="0.5" bottom="0.5" header="0.2" footer="0.2"/>
</worksheet>"""
    }

    private fun columnName(number: Int): String {
        var n = number
        val result = StringBuilder()
        while (n > 0) { val rem = (n - 1) % 26; result.insert(0, ('A'.code + rem).toChar()); n = (n - 1) / 26 }
        return result.toString()
    }

    private fun escape(value: String): String = buildString(value.length) {
        value.forEach { ch ->
            val valid = ch == '\t' || ch == '\n' || ch == '\r' || ch.code in 0x20..0xD7FF ||
                ch.code in 0xE000..0xFFFD || ch.code in 0x10000..0x10FFFF
            if (valid) append(when (ch) { '&' -> "&amp;"; '<' -> "&lt;"; '>' -> "&gt;"; '"' -> "&quot;"; '\'' -> "&apos;"; else -> ch })
        }
    }
    private fun entry(zip: ZipOutputStream, name: String, content: String) {
        zip.putNextEntry(ZipEntry(name)); zip.write(content.toByteArray(Charsets.UTF_8)); zip.closeEntry()
    }
}
