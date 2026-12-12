package com.example.farmeasy

import com.example.farmeasy.data.remote.supabase.authFailure
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthFailureTest {
    @Test fun unconfirmedAccountHasInstructions() {
        assertTrue(authFailure(400, "/token", "email_not_confirmed").contains("confirmation link"))
    }

    @Test fun deliveryFailuresAreSpecific() {
        assertTrue(authFailure(422, "/otp", "sms_send_failed").contains("SMS"))
        assertTrue(authFailure(500, "/resend?redirect_to=test", null).contains("confirmation email"))
        assertTrue(authFailure(429, "/signup?redirect_to=test", null).contains("wait"))
    }
}
