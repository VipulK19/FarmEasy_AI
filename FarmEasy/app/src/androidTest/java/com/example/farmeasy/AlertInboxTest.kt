package com.example.farmeasy

import androidx.test.platform.app.InstrumentationRegistry
import com.example.farmeasy.data.local.FarmEasyDatabaseHelper
import com.example.farmeasy.data.local.dao.NotificationDao
import com.example.farmeasy.domain.model.AppNotification
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class AlertInboxTest {
    @Test fun duplicateDeliveryReadStatePersistenceAndClear() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "test-inbox-${UUID.randomUUID()}.db"
        try {
            val item = AppNotification("order:1","Test","Status","Orders")
            FarmEasyDatabaseHelper(context,name).use { db ->
                val dao = NotificationDao(db)
                assertTrue(dao.addNew(item))
                dao.markAsRead(item.id)
                assertFalse(dao.addNew(item))
                assertTrue(dao.notificationsFlow.first().single().isRead)
            }
            FarmEasyDatabaseHelper(context,name).use { db ->
                val dao = NotificationDao(db)
                assertTrue(dao.notificationsFlow.first().single().isRead)
                dao.clear()
                assertTrue(dao.notificationsFlow.first().isEmpty())
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
