package com.example

import org.junit.Assert.assertEquals
import org.junit.Test

class ReleaseIdentityTest {
    @Test fun applicationIdMatchesTheOwnerReleaseIdentity() {
        assertEquals("com.lifefreshcrm.pro", BuildConfig.APPLICATION_ID)
    }
}
