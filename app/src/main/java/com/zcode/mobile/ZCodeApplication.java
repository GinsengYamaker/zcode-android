package com.zcode.mobile;

import android.app.Application;
import android.webkit.WebView;

/** Глобальные privacy-настройки до создания первого WebView. */
public class ZCodeApplication extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        // Должно выполниться до inflate WebView: иначе debug socket уже создан.
        WebView.setWebContentsDebuggingEnabled(false);
    }
}
