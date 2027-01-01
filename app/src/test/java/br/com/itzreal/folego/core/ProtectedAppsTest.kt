package br.com.itzreal.folego.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtectedAppsTest {
    @Test fun workAppsStayProtectedEvenWithAnEmptySavedList() {
        listOf("com.termux", "com.termux.api", "moe.shizuku.privileged.api", "com.oasisfeng.island", "com.whatsapp").forEach {
            assertTrue(it, ProtectedApps.isProtected(it, ProtectedApps.WORK_ESSENTIALS))
        }
    }
    @Test fun unrelatedAppIsNotProtectedByDefault() {
        assertFalse(ProtectedApps.isProtected("org.example.reader", ProtectedApps.WORK_ESSENTIALS))
    }
}
