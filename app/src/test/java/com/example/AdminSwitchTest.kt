package com.example

import com.example.data.remote.ConsoleSource
import com.example.data.remote.Server6Client
import com.example.data.remote.Server7Client
import com.example.ui.components.PremiumAccess
import com.example.ui.components.RemoteConsole
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Premium, Cinedor 6 and Cinedor 7 are on until the admin turns them off, and follow the admin's switch both ways. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AdminSwitchTest {
    private fun admin(json: String?) {
        val f = RemoteConsole::class.java.getDeclaredMethod("setConfig", com.example.data.remote.ConsoleConfig::class.java)
        f.isAccessible = true
        f.invoke(RemoteConsole, json?.let { ConsoleSource.parse(it) })
    }

    @After fun clean() { admin(null); Server6Client.allowed = false; Server7Client.allowed = false }

    @Test fun onUntilTurnedOffAndBack() {
        // What the admin panel holds today: neither switch was touched, the old lock is off.
        admin("""{"premiumSystem":{"enabled":false},"serversOn":{"server3":true}}""")
        assertTrue(PremiumAccess.systemOn); assertTrue(Server6Client.enabled); assertTrue(Server7Client.enabled)
        assertFalse(PremiumAccess.isLocked(1080)); assertTrue(PremiumAccess.isLocked(2160))
        assertFalse("the old apps' lock is left alone", RemoteConsole.config!!.premiumSystem.enabled)
        admin("""{"plans":{"enabled":false},"serversOn":{"server6":false,"server7":false}}""")
        assertFalse(PremiumAccess.systemOn); assertFalse(Server7Client.enabled); assertFalse(Server6Client.enabled); assertFalse(PremiumAccess.isLocked(2160))
        admin("""{"plans":{"enabled":true},"serversOn":{"server6":true,"server7":true}}""")
        assertTrue(PremiumAccess.systemOn); assertTrue(Server6Client.enabled); assertTrue(Server7Client.enabled)
        // The admin only changed a price: still on.
        admin("""{"plans":{"basic":30}}""")
        assertTrue(PremiumAccess.systemOn); assertEquals(30, RemoteConsole.config!!.plans.basic)
    }

    @Test fun oldGithubCopyCannotTurnPlansOn() {
        admin(ConsoleSource.backupDefaults("{}"))
        assertFalse(PremiumAccess.systemOn)
    }
}
