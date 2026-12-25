package com.example

import com.example.ui.components.AppSettings
import com.example.ui.components.MiniPlayer
import com.example.ui.components.PipState
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/** The PiP button opens Android's floating window; only Back opens the bar over the menu. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PipButtonTest {
    @Before @After fun reset() = with(PipState) {
        inAppMini = false; inPip = false; videoPlaying = false; miniAllowed = true; togglePlay = null; watching = null; pip(true)
    }
    private fun pip(on: Boolean) = AppSettings.setPip(androidx.test.core.app.ApplicationProvider.getApplicationContext(), on)
    private fun app() = Robolectric.buildActivity(MainActivity::class.java).create().get()

    @Test fun buttonOpensTheFloatingWindow() {
        val a = app(); PipState.requestPip!!.invoke()
        assertTrue(a.isInPictureInPictureMode); assertFalse(PipState.inAppMini)
    }

    @Test fun backOpensTheBar() {
        val a = app(); PipState.togglePlay = {}; PipState.watching = { true }
        assertTrue(MiniPlayer.leave())
        assertTrue(PipState.inAppMini); assertFalse(a.isInPictureInPictureMode)
    }

    @Test fun adultVideosHaveNoWindowAndARefusalIsExplained() {
        val a = app(); PipState.miniAllowed = false; PipState.requestPip!!.invoke()
        assertFalse(a.isInPictureInPictureMode); assertFalse(PipState.inAppMini)
        PipState.miniAllowed = true; pip(false); PipState.requestPip!!.invoke()
        assertFalse(a.isInPictureInPictureMode); assertNotNull(ShadowToast.getLatestToast())
    }
}
