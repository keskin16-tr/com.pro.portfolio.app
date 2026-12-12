package com.portfolio.app.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

data class MarketRate(
    val title: String,
    val value: Double,
    val currency: String,
    val dailyChangePercent: Double?,
    val source: String,
    val updatedAt: Long
)

class MarketRatesRepository {
    private val fxCache = mutableMapOf<String, Pair<Long, Map<String, Double>>>()

    suspend fun fetchRates(): List<MarketRate> = withContext(Dispatchers.IO) {
        val service = YahooFinanceApiService.instance
        suspend fun meta(symbol: String) = service.getStockPrice(symbol).chart?.result?.firstOrNull()?.meta

        val symbols = listOf("USDTRY=X", "EURTRY=X", "GC=F", "SI=F", "JPYTRY=X", "RUBTRY=X", "GBPTRY=X")
        val metadata = coroutineScope {
            symbols.map { symbol -> async { runCatching { meta(symbol) }.getOrNull() } }.awaitAll()
        }
        val usd = metadata[0]
        val eur = metadata[1]
        val gold = metadata[2]
        val silver = metadata[3]
        val jpy = metadata[4]
        val rub = metadata[5]
        val gbp = metadata[6]

        suspend fun referenceRate(base: String): Double? {
            val now = System.currentTimeMillis()
            val cached = fxCache[base]
            val rates = if (cached != null && now - cached.first < 12 * 60 * 60_000L) cached.second else {
                val response = runCatching { ExchangeRateApiService.instance.latest(base) }.getOrNull()
                    ?.takeIf { it.result == "success" && it.base_code.equals(base, true) } ?: return null
                fxCache[base] = now to response.rates
                response.rates
            }
            return rates["TRY"]?.takeIf { it.isFinite() && it > 0.0 }
        }

        val fallbackUsd = if (usd?.regularMarketPrice == null) referenceRate("USD") else null
        val fallbackEur = if (eur?.regularMarketPrice == null) referenceRate("EUR") else null
        val fallbackJpy = if (jpy?.regularMarketPrice == null) referenceRate("JPY") else null
        val fallbackRub = if (rub?.regularMarketPrice == null) referenceRate("RUB") else null
        val fallbackGbp = if (gbp?.regularMarketPrice == null) referenceRate("GBP") else null

        val usdNow = usd?.regularMarketPrice ?: fallbackUsd
        val eurNow = eur?.regularMarketPrice ?: fallbackEur
        val goldNow = gold?.regularMarketPrice
        val silverNow = silver?.regularMarketPrice
        val jpyNow = jpy?.regularMarketPrice ?: fallbackJpy
        val rubNow = rub?.regularMarketPrice ?: fallbackRub
        val gbpNow = gbp?.regularMarketPrice ?: fallbackGbp
        val now = System.currentTimeMillis()
        val rows = mutableListOf<MarketRate>()

        fun addPair(title: String, value: Double?, previous: Double?, yahoo: Boolean) {
            if (value != null && value.isFinite() && value > 0.0) {
                rows += MarketRate(
                    title, value, "TRY", percent(value, previous),
                    if (yahoo) "Yahoo Finance • intraday" else "ExchangeRate-API • günlük referans", now
                )
            }
        }
        addPair("Dolar / TL", usdNow, usd?.previousClose, usd?.regularMarketPrice != null)
        addPair("Euro / TL", eurNow, eur?.previousClose, eur?.regularMarketPrice != null)
        addPair("Japon Yeni / TL", jpyNow, jpy?.previousClose, jpy?.regularMarketPrice != null)
        addPair("Rus Rublesi / TL", rubNow, rub?.previousClose, rub?.regularMarketPrice != null)
        addPair("Sterlin / TL", gbpNow, gbp?.previousClose, gbp?.regularMarketPrice != null)

        if (usdNow != null && goldNow != null && usdNow > 0.0 && goldNow > 0.0) {
            val gram = goldNow * usdNow / 31.1034768
            val previous = if (gold?.previousClose != null && usd?.previousClose != null)
                gold.previousClose * usd.previousClose / 31.1034768 else null
            rows += MarketRate("Gram Altın", gram, "TRY", percent(gram, previous), "Yahoo Finance • GC=F + USD/TRY", now)
        }
        if (usdNow != null && silverNow != null && usdNow > 0.0 && silverNow > 0.0) {
            val gram = silverNow * usdNow / 31.1034768
            val previous = if (silver?.previousClose != null && usd?.previousClose != null)
                silver.previousClose * usd.previousClose / 31.1034768 else null
            rows += MarketRate("Gram Gümüş", gram, "TRY", percent(gram, previous), "Yahoo Finance • SI=F + USD/TRY", now)
        }
        rows
    }

    private fun percent(current: Double, previous: Double?): Double? =
        if (previous == null || previous == 0.0 || !previous.isFinite()) null else (current / previous - 1.0) * 100.0
}
