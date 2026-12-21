package com.example.farmeasy

import android.app.Application
import com.example.farmeasy.data.local.FarmEasyDatabaseHelper
import com.example.farmeasy.data.remote.KtorClientProvider
import com.example.farmeasy.data.remote.supabase.SecureSessionStore
import com.example.farmeasy.data.remote.supabase.SupabaseAuthService
import com.example.farmeasy.data.repository.AuthRepositoryImpl
import com.example.farmeasy.di.DefaultAppContainer
import com.example.farmeasy.domain.model.Farmer
import java.security.MessageDigest

class FarmEasyApplication : Application() {
    val auth by lazy {
        AuthRepositoryImpl(
            SupabaseAuthService(KtorClientProvider.client, BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_PUBLISHABLE_KEY),
            SecureSessionStore(this)
        )
    }

    private var active: Pair<String, DefaultAppContainer>? = null
    @Synchronized fun containerFor(farmer: Farmer): DefaultAppContainer {
        val scope = "${auth.projectNamespace}/${farmer.id}"
        active?.takeIf { it.first == scope }?.let { return it.second }
        val fingerprint = MessageDigest.getInstance("SHA-256").digest(scope.toByteArray())
            .joinToString("") { "%02x".format(it) }
        val database = if (farmer.isDemoUser) FarmEasyDatabaseHelper.DATABASE_NAME else "farmeasy_$fingerprint.db"
        return DefaultAppContainer(this, auth, database, farmer.isDemoUser).also { active = scope to it }
    }
    @Synchronized fun releaseContainer() { active = null }
}
