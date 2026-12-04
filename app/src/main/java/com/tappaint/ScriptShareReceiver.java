package com.tappaint;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

/**
 * Lets a script arrive from a notes app, a file manager or Dropbox via
 * Share → TapPaint, so it does not have to be copied by hand.
 */
public final class ScriptShareReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !Intent.ACTION_SEND.equals(intent.getAction())) {
            return;
        }
        Bundle extras = intent.getExtras();
        if (extras == null) {
            return;
        }
        CharSequence text = extras.getCharSequence(Intent.EXTRA_TEXT);
        if (text == null || text.toString().trim().isEmpty()) {
            return;
        }
        TapScript script = TapScriptParser.parse(text.toString());
        if (script.isEmpty()) {
            ToastHelper.show(context, "That shared text has no taps in it.");
            return;
        }
        AppState.get(context).setScriptText(text.toString());
        ToastHelper.show(context, "Script loaded — "
                + Numbers.plural(script.tapCount(), "tap", "taps") + " in "
                + Numbers.plural(script.groupCount(), "group", "groups") + ".");
    }
}
