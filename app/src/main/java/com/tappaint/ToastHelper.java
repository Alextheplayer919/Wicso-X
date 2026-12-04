package com.tappaint;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

/** Toasts that are safe to fire from the accessibility service. */
final class ToastHelper {

    private ToastHelper() {
    }

    static void show(Context context, String message) {
        if (context == null || message == null) {
            return;
        }
        Context app = context.getApplicationContext();
        new Handler(Looper.getMainLooper()).post(
                () -> Toast.makeText(app, message, Toast.LENGTH_SHORT).show());
    }
}
