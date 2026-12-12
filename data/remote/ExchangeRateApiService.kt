package com.portfolio.app.data.remote

import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path

data class ExchangeRateApiResponse(
    val result: String?,
    val base_code: String?,
    val time_last_update_unix: Long?,
    val time_next_update_unix: Long?,
    val rates: Map<String, Double> = emptyMap()
)

/** Keyless daily reference rates. Cache by base currency; do not poll more often than necessary. */
interface ExchangeRateApiService {
    @GET("v6/latest/{baseCode}")
    suspend fun latest(@Path("baseCode") baseCode: String): ExchangeRateApiResponse

    companion object {
        val instance: ExchangeRateApiService by lazy {
            Retrofit.Builder()
                .baseUrl("https://open.er-api.com/")
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(ExchangeRateApiService::class.java)
        }
    }
}
