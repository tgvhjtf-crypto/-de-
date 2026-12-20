package com.yunduo.stretchbox.ui

import android.os.Looper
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
        val service = ShizukuState()
        val device = DeviceInfo.read(activity)
        activity.setContent {
            MaterialTheme {
                MainScreen(settings, service, device, emptyList(), {}, {}, {}, {})
            }
        }
        val main = shadowOf(Looper.getMainLooper())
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
        main.idleFor(Duration.ofMillis(100))
        assertEquals(if (wide) 4 else 1, tabs().map { it.boundsInRoot.top }.distinct().size)
        AppLanguage.select(activity, "en")
        settings.setBarGlass(true)
        main.idleFor(Duration.ofMillis(300))
        val bar = tabs()
        assertTrue(bar.all { it.boundsInRoot.width > 0 && it.boundsInRoot.height > 0 })
        assertTrue(bar.zipWithNext().all { (a, b) -> a.boundsInRoot.right <= b.boundsInRoot.left })
        assertEquals(1, bar.map { it.boundsInRoot.top }.distinct().size)
        assertEquals(listOf("Home", "Display", "Crosshair", "Settings"),
            bar.map { it.config[SemanticsProperties.Text].single().text })
        for (index in listOf(1, 2, 3, 0)) {
            assertTrue(tabs()[index].config[SemanticsActions.OnClick].action!!.invoke())
            main.idleFor(Duration.ofMillis(400))
            assertTrue(tabs()[index].config[SemanticsProperties.Selected])
        }
        settings.setBarGlass(false)
        main.idleFor(Duration.ofMillis(100))
        assertEquals(if (wide) 4 else 1, tabs().map { it.boundsInRoot.top }.distinct().size)
        controller.pause().stop().destroy()
    }
}
