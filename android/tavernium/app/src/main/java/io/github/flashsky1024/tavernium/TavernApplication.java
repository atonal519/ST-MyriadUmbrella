package io.github.flashsky1024.tavernium;

import android.app.Application;

public final class TavernApplication extends Application {
    @Override public void onCreate() {
        super.onCreate();
        CrashReporter.install(this);
        CrashReporter.markBoot(this);
    }
}
