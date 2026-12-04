package com.tappaint;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/**
 * Receives Share → TapPaint with plain text and loads it as the script.
 * Sharing starts an activity, so this must be an activity rather than a
 * broadcast receiver: a receiver filter for ACTION_SEND is never offered.
 */
public final class ScriptShareActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        handle(getIntent());
        finish();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handle(intent);
        finish();
    }

    private void handle(Intent intent) {
        if (intent == null || !Intent.ACTION_SEND.equals(intent.getAction())) {
            return;
        }
        CharSequence text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
        if (text == null || text.toString().trim().isEmpty()) {
            ToastHelper.show(this, "That shared text has no taps in it.");
            return;
        }
        TapScript script = TapScriptParser.parse(text.toString());
        if (script.isEmpty()) {
            ToastHelper.show(this, "That shared text has no taps in it.");
            return;
        }
        AppState.get(this).setScriptText(text.toString());
        ToastHelper.show(this, "Script loaded — "
                + Numbers.plural(script.tapCount(), "tap", "taps") + " in "
                + Numbers.plural(script.groupCount(), "group", "groups") + ".");
    }
}
