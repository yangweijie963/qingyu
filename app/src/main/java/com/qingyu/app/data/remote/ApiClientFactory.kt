package com.qingyu.app.data.remote

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.concurrent.TimeUnit

object ApiClientFactory {
    val moshi: Moshi = Moshi.Builder()
        .add(KotlinJsonAdapterFactory())
        .build()

    fun httpClient(): OkHttpClient {
        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        }
        return OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(45, TimeUnit.SECONDS)
            .addInterceptor(logging)
            .build()
    }

    fun createApi(baseUrl: String, client: OkHttpClient = httpClient()): QingyuApi {
        val normalized = baseUrl.trim().trimEnd('/') + "/"
        return Retrofit.Builder()
            .baseUrl(normalized)
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(QingyuApi::class.java)
    }

    fun chineseNetworkError(t: Throwable): String {
        val msg = t.message.orEmpty()
        return when {
            msg.contains("Failed to connect", true) ||
                msg.contains("Unable to resolve host", true) ||
                msg.contains("timeout", true) ||
                msg.contains("Connection refused", true) ->
                "无法连接服务器，请检查后端地址与网络（模拟器默认 http://10.0.2.2:8000）"
            msg.contains("401") || msg.contains("Unauthorized", true) ->
                "登录已过期，请重新登录"
            msg.contains("403") -> "没有权限执行该操作"
            msg.contains("404") -> "资源不存在或已被移除"
            msg.contains("HTTP 5") -> "服务器开小差了，请稍后再试"
            else -> msg.ifBlank { "网络请求失败，请稍后重试" }
        }
    }
}
