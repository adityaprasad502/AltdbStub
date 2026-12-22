package app.pu94x.ksuwebuipin;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.util.TypedValue;

/** Material 3 Expressive dynamic color tokens with dark/light mode support. */
final class ThemeTokens {

    final boolean isDark;
    final int surface;
    final int surfaceContainer;
    final int surfaceContainerHigh;
    final int onSurface;
    final int onSurfaceVariant;
    final int outlineVariant;
    final int primary;
    final int onPrimary;
    final int primaryContainer;
    final int onPrimaryContainer;
    final int secondaryContainer;
    final int onSecondaryContainer;
    final int ripple;

    private ThemeTokens(Context ctx) {
        int nightMask = ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        this.isDark = nightMask == Configuration.UI_MODE_NIGHT_YES;

        boolean hasDynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S;
        if (isDark) {
            int n900 = dyn(ctx, hasDynamic, android.R.color.system_neutral1_900, 0xFF141716);
            int n800 = dyn(ctx, hasDynamic, android.R.color.system_neutral1_800, 0xFF222725);
            surface = blend(n900, 0xFF0A0C0B, 0.45f);
            surfaceContainer = n900;
            surfaceContainerHigh = blend(n900, n800, 0.45f);
            onSurface = dyn(ctx, hasDynamic, android.R.color.system_neutral1_50, 0xFFE6ECE9);
            onSurfaceVariant = dyn(ctx, hasDynamic, android.R.color.system_neutral1_300, 0xFFA2ACA8);
            outlineVariant = dyn(ctx, hasDynamic, android.R.color.system_neutral2_700, 0xFF333B38);
            primary = dyn(ctx, hasDynamic, android.R.color.system_accent1_200, 0xFF6EE7B7);
            onPrimary = dyn(ctx, hasDynamic, android.R.color.system_accent1_900, 0xFF042F21);
            primaryContainer = dyn(ctx, hasDynamic, android.R.color.system_accent1_700, 0xFF0F4C3A);
            onPrimaryContainer = dyn(ctx, hasDynamic, android.R.color.system_accent1_100, 0xFFA7F3D0);
            secondaryContainer = dyn(ctx, hasDynamic, android.R.color.system_accent2_800, 0xFF23302B);
            onSecondaryContainer = dyn(ctx, hasDynamic, android.R.color.system_accent2_100, 0xFFCBE5DA);
            ripple = 0x26FFFFFF;
        } else {
            surface = dyn(ctx, hasDynamic, android.R.color.system_neutral1_10, 0xFFF7FAF8);
            surfaceContainer = dyn(ctx, hasDynamic, android.R.color.system_neutral1_50, 0xFFEDF2EF);
            surfaceContainerHigh = dyn(ctx, hasDynamic, android.R.color.system_neutral1_100, 0xFFE3EAE6);
            onSurface = dyn(ctx, hasDynamic, android.R.color.system_neutral1_900, 0xFF141B18);
            onSurfaceVariant = dyn(ctx, hasDynamic, android.R.color.system_neutral1_600, 0xFF4F5B56);
            outlineVariant = dyn(ctx, hasDynamic, android.R.color.system_neutral2_200, 0xFFD0DBD6);
            primary = dyn(ctx, hasDynamic, android.R.color.system_accent1_600, 0xFF059669);
            onPrimary = 0xFFFFFFFF;
            primaryContainer = dyn(ctx, hasDynamic, android.R.color.system_accent1_100, 0xFFD1FAE5);
            onPrimaryContainer = dyn(ctx, hasDynamic, android.R.color.system_accent1_900, 0xFF064E3B);
            secondaryContainer = dyn(ctx, hasDynamic, android.R.color.system_accent2_100, 0xFFDCE8E2);
            onSecondaryContainer = dyn(ctx, hasDynamic, android.R.color.system_accent2_800, 0xFF1D332B);
            ripple = 0x1F000000;
        }
    }

    static ThemeTokens of(Context ctx) {
        return new ThemeTokens(ctx);
    }

    private static int dyn(Context ctx, boolean hasDynamic, int resId, int fallback) {
        if (!hasDynamic) return fallback;
        try {
            return ctx.getResources().getColor(resId, ctx.getTheme());
        } catch (Exception ignored) {
            return fallback;
        }
    }

    static RippleDrawable pillRipple(int bgColor, int rippleColor, float radiusPx) {
        GradientDrawable content = new GradientDrawable();
        content.setColor(bgColor);
        content.setCornerRadius(radiusPx);
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(Color.WHITE);
        mask.setCornerRadius(radiusPx);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask);
    }

    static RippleDrawable cardRipple(int bgColor, int strokeColor, int strokePx, int rippleColor, float radiusPx) {
        GradientDrawable content = new GradientDrawable();
        content.setColor(bgColor);
        content.setCornerRadius(radiusPx);
        if (strokePx > 0) {
            content.setStroke(strokePx, strokeColor);
        }
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(Color.WHITE);
        mask.setCornerRadius(radiusPx);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask);
    }

    private static int blend(int c1, int c2, float ratio) {
        float inv = 1f - ratio;
        int r = Math.round(Color.red(c1) * inv + Color.red(c2) * ratio);
        int g = Math.round(Color.green(c1) * inv + Color.green(c2) * ratio);
        int b = Math.round(Color.blue(c1) * inv + Color.blue(c2) * ratio);
        return Color.rgb(r, g, b);
    }

    static int dp(Context ctx, int dp) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, dp, ctx.getResources().getDisplayMetrics()));
    }
}
