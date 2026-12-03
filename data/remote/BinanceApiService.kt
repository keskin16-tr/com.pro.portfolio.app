package com.portfolio.app.data.remote

import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query

data class BinanceTickerPrice(
    val symbol: String,
    val price: String
)

/** Public, unauthenticated spot market data. The all-symbol response is downloaded once per refresh cycle. */
interface BinanceApiService {
    @GET("api/v3/ticker/price")
    suspend fun allPrices(): List<BinanceTickerPrice>

    @GET("api/v3/ticker/price")
    suspend fun price(@Query("symbol") symbol: String): BinanceTickerPrice

    companion object {
        val instance: BinanceApiService by lazy {
            Retrofit.Builder()
                .baseUrl("https://data-api.binance.vision/")
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(BinanceApiService::class.java)
        }
        val fallback: BinanceApiService by lazy {
            Retrofit.Builder()
                .baseUrl("https://api.binance.com/")
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(BinanceApiService::class.java)
        }
    }
}
