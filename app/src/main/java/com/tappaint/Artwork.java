package com.tappaint;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * The imported drawing. TapPaint only needs its pixel dimensions, but it keeps
 * a private copy so the preview and the size survive an app restart even if the
 * original file is moved or deleted.
 */
public final class Artwork {

    private static final String FILE_NAME = "artwork.img";

    public final int width;
    public final int height;
    public final String displayName;

    public Artwork(int width, int height, String displayName) {
        this.width = width;
        this.height = height;
        this.displayName = displayName;
    }

    public float ratio() {
        return RegionMath.ratioOf(width, height);
    }

    /** Cheap header-only dimensions read; no full bitmap is kept in memory. */
    static Artwork readDimensions(Context context, Uri uri, String name) throws IOException {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            if (in == null) {
                throw new IOException("Could not open the selected image.");
            }
            BitmapFactory.decodeStream(in, null, options);
        }
        if (options.outWidth <= 0 || options.outHeight <= 0) {
            throw new IOException("That file is not a readable image.");
        }
        return new Artwork(options.outWidth, options.outHeight, name);
    }

    /** Copies the source bytes into app-private storage for the preview. */
    static void copyToStorage(Context context, Uri uri) throws IOException {
        File target = new File(context.getFilesDir(), FILE_NAME);
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            if (in == null) {
                throw new IOException("Could not open the selected image.");
            }
            try (OutputStream out = new FileOutputStream(target)) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                }
            }
        }
    }

    static File storedFile(Context context) {
        return new File(context.getFilesDir(), FILE_NAME);
    }

    /** Decodes a small preview from the private copy, or {@code null}. */
    static Bitmap loadPreview(Context context, int maxSide) {
        File file = storedFile(context);
        if (!file.exists()) {
            return null;
        }
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null;
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        int sample = 1;
        while (Math.max(bounds.outWidth, bounds.outHeight) / sample > maxSide) {
            sample *= 2;
        }
        options.inSampleSize = sample;
        return BitmapFactory.decodeFile(file.getAbsolutePath(), options);
    }

    static void clearStored(Context context) {
        File file = storedFile(context);
        if (file.exists()) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }
    }
}
