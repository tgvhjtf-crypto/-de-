package com.yunduo.stretchbox.ui

import android.os.Looper
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.core.view.allViews
import org.junit.Assert.assertEquals
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import com.yunduo.stretchbox.data.DeviceInfo
import com.yunduo.stretchbox.data.Settings
import com.yunduo.stretchbox.i18n.AppLanguage
import com.yunduo.stretchbox.shizuku.ShizukuState
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1024dp-h640dp-land")
class NavigationTest {
    @Test fun tabletTogglesGlassAndLanguageWithoutRecreatingHost() = verifyNavigation(wide = true)

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h780dp-port")
    fun phoneKeepsBottomTabsWithAndWithoutGlass() = verifyNavigation(wide = false)

    private fun verifyNavigation(wide: Boolean) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val settings = Settings(activity)
        AppLanguage.select(activity, "zh-Hans")
        settings.setBarGlass(false)
        val service = ShizukuState()
        val device = DeviceInfo.read(activity)
        activity.setContent {
            MaterialTheme {
                MainScreen(settings, service, device, emptyList(), {}, {}, {}, {})
            }
        }
        val main = shadowOf(Looper.getMainLooper())
        // Semantics actions are invoked directly, outside Android's input dispatcher.
        // Publish pending snapshot changes before advancing the paused Robolectric looper.
        fun advance(ms: Long) {
            Snapshot.sendApplyNotifications()
            main.idleFor(Duration.ofMillis(ms))
        }
        fun tabs(): List<SemanticsNode> {
            val owner = activity.window.decorView.allViews.filterIsInstance<ViewRootForTest>().first()
            val found = mutableListOf<SemanticsNode>()
            fun visit(node: SemanticsNode) {
                if (node.config.getOrNull(SemanticsProperties.Role) == Role.Tab) found += node
                else node.children.forEach(::visit)
            }
            visit(owner.semanticsOwner.rootSemanticsNode)
            assertEquals(4, found.size)
            return found
        }
        advance(100)
        assertEquals(if (wide) 4 else 1, tabs().map { it.boundsInRoot.top }.distinct().size)
        val plain = tabs().first()
        assertEquals("首页", plain.config[SemanticsProperties.Text].single().text)
        val plainLeft = plain.boundsInRoot.left
        AppLanguage.select(activity, "en")
        settings.setBarGlass(true)
        advance(300)
        val bar = tabs()
        if (!wide) assertTrue(bar.first().boundsInRoot.left > plainLeft)
        assertTrue(bar.all { it.boundsInRoot.width > 0 && it.boundsInRoot.height > 0 })
        assertTrue(bar.zipWithNext().all { (a, b) -> a.boundsInRoot.right <= b.boundsInRoot.left })
        assertEquals(1, bar.map { it.boundsInRoot.top }.distinct().size)
        assertEquals(listOf("Home", "Display", "Crosshair", "Settings"),
            bar.map { it.config[SemanticsProperties.Text].single().text })
        for (index in listOf(1, 2, 3, 0)) {
            assertTrue(tabs()[index].config[SemanticsActions.OnClick].action!!.invoke())
            advance(400)
            val actual = tabs()
            val selected = actual.map { it.config[SemanticsProperties.Selected] }
            assertEquals("index=$index wide=$wide. Selected tabs $selected",
                List(4) { it == index }, selected)
        }
        settings.setBarGlass(false)
        advance(100)
        assertEquals(if (wide) 4 else 1, tabs().map { it.boundsInRoot.top }.distinct().size)
        assertEquals(plainLeft, tabs().first().boundsInRoot.left, 0.01f)
        controller.pause().stop().destroy()
        advance(100)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h780dp-port")
    fun choiceOpensSelectsOnceAndCloses() {
        // Popup checks its screen position each frame. Give the test a finite vsync clock.
        val paused = org.robolectric.shadows.ShadowChoreographer.isPaused()
        org.robolectric.shadows.ShadowChoreographer.setPaused(true)
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            val ratio = androidx.compose.runtime.mutableStateOf("16:9")
            var clicks = 0
            activity.setContent {
                MaterialTheme {
                    com.yunduo.stretchbox.ui.components.ChoiceRow(
                        "Ratio", "Choose aspect ratio", com.yunduo.stretchbox.ui.components.ChoiceIcon.Display,
                        listOf("16:9", "4:3"), { it == ratio.value }, { it }, { ratio.value = it; clicks++ })
                }
            }
            fun settle() {
                Snapshot.sendApplyNotifications()
                repeat(50) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(17)) }
            }
            fun nodes(role: Role): List<SemanticsNode> {
                val result = mutableListOf<SemanticsNode>()
                fun visit(node: SemanticsNode) {
                    if (node.config.getOrNull(SemanticsProperties.Role) == role) result.add(node)
                    else node.children.forEach(::visit)
                }
                for (window in android.view.inspector.WindowInspector.getGlobalWindowViews()) {
                    window.allViews.filterIsInstance<ViewRootForTest>().forEach {
                        visit(it.semanticsOwner.rootSemanticsNode)
                    }
                }
                return result
            }
            settle()
            assertTrue(nodes(Role.RadioButton).isEmpty())
            assertTrue(nodes(Role.Button).single().config[SemanticsActions.OnClick].action!!.invoke())
            settle()
            val options = nodes(Role.RadioButton)
            assertEquals(2, options.size)
            assertTrue(options.first().config[SemanticsProperties.Selected])
            assertTrue(options.last().config[SemanticsActions.OnClick].action!!.invoke())
            settle()
            assertEquals("4:3", ratio.value)
            assertEquals(1, clicks)
            assertTrue(nodes(Role.RadioButton).isEmpty())
        } finally {
            controller.pause().stop().destroy()
            org.robolectric.shadows.ShadowChoreographer.setPaused(paused)
        }
    }
}
