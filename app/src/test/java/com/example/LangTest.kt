package com.example

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.MediaItem
import com.example.i18n.*
import com.example.ui.components.PosterCard
import com.example.ui.theme.CinePulseTheme
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

/** Choosing a language changes the app's own texts at once and stays after a restart. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w393dp-h852dp-xxhdpi")
class LangTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    @Before fun start() { ctx.getSharedPreferences("cinedor_lang", 0).edit().clear().commit(); Lang.use(ctx, null) }
    @After fun end() { start() }

    @Test fun theOpenPageChangesAtOnceAndFilmNamesStay() {
        rule.setContent { CinePulseTheme { Column(Modifier.fillMaxSize()) { Text("Downloads"); Text("Season 3"); Text("সব চ্যানেল")
            PosterCard(item = MediaItem(id = "1", title = "Home", posterUrl = ""), onClick = {}, modifier = Modifier.width(110.dp0)) } } }
        rule.onNodeWithText("Downloads").assertExists()
        rule.runOnUiThread { Lang.choose(ctx, "bn") }; rule.waitForIdle()
        rule.onNodeWithText("ডাউনলোড").assertExists(); rule.onNodeWithText("সিজন 3").assertExists(); rule.onNodeWithText("Downloads").assertDoesNotExist()
        rule.onNodeWithText("Home").assertExists()   // a film called Home
        rule.runOnUiThread { Lang.choose(ctx, "en") }; rule.waitForIdle()
        rule.onNodeWithText("Downloads").assertExists(); rule.onNodeWithText("All channels").assertExists()
    }
    private val Int.dp0 get() = androidx.compose.ui.unit.Dp(toFloat())

    @Test fun itStaysAfterARestart() {
        Lang.choose(ctx, "hi"); Lang.use(ctx, null); assertEquals("Settings", tr("Settings"))
        Lang.load(ctx); assertEquals("hi", Lang.code); assertEquals("सेटिंग", tr("Settings"))
    }

    @Test fun neverChosenMeansNothingChanges() {
        Lang.load(ctx); Lang.takeOver(ctx, "en"); assertNull(Lang.code)
        for (t in listOf("Downloads", "সব চ্যানেল", "Season 3")) assertEquals(t, tr(t))
        Lang.takeOver(ctx, "ur"); assertEquals("ur", Lang.code)
        Lang.takeOver(ctx, "fr"); assertEquals("The newer choice stays", "ur", Lang.code)
    }

    @Test fun numbersNamesAndUnknownTexts() {
        Lang.use(ctx, "bn")
        assertEquals("12টি দেখা, লিস্টে 3টি", tr("12 watched, 3 in My List")); assertEquals("মুভি ও সিরিজ · কোরিয়ান", tr("Movies & series in Korean"))
        assertEquals("\"Dune \$1\" লিস্টে রাখা হয়েছে", tr("Added \"Dune \$1\" to My List")); assertEquals("Quiet Place", tr("Quiet Place"))
        Lang.use(ctx, "ar"); assertEquals("كل القنوات", tr("সব চ্যানেল"))
    }

    /** In other languages the servers translate genres and countries, and 18+, anime and K-drama couldn't be told apart. */
    @Test fun theServersAreAlwaysAskedInEnglish() = com.example.data.model.ContentLanguage.entries.forEach { assertEquals("en", it.forServers) }

    /** Every line of both files has all its languages, and the same number of {n} and {s}. */
    @Test fun theFilesAreWhole() {
        for (f in listOf("lang.txt", "lang_bn.txt")) ctx.assets.open(f).bufferedReader().readLines().filter { it.isNotBlank() && !it.startsWith("#") }.forEach { l ->
            val c = l.split('|'); assertEquals(l, 7, c.size)
            c.forEach { x -> assertTrue(l, x.isNotEmpty()); for (p in listOf("{n}", "{s}")) assertEquals(l, c[0].split(p).size, x.split(p).size) }
        }
    }
}
