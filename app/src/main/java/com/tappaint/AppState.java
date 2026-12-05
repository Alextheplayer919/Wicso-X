package com.tappaint;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Single source of truth for playback inputs. Kept in a SharedPreferences file
 * plus one private copy of the artwork, so the whole setup survives restarts and
 * the accessibility service can read it before the UI has ever been opened.
 */
public final class AppState {

    private static final String PREFS = "tappaint";
    private static final String KEY_IMAGE_W = "image_w";
    private static final String KEY_IMAGE_H = "image_h";
    private static final String KEY_IMAGE_NAME = "image_name";
    private static final String KEY_REGION = "region";
    private static final String KEY_DELAY = "delay_ms";
    private static final String KEY_SCRIPT = "script_text";

    /**
     * Minimum gap between taps. A tap is a ~40 ms gesture and dispatching a
     * new gesture cancels anything still in progress, so anything shorter
     * would silently drop dots.
     */
    public static final long MIN_DELAY_MS = 50L;

    /** Extra breathing room after a brush stroke, on top of the delay slider. */
    public static final long STROKE_GAP_MS = 250L;

    private static AppState instance;

    private final SharedPreferences prefs;
    private final Context context;

    private AppState(Context context) {
        this.context = context.getApplicationContext();
        this.prefs = this.context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static synchronized AppState get(Context context) {
        if (instance == null) {
            instance = new AppState(context);
        }
        return instance;
    }

    // ---- artwork ---------------------------------------------------------

    public int imageWidth() {
        return prefs.getInt(KEY_IMAGE_W, 0);
    }

    public int imageHeight() {
        return prefs.getInt(KEY_IMAGE_H, 0);
    }

    public String imageName() {
        return prefs.getString(KEY_IMAGE_NAME, null);
    }

    public boolean hasImage() {
        return imageWidth() > 0 && imageHeight() > 0;
    }

    public void setImage(int width, int height, String name) {
        prefs.edit()
                .putInt(KEY_IMAGE_W, width)
                .putInt(KEY_IMAGE_H, height)
                .putString(KEY_IMAGE_NAME, name)
                .apply();
    }

    public void clearImage() {
        prefs.edit()
                .remove(KEY_IMAGE_W)
                .remove(KEY_IMAGE_H)
                .remove(KEY_IMAGE_NAME)
                .apply();
        Artwork.clearStored(context);
    }

    /** Imports the artwork: reads its size and keeps a private copy for preview. */
    public Artwork importArtwork(Uri uri, String name) throws IOException {
        Artwork artwork = Artwork.readDimensions(context, uri, name);
        Artwork.copyToStorage(context, uri);
        setImage(artwork.width, artwork.height, name);
        // A new image invalidates an old box, which was locked to the old ratio.
        setRegion(null);
        return artwork;
    }

    // ---- region ----------------------------------------------------------

    public Region region() {
        return Region.parse(prefs.getString(KEY_REGION, null));
    }

    public void setRegion(Region region) {
        if (region == null) {
            prefs.edit().remove(KEY_REGION).apply();
        } else {
            prefs.edit().putString(KEY_REGION, region.serialize()).apply();
        }
    }

    // ---- timing ----------------------------------------------------------

    public long delayMs() {
        return prefs.getLong(KEY_DELAY, 60L);
    }

    public void setDelayMs(long delay) {
        prefs.edit().putLong(KEY_DELAY, Numbers.clamp(delay, MIN_DELAY_MS, 2000)).apply();
    }

    // ---- script ----------------------------------------------------------

    public String scriptText() {
        return prefs.getString(KEY_SCRIPT, null);
    }

    public void setScriptText(String text) {
        prefs.edit().putString(KEY_SCRIPT, text).apply();
    }

    public TapScript script() {
        return TapScriptParser.parse(scriptText());
    }

    public void importScriptFile(Uri uri) throws IOException {
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            if (in == null) {
                throw new IOException("Could not open the selected file.");
            }
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int read;
            while ((read = in.read(chunk)) != -1) {
                buffer.write(chunk, 0, read);
            }
            setScriptText(new String(buffer.toByteArray(), StandardCharsets.UTF_8));
        }
    }

    /** Builds a playback engine primed with the current stored state. */
    public PlaybackEngine newEngine() {
        PlaybackEngine engine = new PlaybackEngine();
        engine.setImage(imageWidth(), imageHeight());
        engine.setBox(region());
        engine.setScript(script());
        engine.setTapGapMs(Math.max(MIN_DELAY_MS, delayMs()));
        engine.setStrokeGapMs(STROKE_GAP_MS);
        return engine;
    }
}
