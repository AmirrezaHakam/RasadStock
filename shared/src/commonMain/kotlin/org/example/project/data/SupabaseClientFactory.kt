package org.example.project.data

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.annotations.SupabaseInternal
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.serializer.KotlinXSerializer
import io.ktor.client.plugins.HttpTimeout
import kotlinx.serialization.json.Json
import org.example.project.config.AppBuildConfig

object SupabaseClientFactory {

    @OptIn(SupabaseInternal::class)
    fun create(
        supabaseUrl: String = AppBuildConfig.SUPABASE_URL,
        supabaseAnonKey: String = AppBuildConfig.SUPABASE_ANON_KEY,
    ): SupabaseClient {
        require(supabaseUrl.isNotBlank()) { "SUPABASE_URL is not configured" }
        require(supabaseAnonKey.isNotBlank()) { "SUPABASE_ANON_KEY is not configured" }
        return createSupabaseClient(supabaseUrl, supabaseAnonKey) {
            httpConfig {
                install(HttpTimeout) {
                    requestTimeoutMillis = 20_000
                    connectTimeoutMillis = 10_000
                }
            }
            install(Auth)
            install(Postgrest) {
                serializer = KotlinXSerializer(Json {
                    ignoreUnknownKeys = true
                    coerceInputValues = true
                })
            }
        }
    }
}
