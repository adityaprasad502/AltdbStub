package app.pu94x.ksuwebuipin;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.net.Uri;

/** Bitmap decoding and shortcut icon rendering. */
final class IconArt {

    static final int SIZE = 192;
    private static final int MAX_PICKED = 2048;
    static final int[] PALETTE = {
            0xFF7DDAAB, 0xFF9ECAFF, 0xFFFFC56B, 0xFFFFAFD2,
            0xFFCFBCFF, 0xFF80D5E8, 0xFFFFB4AB, 0xFFC5D86D
    };

    private IconArt() {}

    static int accentFor(String id) {
        return PALETTE[Math.floorMod(id.hashCode(), PALETTE.length)];
    }

    static int onColor(int color) {
        return ThemeTokens.blend(color, Color.BLACK, 0.75f);
    }

    static String initials(String name) {
        StringBuilder letters = new StringBuilder();
        for (int i = 0; i < name.length() && letters.length() < 2; i++) {
            char ch = name.charAt(i);
            if (Character.isLetterOrDigit(ch)) letters.append(Character.toUpperCase(ch));
        }
        return letters.length() > 0 ? letters.toString() : "WU";
    }

    static Bitmap monogram(String label, int color) {
        Bitmap bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.drawColor(color);
        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setColor(onColor(color));
        text.setTextSize(label.length() > 2 ? 64f : 84f);
        text.setTypeface(Typeface.create(Typeface.SANS_SERIF, 700, false));
        text.setTextAlign(Paint.Align.CENTER);
        Paint.FontMetrics fm = text.getFontMetrics();
        c.drawText(label, SIZE / 2f, SIZE / 2f - (fm.ascent + fm.descent) / 2f, text);
        return bmp;
    }

    /** Launchers show only the middle two thirds of an adaptive bitmap, so pad around it. */
    static Bitmap adaptive(Bitmap icon) {
        int full = SIZE * 3 / 2;
        Bitmap out = Bitmap.createBitmap(full, full, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        int corner = icon.getPixel(0, 0);
        c.drawColor(Color.alpha(corner) == 255 ? corner : 0xFFE1E3DF);
        c.drawBitmap(icon, (full - icon.getWidth()) / 2f, (full - icon.getHeight()) / 2f, null);
        return out;
    }

    static Bitmap fromBytes(byte[] data) {
        Bitmap raw = decodeSampled(data, SIZE);
        if (raw == null) return null;
        Bitmap scaled = centerCropScale(raw, SIZE);
        if (scaled != raw) raw.recycle();
        return scaled;
    }

    /** Decodes near the target size so an oversized module icon cannot exhaust memory. */
    private static Bitmap decodeSampled(byte[] data, int targetSize) {
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, opts);
        opts.inSampleSize = sampleSize(opts, targetSize);
        opts.inJustDecodeBounds = false;
        return BitmapFactory.decodeByteArray(data, 0, data.length, opts);
    }

    private static int sampleSize(BitmapFactory.Options bounds, int targetSize) {
        int sample = 1;
        int minDim = Math.min(bounds.outWidth, bounds.outHeight);
        while (minDim / (sample * 2) >= targetSize) {
            sample *= 2;
        }
        return sample;
    }

    private static Bitmap centerCropScale(Bitmap src, int size) {
        int w = src.getWidth();
        int h = src.getHeight();
        int side = Math.min(w, h);
        Bitmap sq = Bitmap.createBitmap(src, (w - side) / 2, (h - side) / 2, side, side);
        Bitmap out = Bitmap.createScaledBitmap(sq, size, size, true);
        if (sq != src && sq != out) sq.recycle();
        return out;
    }

    /**
     * Decodes a picked image uncropped and upright (EXIF applied), with enough
     * resolution left to zoom into.
     */
    static Bitmap fromUri(ContentResolver resolver, Uri uri) {
        try {
            return ImageDecoder.decodeBitmap(
                    ImageDecoder.createSource(resolver, uri), (decoder, info, source) -> {
                        decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                        int longest = Math.max(
                                info.getSize().getWidth(), info.getSize().getHeight());
                        int sample = 1;
                        while (longest / sample > MAX_PICKED) sample *= 2;
                        decoder.setTargetSampleSize(sample);
                    });
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }
}
