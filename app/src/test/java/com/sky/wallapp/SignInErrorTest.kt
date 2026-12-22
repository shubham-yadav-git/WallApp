package com.sky.wallapp

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SignInErrorTest {

    @Test fun `closing the account picker is not an error`() {
        assertFalse(isSignInSetupError("activity is cancelled by the user."))
        assertFalse(isSignInSetupError("[16] Cancelled by user."))
        assertFalse(isSignInSetupError(null))
    }

    @Test fun `a status code means the sign-in setup is wrong`() {
        assertTrue(isSignInSetupError("[16] Account reauth failed."))
        assertTrue(isSignInSetupError("[28444] Developer console is not set up correctly."))
    }
}
