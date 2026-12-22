package app.pu94x.ksuwebuipin;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.Icon;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Home-screen shortcut state. Android does not let an app read a shortcut's icon back,
 * so the icon and the choices that produced it are saved here.
 */
final class Shortcuts {

    private static final String PREFIX = "webui_";

    private Shortcuts() {}

    static String idFor(String moduleId) {
        return PREFIX + moduleId;
    }

    /** Shortcuts currently on the home screen, keyed by module id. */
    static Map<String, ShortcutInfo> pinned(Context ctx) {
        Map<String, ShortcutInfo> result = new HashMap<>();
        ShortcutManager manager = ctx.getSystemService(ShortcutManager.class);
        if (manager == null) return result;
        for (ShortcutInfo info : manager.getPinnedShortcuts()) {
            if (info.isEnabled() && info.getId().startsWith(PREFIX)) {
                result.put(info.getId().substring(PREFIX.length()), info);
            }
        }
        return result;
    }

    static File iconFile(Context ctx, String moduleId) {
        return new File(ctx.getFilesDir(), PREFIX + moduleId + ".png");
    }

    /** The saved shortcut icon, or null for shortcuts added by older versions. */
    static Bitmap icon(Context ctx, String moduleId) {
        return BitmapFactory.decodeFile(iconFile(ctx, moduleId).getPath());
    }

    static SharedPreferences choices(Context ctx) {
        return ctx.getSharedPreferences("shortcuts", Context.MODE_PRIVATE);
    }

    /**
     * Switches a shortcut to the module's own icon when the module gains one after the
     * shortcut was made. A choice made while the module already had an icon is left alone.
     */
    static void adoptModuleIcon(Context ctx, String moduleId, Bitmap moduleIcon) {
        SharedPreferences saved = choices(ctx);
        String key = moduleId + ".hadIcon";
        boolean hasIcon = moduleIcon != null;
        // Shortcuts from older versions have no record, so only note the current state.
        if (!saved.contains(key)) {
            saved.edit().putBoolean(key, hasIcon).apply();
            return;
        }
        if (!hasIcon || saved.getBoolean(key, false)) return;
        ShortcutManager manager = ctx.getSystemService(ShortcutManager.class);
        // Only the icon is set, so label and target stay as they are.
        ShortcutInfo update = new ShortcutInfo.Builder(ctx, idFor(moduleId))
                .setIcon(Icon.createWithAdaptiveBitmap(IconArt.adaptive(moduleIcon)))
                .build();
        if (manager != null && manager.updateShortcuts(List.of(update))) {
            save(ctx, moduleId, moduleIcon, true,
                    saved.getString(moduleId + ".text", ""),
                    saved.getInt(moduleId + ".color", IconArt.accentFor(moduleId)), true);
        }
    }

    static void save(Context ctx, String moduleId, Bitmap icon,
            boolean useImage, String text, int color, boolean moduleHasIcon) {
        try (FileOutputStream out = new FileOutputStream(iconFile(ctx, moduleId))) {
            icon.compress(Bitmap.CompressFormat.PNG, 100, out);
        } catch (IOException ignored) {
            // Only the in-app preview is lost; the shortcut itself is unaffected.
        }
        choices(ctx).edit()
                .putBoolean(moduleId + ".image", useImage)
                .putString(moduleId + ".text", text)
                .putInt(moduleId + ".color", color)
                .putBoolean(moduleId + ".hadIcon", moduleHasIcon)
                .apply();
    }
}
