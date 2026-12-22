package app.pu94x.ksuwebuipin;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.Build;
import android.util.TypedValue;

/** Material 3 color roles, derived from the wallpaper palette on Android 12+. */
final class ThemeTokens {

    final boolean isDark;
    final int surface;
    final int surfaceContainer;
    final int surfaceContainerHigh;
    final int surfaceContainerHighest;
    final int onSurface;
    final int onSurfaceVariant;
    final int outlineVariant;
    final int primary;
    final int onPrimary;
    final int primaryContainer;
    final int onPrimaryContainer;
    final int secondaryContainer;
    final int onSecondaryContainer;
    final int tertiaryContainer;
    final int onTertiaryContainer;
    final int ripple;

    private ThemeTokens(Context ctx) {
        int night = ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        isDark = night == Configuration.UI_MODE_NIGHT_YES;

        // Tonal stops: 10 is the lightest listed, 900 the darkest.
        int n10 = dyn(ctx, android.R.color.system_neutral1_10, 0xFFFBFDF9);
        int n50 = dyn(ctx, android.R.color.system_neutral1_50, 0xFFEFF1ED);
        int n100 = dyn(ctx, android.R.color.system_neutral1_100, 0xFFE1E3DF);
        int n800 = dyn(ctx, android.R.color.system_neutral1_800, 0xFF2E312F);
        int n900 = dyn(ctx, android.R.color.system_neutral1_900, 0xFF191C1A);

        if (isDark) {
            surface = blend(n900, Color.BLACK, 0.35f);
            surfaceContainer = n900;
            surfaceContainerHigh = blend(n900, n800, 0.45f);
            surfaceContainerHighest = n800;
            onSurface = n100;
            onSurfaceVariant = dyn(ctx, android.R.color.system_neutral2_200, 0xFFC0C9C2);
            outlineVariant = dyn(ctx, android.R.color.system_neutral2_700, 0xFF404943);
            primary = dyn(ctx, android.R.color.system_accent1_200, 0xFF7DDAAB);
            onPrimary = dyn(ctx, android.R.color.system_accent1_800, 0xFF003824);
            primaryContainer = dyn(ctx, android.R.color.system_accent1_700, 0xFF005236);
            onPrimaryContainer = dyn(ctx, android.R.color.system_accent1_100, 0xFF99F6C6);
            secondaryContainer = dyn(ctx, android.R.color.system_accent2_700, 0xFF364B3F);
            onSecondaryContainer = dyn(ctx, android.R.color.system_accent2_100, 0xFFD0E8D9);
            tertiaryContainer = dyn(ctx, android.R.color.system_accent3_700, 0xFF224C5C);
            onTertiaryContainer = dyn(ctx, android.R.color.system_accent3_100, 0xFFC0E9FD);
            ripple = 0x1FFFFFFF;
        } else {
            surface = blend(n10, n50, 0.4f);
            surfaceContainer = blend(n50, n100, 0.25f);
            surfaceContainerHigh = blend(n50, n100, 0.65f);
            surfaceContainerHighest = n100;
            onSurface = n900;
            onSurfaceVariant = dyn(ctx, android.R.color.system_neutral2_700, 0xFF404943);
            outlineVariant = dyn(ctx, android.R.color.system_neutral2_200, 0xFFC0C9C2);
            primary = dyn(ctx, android.R.color.system_accent1_600, 0xFF006C49);
            onPrimary = Color.WHITE;
            primaryContainer = dyn(ctx, android.R.color.system_accent1_100, 0xFF99F6C6);
            onPrimaryContainer = dyn(ctx, android.R.color.system_accent1_900, 0xFF002113);
            secondaryContainer = dyn(ctx, android.R.color.system_accent2_100, 0xFFD0E8D9);
            onSecondaryContainer = dyn(ctx, android.R.color.system_accent2_900, 0xFF0B1F15);
            tertiaryContainer = dyn(ctx, android.R.color.system_accent3_100, 0xFFC0E9FD);
            onTertiaryContainer = dyn(ctx, android.R.color.system_accent3_900, 0xFF001F29);
            ripple = 0x1A000000;
        }
    }

    static ThemeTokens of(Context ctx) {
        return new ThemeTokens(ctx);
    }

    private static int dyn(Context ctx, int resId, int fallback) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return fallback;
        return ctx.getColor(resId);
    }

    static int blend(int c1, int c2, float ratio) {
        float inv = 1f - ratio;
        return Color.argb(
                Math.round(Color.alpha(c1) * inv + Color.alpha(c2) * ratio),
                Math.round(Color.red(c1) * inv + Color.red(c2) * ratio),
                Math.round(Color.green(c1) * inv + Color.green(c2) * ratio),
                Math.round(Color.blue(c1) * inv + Color.blue(c2) * ratio));
    }

    static int dp(Context ctx, int dp) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, dp, ctx.getResources().getDisplayMetrics()));
    }
}
