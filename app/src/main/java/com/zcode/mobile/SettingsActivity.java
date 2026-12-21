package com.zcode.mobile;

import android.os.Bundle;
import android.webkit.CookieManager;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;

/** Локальные настройки без JS-уведомлений и опасных bridges. */
public class SettingsActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LegacyPrivacyCleanup.run(this);
        setContentView(R.layout.activity_settings);

        SwitchCompat keepAlive = findViewById(R.id.switch_keepalive);
        SeekBar zoom = findViewById(R.id.seek_zoom);
        TextView zoomValue = findViewById(R.id.text_zoom_value);
        TextView version = findViewById(R.id.text_version);
        keepAlive.setChecked(PrefStore.keepAliveEnabled(this));

        float currentZoom = PrefStore.zoomFactor(this);
        zoom.setProgress(Math.max(0, Math.min(40, Math.round((currentZoom - 0.8f) / 0.02f))));
        zoomValue.setText(percentText(currentZoom));

        keepAlive.setOnCheckedChangeListener((buttonView, isChecked) -> {
            PrefStore.setKeepAliveEnabled(this, isChecked);
            if (isChecked) {
                SessionKeepAliveService.start(this);
            } else {
                SessionKeepAliveService.stop(this);
            }
        });

        zoom.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int value, boolean fromUser) {
                zoomValue.setText(percentText(0.8f + value * 0.02f));
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                PrefStore.setZoomFactor(SettingsActivity.this, 0.8f + seekBar.getProgress() * 0.02f);
            }
        });

        findViewById(R.id.btn_clear_cache).setOnClickListener(v ->
                new AlertDialog.Builder(this)
                        .setTitle(R.string.settings_clear_cache_confirm)
                        .setMessage(R.string.settings_clear_cache_desc)
                        .setPositiveButton(R.string.settings_clear_cache_title, (dialog, which) -> clearWebData())
                        .setNegativeButton(R.string.dialog_cancel, null)
                        .show());

        version.setText(getString(R.string.settings_version, BuildConfig.VERSION_NAME));
    }

    private static String percentText(float zoom) {
        return Math.round(zoom * 100) + "%";
    }

    private void clearWebData() {
        try {
            SessionKeepAliveService.stop(this);
            CookieManager.getInstance().removeAllCookies(ignored -> {
                // Callback означает завершение операции, а не наличие cookies.
                CookieManager.getInstance().flush();
                WebStorage.getInstance().deleteAllData();
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    WebView webView = new WebView(this);
                    webView.clearCache(true);
                    webView.clearHistory();
                    webView.loadUrl("about:blank");
                    webView.destroy();
                    Toast.makeText(this, R.string.settings_cleared_toast, Toast.LENGTH_SHORT).show();
                });
            });
        } catch (Exception e) {
            Toast.makeText(this, R.string.settings_clear_failed, Toast.LENGTH_LONG).show();
        }
    }
}
