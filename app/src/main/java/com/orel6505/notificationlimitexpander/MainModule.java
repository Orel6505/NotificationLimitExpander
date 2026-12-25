package com.orel6505.notificationlimitexpander;

import android.util.Log;

import io.github.libxposed.api.XposedModule;

public class MainModule extends XposedModule {
    static final String TAG = "NotifLimitExpander";

    /** AOSP's NotificationChildrenContainer.NUMBER_OF_CHILDREN_WHEN_CHILDREN_EXPANDED. */
    static final int STOCK_LIMIT = 8;

    /** Android itself caps each app at 50 notifications, so a higher value has little effect. */
    static final int NEW_LIMIT = 50;

    @Override
    public void onPackageReady(PackageReadyParam param) {
        switch (param.getPackageName()) {
            case "com.android.systemui" -> hookSystemUi(param.getClassLoader());
            case WhatsAppHooks.PACKAGE -> hookWhatsApp(param.getClassLoader(), param.getApplicationInfo().sourceDir);
            default -> { }
        }
    }

    /** Searching WhatsApp's code takes a moment, so it must not hold up app start. */
    private void hookWhatsApp(ClassLoader loader, String apkPath) {
        new Thread(() -> {
            try {
                new WhatsAppHooks(this).install(loader, apkPath);
            } catch (Throwable t) {
                error("WhatsApp hook not installed; its limit is unchanged", t);
            }
        }, TAG).start();
    }

    private void hookSystemUi(ClassLoader loader) {
        // Raise the inflation cutoff first: showing more rows is pointless if they never inflate.
        boolean inflation = false;
        try {
            inflation = new InflationHooks(this).install(loader);
        } catch (Throwable t) {
            error("Could not install inflation hooks", t);
        }
        if (!inflation) {
            error("Inflation cutoff not found; leaving SystemUI unchanged", null);
            return;
        }
        try {
            new ContainerHooks(this).install(loader);
            info("Active: expanded group limit " + STOCK_LIMIT + " -> " + NEW_LIMIT);
        } catch (Throwable t) {
            error("Could not install group container hooks", t);
        }
    }

    void info(String message) {
        log(Log.INFO, TAG, message);
    }

    void error(String message, Throwable t) {
        if (t == null) {
            log(Log.ERROR, TAG, message);
        } else {
            log(Log.ERROR, TAG, message, t);
        }
    }
}
