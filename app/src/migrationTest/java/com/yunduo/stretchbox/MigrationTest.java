package com.yunduo.stretchbox;

import android.content.Intent;
import android.content.Context;
import android.widget.Button;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import static com.yunduo.stretchbox.MainActivity.State.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class MigrationTest {
    @Test public void onlyOfficialYunduoIsOpened() {
        assertEquals(OLDER, MainActivity.classify(10,true));
        assertEquals(READY, MainActivity.classify(11,true));
        assertEquals(READY, MainActivity.classify(15,true));
        assertEquals(UNTRUSTED, MainActivity.classify(11,false));
        assertEquals(UNTRUSTED, MainActivity.classify(200,false));
    }

    @Test public void coldLaunchShortcutAndBackStayOnNotice() {
        Intent shortcut = new Intent("legacy.run").putExtra("moduleId", "legacy");
        MainActivity a = Robolectric.buildActivity(MainActivity.class, shortcut).setup().get();
        a.onBackPressed();
        assertFalse(a.isFinishing());
        assertNull(shadowOf(a).getNextStartedActivity());
        Button button = a.findViewById(R.id.primary);
        assertEquals(a.getString(R.string.m_get), button.getText());
        button.performClick();
        Intent i = shadowOf(a).getNextStartedActivity();
        assertEquals(Intent.ACTION_VIEW, i.getAction());
        assertEquals(MainActivity.DOWNLOAD, i.getDataString());
        assertTrue(i.hasCategory(Intent.CATEGORY_BROWSABLE));
    }

    @Test public void savedLanguageSurvivesUpgrade() {
        Context c = RuntimeEnvironment.getApplication();
        for (String[] pair : new String[][] {{"zh-Hans","立即下载云朵"},{"zh-Hant","立即下載雲朵"},{"en","Download Yunduo"}}) {
            c.getSharedPreferences("cfg",0).edit().putString("language",pair[0]).commit();
            try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
                Button b = controller.get().findViewById(R.id.primary);
                assertEquals(pair[1],b.getText());
            }
        }
    }

    @Test public void exitFinishesApp() {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        a.findViewById(R.id.exit).performClick();
        assertTrue(a.isFinishing());
    }
}
