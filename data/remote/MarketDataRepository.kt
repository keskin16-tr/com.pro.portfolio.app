package com.portfolio.app.data.remote

import android.content.Context
import com.portfolio.app.data.local.AssetEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class PriceQuote(
    val symbol: String,
    val price: Double,
    val currency: String,
    val source: String,
    val updatedAt: Long = System.currentTimeMillis()
)

class MarketDataRepository(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences("market_data_settings", Context.MODE_PRIVATE)
    private fun coinGeckoApiKey(): String? = preferences.getString("coingecko_demo_api_key", null)?.trim()?.takeIf { it.isNotEmpty() }
    private data class FxCache(val rates: Map<String, Double>, val expiresAt: Long)
    private val fxCache = mutableMapOf<String, FxCache>()

    /**
     * Refreshes a portfolio in batches: CoinGecko is queried once per quote currency and
     * Binance's public ticker table is downloaded at most once for missing/ Binance-first coins.
     * This avoids one CoinGecko HTTP request per holding and greatly reduces 429 responses.
     */
    suspend fun fetchQuotes(assets: List<AssetEntity>): Map<Long, PriceQuote> = withContext(Dispatchers.IO) {
        val output = linkedMapOf<Long, PriceQuote>()
        val automatic = assets.filter { !it.priceSource.equals("MANUAL", true) }
        val crypto = automatic.filter { isCrypto(it) }
        val geckoQuotes = mutableMapOf<Long, PriceQuote>()

        crypto.groupBy { geckoCurrency(it.currency) }.forEach { (vsCurrency, rows) ->
            val idsByAsset = rows.mapNotNull { asset -> coinId(asset)?.let { asset.id to it } }
            if (idsByAsset.isNotEmpty()) {
                val ids = idsByAsset.map { it.second }.distinct().joinToString(",")
                val response = runCatching {
                    CoinGeckoApiService.instance.getCryptoPrices(ids, vsCurrency, coinGeckoApiKey())
                }.getOrNull().orEmpty()
                idsByAsset.forEach { (assetId, id) ->
                    val price = response[id]?.get(vsCurrency)
                    if (price != null && price.isFinite() && price > 0.0) {
                        val asset = rows.first { it.id == assetId }
                        geckoQuotes[assetId] = PriceQuote(
                            asset.marketSymbol.ifBlank { asset.ticker }, price,
                            asset.currency, if (asset.currency.equals("USDT", true)) "CoinGecko (USD referans)" else "CoinGecko"
                        )
                    }
                }
            }
        }

        val binanceNeeded = crypto.any { asset ->
            asset.priceSource.equals("BINANCE", true) || geckoQuotes[asset.id] == null
        }
        val binancePrices = if (binanceNeeded) loadBinancePrices() else emptyMap()
        var usdTry: Double? = null

        crypto.forEach { asset ->
            val gecko = geckoQuotes[asset.id]
            val binanceFirst = asset.priceSource.equals("BINANCE", true)
            val binance = if (binanceNeeded && (binanceFirst || gecko == null)) {
                if (asset.currency.equals("TRY", true) && usdTry == null) usdTry = fetchFxRate("USD", "TRY")
                binanceQuote(asset, binancePrices, usdTry)
            } else null
            val selected = if (binanceFirst) binance ?: gecko else gecko ?: binance
            if (selected != null) output[asset.id] = selected
        }

        automatic.filterNot { isCrypto(it) }.forEach { asset ->
            val quote = runCatching { fetchNonCryptoQuote(asset) }.getOrNull()
            if (quote != null && quote.price.isFinite() && quote.price > 0.0) output[asset.id] = quote
        }
        output
    }

    suspend fun fetchQuote(asset: AssetEntity): PriceQuote? =
        fetchQuotes(listOf(asset))[asset.id]

    private fun isCrypto(asset: AssetEntity): Boolean {
        val category = asset.category.trim().uppercase()
        return category in setOf("CRYPTO", "KRIPTO", "KRİPTO") ||
            asset.priceSource.equals("COINGECKO", true) ||
            asset.priceSource.equals("BINANCE", true) ||
            coinId(asset) != null
    }

    private suspend fun fetchNonCryptoQuote(asset: AssetEntity): PriceQuote? {
        val category = asset.category.trim().uppercase()
        val source = asset.priceSource.trim().uppercase()
        if (category in setOf("FX", "FOREX", "CURRENCY", "DOVIZ", "DÖVİZ") ||
            asset.ticker.trim().uppercase() in setOf("USD", "EUR", "GBP", "JPY", "RUB") &&
            asset.currency.equals("TRY", true)) {
            return fetchFx(asset)
        }
        if (category in setOf("COMMODITY", "GOLD", "SILVER", "METAL", "KIYMETLI_MADEN")) {
            return fetchMetal(asset)
        }
        return when (source) {
            "FRANKFURTER" -> fetchFx(asset) ?: fetchYahoo(asset)
            "YAHOO_FINANCE", "AUTO", "" -> fetchYahoo(asset)
            else -> fetchYahoo(asset)
        }
    }

    private suspend fun fetchYahoo(asset: AssetEntity, forceFxPair: Boolean = false): PriceQuote? {
        val rawSymbol = asset.marketSymbol.ifBlank {
            when (asset.category.trim().uppercase()) {
                "STOCK", "BIST", "HISSE" -> asset.ticker.uppercase().removeSuffix(".IS") + ".IS"
                else -> asset.ticker.uppercase()
            }
        }
        val isFx = forceFxPair || asset.category.equals("FX", true) ||
            (asset.ticker.uppercase() in setOf("USD", "EUR", "GBP", "JPY", "RUB") && asset.currency.equals("TRY", true))
        val normalizedPair = rawSymbol.replace("/", "").replace("-", "")
        val symbol = if (isFx && !rawSymbol.endsWith("=X") && !rawSymbol.contains("=")) {
            (if (normalizedPair.endsWith(asset.currency.uppercase())) normalizedPair
            else normalizedPair + asset.currency.uppercase()) + "=X"
        } else rawSymbol
        val meta = YahooFinanceApiService.instance.getStockPrice(symbol).chart?.result?.firstOrNull()?.meta ?: return null
        val price = meta.regularMarketPrice?.takeIf { it.isFinite() && it > 0.0 } ?: return null
        val quoteCurrency = meta.currency ?: asset.currency
        if (!quoteCurrency.equals(asset.currency, true)) return null
        return PriceQuote(symbol, price, quoteCurrency, "Yahoo Finance")
    }

    private suspend fun fetchMetal(asset: AssetEntity): PriceQuote? {
        val metalText = (asset.ticker + " " + asset.name).uppercase()
        val silver = metalText.contains("AG") || metalText.contains("GUMUS") || metalText.contains("GÜMÜŞ") || metalText.contains("SILVER") || metalText.contains("XAG")
        val symbol = if (silver) "SI=F" else "GC=F"
        val metalMeta = YahooFinanceApiService.instance.getStockPrice(symbol).chart?.result?.firstOrNull()?.meta ?: return null
        val ouncePrice = metalMeta.regularMarketPrice?.takeIf { it.isFinite() && it > 0.0 } ?: return null
        val gramUsd = ouncePrice / 31.1034768
        val finalPrice = when (asset.currency.uppercase()) {
            "USD", "USDT" -> gramUsd
            "TRY" -> gramUsd * (fetchFxRate("USD", "TRY") ?: return null)
            else -> gramUsd * (fetchFxRate("USD", asset.currency) ?: return null)
        }
        return PriceQuote(asset.marketSymbol.ifBlank { symbol }, finalPrice, asset.currency, "Yahoo Finance • ons/gram dönüşümü")
    }

    private suspend fun fetchFx(asset: AssetEntity): PriceQuote? {
        val pair = asset.marketSymbol.ifBlank { asset.ticker }.uppercase()
            .replace("=X", "").replace("/", "_").replace("-", "_")
        val parts = if (pair.contains("_")) pair.split("_") else {
            val quoteCode = asset.currency.uppercase()
            if (pair.endsWith(quoteCode) && pair.length > quoteCode.length)
                listOf(pair.dropLast(quoteCode.length), quoteCode)
            else listOf(pair, quoteCode)
        }
        val base = parts.getOrNull(0)?.takeIf { it.isNotBlank() } ?: return null
        val quote = parts.getOrNull(1)?.takeIf { it.isNotBlank() } ?: asset.currency.uppercase()
        if (!quote.equals(asset.currency, true) || base == quote) return null

        // Yahoo is the intraday source; reference-rate providers are resilient fallbacks.
        runCatching { fetchYahoo(asset, true) }.getOrNull()?.let { return it }
        val frankfurter = runCatching {
            FrankfurterApiService.instance.getExchangeRates(base, quote).rates[quote]
        }.getOrNull()?.takeIf { it.isFinite() && it > 0.0 }
        if (frankfurter != null) return PriceQuote(pair, frankfurter, quote, "Frankfurter • referans")
        val openRate = fetchFxRate(base, quote) ?: return null
        return PriceQuote(pair, openRate, quote, "ExchangeRate-API • günlük referans")
    }

    private suspend fun fetchFxRate(base: String, quote: String): Double? {
        val normalizedBase = base.uppercase()
        val normalizedQuote = quote.uppercase()
        if (normalizedBase == normalizedQuote) return 1.0

        // First try the intraday Yahoo quote for common pairs.
        val yahooSymbol = normalizedBase + normalizedQuote + "=X"
        val yahoo = runCatching {
            val meta = YahooFinanceApiService.instance.getStockPrice(yahooSymbol).chart?.result?.firstOrNull()?.meta
            if (meta?.currency.equals(normalizedQuote, true)) meta?.regularMarketPrice else null
        }.getOrNull()?.takeIf { it.isFinite() && it > 0.0 }
        if (yahoo != null) return yahoo

        val now = System.currentTimeMillis()
        val cached = fxCache[normalizedBase]
        val rates = if (cached != null && now < cached.expiresAt) cached.rates else {
            val fresh = runCatching { ExchangeRateApiService.instance.latest(normalizedBase) }.getOrNull()
            if (fresh?.result != "success" || !fresh.base_code.equals(normalizedBase, true)) return null
            val expiry = (fresh.time_next_update_unix ?: (now / 1000L + 21_600L)) * 1000L
            fxCache[normalizedBase] = FxCache(fresh.rates, expiry)
            fresh.rates
        }
        return rates[normalizedQuote]?.takeIf { it.isFinite() && it > 0.0 }
    }

    private suspend fun loadBinancePrices(): Map<String, Double> {
        val rows = runCatching { BinanceApiService.instance.allPrices() }
            .recoverCatching { BinanceApiService.fallback.allPrices() }
            .getOrNull().orEmpty()
        return rows.mapNotNull { row ->
            row.price.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }?.let { row.symbol.uppercase() to it }
        }.toMap()
    }

    private suspend fun binanceQuote(
        asset: AssetEntity,
        prices: Map<String, Double>,
        usdTry: Double?
    ): PriceQuote? {
        val requested = asset.marketSymbol.ifBlank { asset.ticker }.uppercase()
            .replace("/", "").replace("-", "").removeSuffix("=X")
        val base = requested.removeSuffix("USDT").removeSuffix("USDC").removeSuffix("USD").removeSuffix("TRY")
            .ifBlank { asset.ticker.uppercase() }
        val explicitPair = requested.takeIf { it.endsWith("USDT") || it.endsWith("USDC") || it.endsWith("USD") || it.endsWith("TRY") }
        val pair = explicitPair ?: base + "USDT"
        val raw = prices[pair]
        if (raw != null) {
            return when (asset.currency.uppercase()) {
                "USDT", "USD" -> PriceQuote(pair, raw, asset.currency, "Binance Spot")
                "TRY" -> {
                    val converted = if (pair.endsWith("TRY")) raw else raw * (usdTry ?: return null)
                    PriceQuote(pair, converted, "TRY", "Binance Spot • USD/TRY dönüşümü")
                }
                else -> null
            }
        }
        if (asset.currency.equals("TRY", true)) {
            val usdt = prices[base + "USDT"] ?: return null
            return PriceQuote(base + "USDT", usdt * (usdTry ?: return null), "TRY", "Binance Spot • USD/TRY dönüşümü")
        }
        return null
    }

    private fun geckoCurrency(currency: String): String =
        if (currency.equals("USDT", true)) "usd" else currency.lowercase()

    private fun coinId(asset: AssetEntity): String? {
        val ticker = asset.ticker.trim().uppercase()
        val market = asset.marketSymbol.trim().lowercase()
        val known = cryptoId(ticker)
        if (known != null) return known
        if (market.isNotBlank() && !market.contains("/") && !market.contains("-") &&
            !market.endsWith("USDT") && !market.endsWith("USD")) return market
        return cryptoId(market.substringBefore("/").substringBefore("-").uppercase())
    }

    private fun cryptoId(ticker: String): String? = when (ticker.trim().uppercase()) {
        "BTC", "BTCUSDT", "BITCOIN" -> "bitcoin"
        "ETH", "ETHUSDT", "ETHEREUM" -> "ethereum"
        "BNB", "BINANCECOIN" -> "binancecoin"
        "SOL" -> "solana"; "XRP", "RIPPLE" -> "ripple"; "ADA" -> "cardano"
        "DOGE", "DOGECOIN" -> "dogecoin"; "AVAX" -> "avalanche-2"; "DOT" -> "polkadot"
        "LINK" -> "chainlink"; "TRX", "TRON" -> "tron"; "LTC" -> "litecoin"
        "SHIB" -> "shiba-inu"; "TON" -> "the-open-network"; "USDT", "TETHER" -> "tether"
        "PAXG" -> "pax-gold"; "TWT" -> "trust-wallet-token"; "MANA" -> "decentraland"
        "POL", "MATIC" -> "polygon-ecosystem-token"; "PEPE" -> "pepe"; "RVN" -> "ravencoin"
        "NOT" -> "notcoin"; "FDUSD" -> "first-digital-usd"; "CHZ" -> "chiliz"
        "BEL" -> "bella-protocol"; "CYBER" -> "cyberconnect"; "SLP" -> "smooth-love-potion"
        "LUNA" -> "terra-luna"; "ZEC" -> "zcash"; "CRO" -> "crypto-com-chain"
        "HMSTR" -> "hamster-kombat"; "SXP", "SOLAR" -> "solar"; "DOGS" -> "dogs-2"
        "GRAM" -> "gram"; "ATOM" -> "cosmos"; "NEAR" -> "near"; "APT" -> "aptos"
        "ARB" -> "arbitrum"; "OP" -> "optimism"; "INJ" -> "injective-protocol"
        "ETC" -> "ethereum-classic"; "BCH" -> "bitcoin-cash"; "FIL" -> "filecoin"
        "ICP" -> "internet-computer"; "SUI" -> "sui"; "SEI" -> "sei-network"
        "FET" -> "artificial-superintelligence-alliance"; "RENDER" -> "render-token"
        "WIF" -> "dogwifcoin"; "BONK" -> "bonk"; "FLOKI" -> "floki"
        "AAVE" -> "aave"; "UNI" -> "uniswap"; "XLM" -> "stellar"
        "XMR" -> "monero"; "VET" -> "vechain"; "ALGO" -> "algorand"
        "EOS" -> "eos"; "XTZ" -> "tezos"; "GRT" -> "the-graph"
        "SAND" -> "the-sandbox"; "MKR" -> "maker"; "RUNE" -> "thorchain"
        else -> null
    }
}
