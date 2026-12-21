package com.zcode.mobile;

import android.app.NotificationManager;
import android.content.Context;

/** Удаляет следы функций, которые больше не должны обрабатывать личные данные. */
final class LegacyPrivacyCleanup {

    private static final String LEGACY_TASK_CHANNEL = "zcode_task_notifications";

    private LegacyPrivacyCleanup() {
    }

    static void run(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager != null) {
            // Удаление канала также убирает старые уведомления с текстом задач.
            manager.deleteNotificationChannel(LEGACY_TASK_CHANNEL);
        }
    }
}
