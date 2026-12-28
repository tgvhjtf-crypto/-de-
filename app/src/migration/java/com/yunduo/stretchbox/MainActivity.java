package com.yunduo.stretchbox;

import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/** The only Toolbox activity. Old pinned shortcuts also resolve here. */
public final class MainActivity extends Activity {
    static final String TARGET = "io.axis.play";
    static final String DOWNLOAD = "https://gh-proxy.com/https://github.com/tgvhjtf-crypto/Axis/releases/download/v1.0.0/Axis-1.0.0-universal.apk";
    static final String CERT = "c0083aa112595aee21d70a0e7ffbd95fef13ed5be02b378dfef2560df0678773";
    private static final byte[] DIGEST = new byte[32];
    static {
        for (int i = 0; i < DIGEST.length; i++)
            DIGEST[i] = (byte) Integer.parseInt(CERT.substring(i * 2, i * 2 + 2), 16);
    }

    enum State { MISSING, OLDER, READY, UNTRUSTED }
    static State classify(long code, boolean signed) {
        if (!signed) return State.UNTRUSTED;
        return code >= 11 ? State.READY : State.OLDER;
    }

    private State state() {
        PackageManager pm = getPackageManager();
        try {
            long code = pm.getPackageInfo(TARGET, 0).getLongVersionCode();
            return classify(code, pm.hasSigningCertificate(TARGET, DIGEST, PackageManager.CERT_INPUT_SHA256));
        } catch (PackageManager.NameNotFoundException e) {
            return State.MISSING;
        } catch (SecurityException e) {
            return State.UNTRUSTED;
        }
    }

    @Override protected void attachBaseContext(Context base) {
        String language = base.getSharedPreferences("cfg", MODE_PRIVATE).getString("language", "system");
        if ("en".equals(language) || "zh-Hans".equals(language) || "zh-Hant".equals(language)) {
            Configuration c = new Configuration(base.getResources().getConfiguration());
            c.setLocale(Locale.forLanguageTag(language));
            base = base.createConfigurationContext(c);
        }
        super.attachBaseContext(base);
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setContentView(R.layout.migration);
        View card = findViewById(R.id.card);
        float density = getResources().getDisplayMetrics().density;
        if (getResources().getConfiguration().screenWidthDp > 500)
            card.getLayoutParams().width = Math.round(460 * density);
        findViewById(R.id.exit).setOnClickListener(v -> finishAndRemoveTask());
        findViewById(R.id.primary).setOnClickListener(v -> proceed());
    }

    @Override protected void onResume() {
        super.onResume();
        show(state());
    }

    private void show(State state) {
        Button primary = findViewById(R.id.primary);
        primary.setText(state == State.READY ? R.string.m_open : R.string.m_get);
        TextView note = findViewById(R.id.note);
        note.setText(state == State.UNTRUSTED ? R.string.m_conflict :
                state == State.OLDER ? R.string.m_older : R.string.m_note);
    }

    private void proceed() {
        State now = state();
        show(now);
        if (now == State.READY) {
            try {
                Intent launch = getPackageManager().getLaunchIntentForPackage(TARGET);
                if (launch != null && launch.getComponent() != null &&
                        TARGET.equals(launch.getComponent().getPackageName())) {
                    startActivity(launch);
                    finishAndRemoveTask();
                    return;
                }
            } catch (ActivityNotFoundException | SecurityException ignored) {
                // Application changed while visible.
            }
            ((TextView)findViewById(R.id.note)).setText(R.string.m_failed);
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(DOWNLOAD))
                    .addCategory(Intent.CATEGORY_BROWSABLE));
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            ClipboardManager clipboard = getSystemService(ClipboardManager.class);
            if (clipboard != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText("Yunduo", DOWNLOAD));
                Toast.makeText(this, R.string.m_copied, Toast.LENGTH_SHORT).show();
            }
            ((TextView)findViewById(R.id.note)).setText(DOWNLOAD);
        }
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        // Stay on the notice. Exit remains available, as do system Home and Recents.
    }
}
