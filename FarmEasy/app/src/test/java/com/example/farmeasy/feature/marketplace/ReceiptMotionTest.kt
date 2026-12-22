package com.example.farmeasy.feature.marketplace

import org.junit.Assert.*
import org.junit.Test

class ReceiptMotionTest {
    private fun order(state:String="confirmed",method:String="online",paid:String="pay_test") =
        fields("status" to state,"method" to method,"paid" to paid)
    private fun payment(state:String="captured",refund:String="") =
        fields("id" to "pay_test","status" to state,"refund" to refund)

    @Test fun capturedAndConfirmed() {
        assertTrue(order().showsVerifiedReceipt(payment()))
        assertTrue(order("delivered").showsVerifiedReceipt(payment()))
    }
    @Test fun mismatchedOrMissing() {
        assertFalse(order(paid="different").showsVerifiedReceipt(payment()))
        assertFalse(order(paid="").showsVerifiedReceipt(empty))
        assertFalse(order(method="cod").showsVerifiedReceipt(payment()))
    }
    @Test fun pendingFailedAndRefunded() {
        for(state in listOf("pending","failed","cancelled","returned","expired"))
            assertFalse(order(state).showsVerifiedReceipt(payment()))
        for(state in listOf("created","authorized","failed"))
            assertFalse(order().showsVerifiedReceipt(payment(state)))
        assertFalse(order().showsVerifiedReceipt(payment(refund="processed")))
    }
}
