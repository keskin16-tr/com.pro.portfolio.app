package com.portfolio.app.data.remote

import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query

interface CoinGeckoApiService {
    @GET("api/v3/simple/price")
    suspend fun getCryptoPrices(
        @Query("ids") ids: String,
        @Query("vs_currencies") vsCurrencies: String = "try",
        @Header("x-cg-demo-api-key") demoApiKey: String? = null
    ): Map<String, Map<String, Double>>

    companion object {
        val instance: CoinGeckoApiService by lazy {
            Retrofit.Builder()
                .baseUrl("https://api.coingecko.com/")
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(CoinGeckoApiService::class.java)
        }
    }
}
