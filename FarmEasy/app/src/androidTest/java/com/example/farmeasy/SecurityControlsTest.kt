package com.example.farmeasy

import androidx.test.platform.app.InstrumentationRegistry
import com.example.farmeasy.data.local.FarmEasyDatabaseHelper
import com.example.farmeasy.data.local.dao.ChatDao
import com.example.farmeasy.data.local.dao.SoilDao
import com.example.farmeasy.domain.model.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.util.UUID
import java.security.KeyStore

class SecurityControlsTest {
    @Test fun upgradeAndReopen() = runBlocking {
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val name="security-test-"+UUID.randomUUID()+".db"
        val text="Synthetic crop question"
        try {
            ctx.openOrCreateDatabase(name,0,null).use { db ->
                db.execSQL("CREATE TABLE chat_messages(id TEXT,sender TEXT,text TEXT,timestamp INTEGER,language TEXT,isDemoResponse INTEGER)")
                db.execSQL("INSERT INTO chat_messages VALUES ('one','USER',?,1,'English',0)",arrayOf(text))
                db.execSQL("CREATE TABLE soil_assessment(id TEXT)")
                db.version=2
            }
            FarmEasyDatabaseHelper(ctx,name).use { helper ->
                check(ChatDao(helper).messagesFlow.first().single().text==text)
                val soil=SoilAssessment(parameters=SoilParameters(6.5,1.0,2.0,3.0),fertilityScore=50,
                    fertilityClass="Medium",fertilizerRecommendation="Test record",recommendedCrops=listOf("Rice"))
                SoilDao(helper).insert(soil)
                val db=helper.readableDatabase
                db.rawQuery("select payload from private_records where kind='chat'",null).use {
                    check(it.moveToFirst())
                    val data=it.getString(0)
                    check(!data.contains(text))
                    check(runCatching { helper.vault.open("chat/another",data) }.isFailure)
                }
                check(!ctx.getDatabasePath(name).readBytes().decodeToString().contains(text))
            }
            FarmEasyDatabaseHelper(ctx,name).use { helper ->
                check(ChatDao(helper).messagesFlow.first().single().text==text)
                check(SoilDao(helper).historyFlow.first().single().parameters.ph==6.5)
                ChatDao(helper).clear()
                check(ChatDao(helper).messagesFlow.first().isEmpty())
            }
        } finally {
            ctx.deleteDatabase(name)
            KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry("farmeasy-local-v1-$name")
        }
        Unit
    }
}
