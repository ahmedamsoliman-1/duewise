package com.duewise.app.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import coil.ImageLoader
import com.duewise.app.BuildConfig
import com.duewise.app.data.api.AuthInterceptor
import com.duewise.app.data.api.DuewiseApi
import com.duewise.app.data.api.MfaCookieStore
import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import java.util.concurrent.TimeUnit
import javax.inject.Named
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @Singleton
    fun json(): Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
        isLenient = true
    }

    @Provides
    @Singleton
    fun dataStore(@ApplicationContext context: Context): DataStore<Preferences> = PreferenceDataStoreFactory.create(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        produceFile = { context.preferencesDataStoreFile("duewise_preferences") },
    )

    @Provides
    @Singleton
    fun okHttp(cookies: MfaCookieStore): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(AuthInterceptor())
        .cookieJar(cookies)
        // Never add HTTP logging: auth tokens, MFA cookies and family records are sensitive.
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .callTimeout(45, TimeUnit.SECONDS)
        .build()

    /** Signed storage uploads/downloads must not receive Duewise authorization headers. */
    @Provides
    @Singleton
    @Named("media")
    fun mediaHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .callTimeout(120, TimeUnit.SECONDS)
        .build()

    @Provides
    @Singleton
    fun imageLoader(@ApplicationContext context: Context, @Named("media") client: OkHttpClient): ImageLoader =
        ImageLoader.Builder(context).okHttpClient(client).build()

    @OptIn(ExperimentalSerializationApi::class)
    @Provides
    @Singleton
    fun api(client: OkHttpClient, json: Json): DuewiseApi {
        val configured = BuildConfig.API_BASE_URL.trimEnd('/')
        check(BuildConfig.DEBUG || configured.startsWith("https://")) { "Release Duewise API must use HTTPS." }
        return Retrofit.Builder()
            .baseUrl("$configured/")
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(DuewiseApi::class.java)
    }
}
