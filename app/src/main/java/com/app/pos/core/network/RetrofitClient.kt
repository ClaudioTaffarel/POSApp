package com.app.pos.core.network

import com.app.pos.feature.auth.data.PublicAuthApi
import com.app.pos.core.session.TokenStore
import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrl
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

class RetrofitClient(url: String, store: TokenStore) {
    private val root = url.toHttpUrl()
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(55, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .followRedirects(false)
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("Accept", "application/json").build())
        }.build()

    private fun create(http: OkHttpClient) = Retrofit.Builder().baseUrl(root)
        .client(http).addConverterFactory(
            GsonConverterFactory.create(apiJson)
        ).build()

    val publicApi = create(client)
    val access = publicApi.create(PublicAuthApi::class.java)
    val privateApi = create(client.newBuilder()
        .addInterceptor(AuthInterceptor(store, root))
        .authenticator(TokenAuthenticator(store, access))
        .addInterceptor { chain ->
            val before = store.current
            val response = chain.proceed(chain.request())
            if (before != null && response.code == 403 &&
                parseFailure(response.peekBody(65536).string())?.errorCode == "ACCOUNT_DISABLED") {
                kotlinx.coroutines.runBlocking { store.replaceIfCurrent(before, null) }
            }
            response
        }.build())
}
