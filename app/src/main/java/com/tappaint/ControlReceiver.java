package com.tappaint;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Handles the Pause / Continue / Stop actions on the playback notification. */
public final class ControlReceiver extends BroadcastReceiver {

    public static final String ACTION_PAUSE = "com.tappaint.action.PAUSE";
    public static final String ACTION_RESUME = "com.tappaint.action.RESUME";
    public static final String ACTION_STOP = "com.tappaint.action.STOP";

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (action == null) {
            return;
        }
        switch (action) {
            case ACTION_PAUSE:
                TapAccessibilityService.requestPause(context);
                break;
            case ACTION_RESUME:
                TapAccessibilityService.requestContinue(context);
                break;
            case ACTION_STOP:
                TapAccessibilityService.requestStop(context);
                break;
            default:
                break;
        }
    }
}
