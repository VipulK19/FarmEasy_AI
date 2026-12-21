package com.example.farmeasy

import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.test.platform.app.InstrumentationRegistry
import com.example.farmeasy.data.remote.KtorClientProvider
import com.example.farmeasy.data.remote.groq.GroqService
import com.example.farmeasy.data.remote.supabase.SecureSessionStore
import com.example.farmeasy.data.remote.supabase.SupabaseAuthService
import com.example.farmeasy.data.repository.AuthRepositoryImpl
import com.example.farmeasy.data.repository.ShopRepository
import com.example.farmeasy.feature.marketplace.*
import io.ktor.client.HttpClient
import io.ktor.client.engine.*
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.json
import io.ktor.util.date.GMTDate
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.jvm.javaio.toInputStream
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

class PhoneSecurityTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val app = runner.targetContext.applicationContext as FarmEasyApplication

    @Test fun packsAndBulkPricing() {
        check("500 g" in saleUnits && "250 g" in saleUnits && "kg" in saleUnits)
        val item = fields("price" to 4500, "discount" to 500, "bulk_min" to 5, "bulk_price" to 3500)
        assertEquals(8000L, item.rate(2) * 2)
        assertEquals(17500L, item.rate(5) * 5)
    }

    // An isolated noBackup directory and memory-only HTTP engine keep the installed session untouched.
    @OptIn(io.ktor.util.InternalAPI::class)
    private fun checkLogout(offline: Boolean) = runBlocking {
        val temp = File(app.cacheDir,"test-${UUID.randomUUID()}").apply { check(mkdir()) }
        val ctx = object : ContextWrapper(app) { override fun getNoBackupFilesDir() = temp }
        val store = SecureSessionStore(ctx)
        val base = "https://fixture.invalid"
        var revocations = 0
        val engine = object : HttpClientEngineBase("fixture") {
            override val config = HttpClientEngineConfig()
            override suspend fun execute(data: HttpRequestData): HttpResponseData {
                val response = when(data.url.encodedPath) {
                    "/auth/v1/token" -> """{"access_token":"fixture","refresh_token":"fixture","expires_in":3600,"user":{"id":"test"}}"""
                    "/rest/v1/farmers" -> "[]"
                    "/auth/v1/logout" -> {
                        revocations++
                        check(data.url.parameters["scope"]=="local")
                        if(offline) throw java.io.IOException("offline fixture")
                        "{}"
                    }
                    else -> error("Unexpected route")
                }
                return HttpResponseData(HttpStatusCode.OK,GMTDate(),headersOf(HttpHeaders.ContentType,"application/json"),
                    HttpProtocolVersion.HTTP_1_1,ByteReadChannel(response),callContext())
            }
        }
        val http = HttpClient(engine) { install(ContentNegotiation) { json() } }
        try {
            store.write("fixture",base)
            val auth = AuthRepositoryImpl(SupabaseAuthService(http,base,"fixture"),store)
            kotlinx.coroutines.withTimeout(8000) { auth.restore().getOrThrow() }
            assertNotNull(auth.signedInIdentity.value)
            val result = kotlinx.coroutines.withTimeout(10000) { auth.logout() }
            assertEquals(1,revocations)
            assertEquals(offline,result.isFailure)
            assertEquals(offline,auth.logoutUnconfirmed.value)
            assertNull(auth.signedInIdentity.value)
            assertNull(store.read(base))
            assertTrue(auth.authenticated { _,_-> Unit }.isFailure)
        } finally {
            store.clear()
            http.close()
            engine.close()
            temp.delete()
        }
        Unit
    }

    @Test fun signOutConfirmed() = checkLogout(false)
    @Test fun signOutOffline() = checkLogout(true)

    private suspend fun signedIn() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("liveSecurity")=="yes")
        app.auth.restore().getOrThrow()
        check(app.auth.getCurrentFarmer().value!=null) { "Sign in to run this test" }
    }

    @Test fun signedInSnapshot() = runBlocking {
        signedIn()
        val snapshot = ShopRepository(app.auth,KtorClientProvider.client).request(fields("op" to "snapshot"),null)
        check(snapshot.str("uid")==app.auth.getCurrentFarmer().value?.id)
        val products = snapshot.rows("products")
        check(products.isNotEmpty())
        check(products.all { it.str("unit") in saleUnits && it.num("bulk_min") in 2L..99L })
        runner.sendStatus(0,android.os.Bundle().apply { putString("stream","\nValidated ${products.size} listings, test checkout configured=${snapshot.yes("online")}\n") })
    }

    @Test fun advisory() = runBlocking {
        signedIn()
        val answer = GroqService(KtorClientProvider.client,app.auth)
            .getAgriculturalAdvice("How can I check soil moisture by hand? Give one simple step.","English")
        check(answer.text.isNotBlank() && !answer.isDemoResponse && !answer.text.contains("https://"))
    }

    @Test fun privatePhoto() = runBlocking {
        signedIn()
        val id=UUID.randomUUID().toString()
        val bitmap=Bitmap.createBitmap(80,80,Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.GREEN)
        val bytes=ByteArrayOutputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG,85,it)); it.toByteArray() }
        bitmap.recycle()
        val client=KtorClientProvider.client
        app.auth.authenticated { token,uid ->
            fun HttpRequestBuilder.authorize() {
                header("apikey",BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                bearerAuth(token)
            }
            val base=app.auth.projectNamespace
            val url="$base/storage/v1/object/crop-reports/$uid/$id.jpg"
            val saved=client.post("$base/functions/v1/crop-report") {
                authorize()
                header("X-Report-Id",id)
                contentType(ContentType.Image.JPEG)
                setBody(bytes)
            }
            check(saved.status.isSuccess()) { "Temporary upload status ${saved.status.value}" }
            try {
                val image=client.get(url) { authorize() }
                check(image.status.isSuccess())
                val decoded=android.graphics.BitmapFactory.decodeStream(image.bodyAsChannel().toInputStream())
                check(decoded.width==80 && decoded.height==80)
                decoded.recycle()
            } finally {
                check(client.delete(url) { authorize() }.status.isSuccess()) { "Test image removal failed" }
            }
        }.getOrThrow()
        Unit
    }
}
