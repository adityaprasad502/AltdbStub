package app.pu94x.ksuwebuipin;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.pm.PackageInfo;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import org.json.JSONObject;

/** Lists KernelSU modules with a WebUI and lets the user launch or pin custom shortcuts. */
public final class MainActivity extends Activity {

    private static final int REQ_PICK_IMAGE = 1001;
    private static final String RELEASES_API_URL =
            "https://api.github.com/repos/adityaprasad502/KsuWebUIPin/releases/latest";
    private static final String RELEASES_PAGE_URL =
            "https://github.com/adityaprasad502/KsuWebUIPin/releases/latest";

    private static final String MODULES_SCAN_CMD =
            "for d in /data/adb/modules/*; do "
            + "[ -d \"$d/webroot\" ] && [ ! -f \"$d/disable\" ] && [ ! -f \"$d/remove\" ] || continue; "
            + "id=${d##*/}; name=$id; ver=''; desc=''; icon=''; "
            + "if [ -f \"$d/module.prop\" ]; then "
            + "while IFS='=' read -r k v || [ -n \"$k\" ]; do "
            + "v=$(printf '%s' \"$v\" | tr -d '\\r' | tr '\\t' ' '); "
            + "case \"$k\" in "
            + "name) name=\"$v\" ;; "
            + "version) ver=\"$v\" ;; "
            + "description) desc=\"$v\" ;; "
            + "webuiIcon) icon=\"$v\" ;; "
            + "icon) [ -z \"$icon\" ] && icon=\"$v\" ;; "
            + "esac; "
            + "done < \"$d/module.prop\"; "
            + "fi; "
            + "printf '%s\\t%s\\t%s\\t%s\\t%s\\n' \"$id\" \"$name\" \"$ver\" \"$desc\" \"$icon\"; "
            + "done";

    private final ExecutorService executor = Executors.newCachedThreadPool();
    private ThemeTokens t;
    private ScrollView scroll;
    private LinearLayout page;
    private LinearLayout listContainer;
    private LinearLayout appBar;
    private TextView subtitle;
    private Shapes.Loader loader;
    private LinearLayout toolbar;
    private boolean loading;
    private boolean rootGranted;
    private PinSheet pinSheet;
    private SetupScreen setup;
    private Runnable collapseCard;
    private final List<Consumer<Map<String, ShortcutInfo>>> cardSyncs = new ArrayList<>();
    private BottomSheet sheet;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        t = ThemeTokens.of(this);

        Window window = getWindow();
        window.setDecorFitsSystemWindows(false);
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        window.setNavigationBarContrastEnforced(false);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(t.surface);

        page = Ui.column(this);
        page.addView(Ui.text(this, "KsuWebUIPin", 14, 700, t.primary));
        page.addView(Ui.text(this, "Modules", 45, 800, t.onSurface));
        subtitle = Ui.text(this, "Scanning…", 16, 400, t.onSurfaceVariant);
        page.addView(subtitle);
        listContainer = Ui.column(this);
        page.addView(listContainer, Ui.fill(dp(24)));
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.addView(page);
        root.addView(scroll);

        // Small app bar that fades in once the large title scrolls away.
        appBar = Ui.row(this);
        appBar.setBackgroundColor(t.surfaceContainer);
        appBar.addView(Ui.text(this, "Modules", 22, 600, t.onSurface));
        appBar.setAlpha(0f);
        root.addView(appBar, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        Spring barFade = Spring.effects(0f, appBar::setAlpha);
        boolean[] barShown = {false};
        scroll.setOnScrollChangeListener((v, x, y, oldX, oldY) -> {
            boolean show = y > dp(72);
            if (show != barShown[0]) {
                barShown[0] = show;
                barFade.to(show ? 1f : 0f);
            }
        });

        loader = new Shapes.Loader(this, t);
        loader.setVisibility(View.GONE);
        root.addView(loader, new FrameLayout.LayoutParams(dp(64), dp(64), Gravity.CENTER));

        // Floating toolbar holding the page actions.
        toolbar = Ui.row(this);
        toolbar.setPadding(dp(8), dp(8), dp(8), dp(8));
        toolbar.setBackground(Ui.rounded(t.surfaceContainerHighest, dp(32)));
        toolbar.setElevation(dp(3));
        TextView refresh = Ui.button(this, t, "Refresh", R.drawable.ic_refresh,
                t.primary, t.onPrimary, 48);
        refresh.setOnClickListener(v -> loadModules());
        toolbar.addView(refresh);
        ImageView about = Ui.iconButton(this, t, R.drawable.ic_info,
                t.secondaryContainer, t.onSecondaryContainer, "About");
        about.setOnClickListener(v -> show(InfoSheets.about(
                this, t, appVersion(), rootGranted, () -> checkForUpdates(true))));
        LinearLayout.LayoutParams aboutLp = new LinearLayout.LayoutParams(dp(48), dp(48));
        aboutLp.leftMargin = dp(8);
        toolbar.addView(about, aboutLp);
        FrameLayout.LayoutParams barLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        root.addView(toolbar, barLp);

        SharedPreferences prefs = getSharedPreferences("setup", MODE_PRIVATE);
        if (!prefs.getBoolean("done", false)) {
            setup = new SetupScreen(this, t, executor, () -> finishSetup(prefs));
            // Above the floating toolbar, which is elevated.
            setup.setElevation(dp(8));
            root.addView(setup);
            scroll.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            toolbar.setImportantForAccessibility(
                    View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }

        root.setOnApplyWindowInsetsListener((v, insets) -> {
            var sys = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(sys.left, 0, sys.right, 0);
            page.setPadding(dp(16), sys.top + dp(24), dp(16), sys.bottom + dp(104));
            if (setup != null) setup.applyInsets(sys.top, sys.bottom);
            appBar.setPadding(dp(24), sys.top + dp(16), dp(24), dp(16));
            barLp.bottomMargin = sys.bottom + dp(16);
            toolbar.setLayoutParams(barLp);
            return WindowInsets.CONSUMED;
        });

        setContentView(root);
        WindowInsetsController ctrl = window.getInsetsController();
        if (ctrl != null) {
            int lightFlags = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            ctrl.setSystemBarsAppearance(t.isDark ? 0 : lightFlags, lightFlags);
        }
        // The first scan waits for setup, so root is not requested before it is explained.
        if (setup == null) loadModules();
        if (savedInstanceState == null) checkForUpdates(false);
    }

    private void finishSetup(SharedPreferences prefs) {
        prefs.edit().putBoolean("done", true).apply();
        scroll.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        toolbar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        SetupScreen leaving = setup;
        setup = null;
        leaving.animate()
                .alpha(0f)
                .translationY(-dp(48))
                .setDuration(250)
                .withEndAction(() -> ((FrameLayout) leaving.getParent()).removeView(leaving))
                .start();
        loadModules();
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        if (sheet != null) sheet.dismiss();
        super.onDestroy();
    }

    private void show(BottomSheet next) {
        if (isFinishing() || isDestroyed()) return;
        if (sheet != null) sheet.dismiss();
        sheet = next;
        sheet.show();
    }

    private void loadModules() {
        if (loading) return;
        loading = true;
        subtitle.setText("Scanning…");
        loader.setVisibility(View.VISIBLE);
        // Existing cards stay in place and dim, so the layout does not jump.
        listContainer.animate().alpha(0.4f).setDuration(150).start();

        executor.execute(() -> {
            SuShell.Result res = SuShell.run(MODULES_SCAN_CMD);
            List<Module> items = new ArrayList<>();
            if (res.exitCode == 0) {
                for (String line : res.stdoutText().split("\n")) {
                    String[] parts = line.split("\t", -1);
                    if (parts.length < 5) continue;
                    String id = parts[0];
                    items.add(new Module(id, parts[1].isEmpty() ? id : parts[1],
                            parts[2], parts[3], loadModuleBitmap(id, parts[4])));
                }
            }
            runOnUiThread(() -> {
                loading = false;
                if (!isFinishing() && !isDestroyed()) renderModules(res, items);
            });
        });
    }

    private void renderModules(SuShell.Result res, List<Module> items) {
        loader.setVisibility(View.GONE);
        listContainer.animate().cancel();
        listContainer.setAlpha(1f);
        listContainer.removeAllViews();
        collapseCard = null;
        cardSyncs.clear();
        rootGranted = res.exitCode == 0;
        if (!rootGranted) {
            subtitle.setText("Root required");
            String error = res.stderrText().trim();
            showEmptyState(R.drawable.ic_lock, "Root access needed",
                    "Grant root to app.pu94x.ksuwebuipin in your root manager, then tap Refresh."
                            + (error.isEmpty() ? "" : "\n\n" + error));
            return;
        }
        if (items.isEmpty()) {
            subtitle.setText("0 modules");
            showEmptyState(R.drawable.ic_apps, "Nothing here yet",
                    "No enabled modules with a WebUI were found.");
            return;
        }
        subtitle.setText(items.size() + (items.size() == 1 ? " WebUI ready" : " WebUIs ready"));
        for (int i = 0; i < items.size(); i++) {
            View card = buildModuleCard(items.get(i), i == 0, i == items.size() - 1);
            listContainer.addView(card, Ui.fill(i == 0 ? 0 : dp(3)));
            float offset = dp(32);
            Spring enter = Spring.spatial(0f, p -> {
                card.setAlpha(Math.max(0f, Math.min(1f, p)));
                card.setTranslationY((1f - p) * offset);
            });
            card.setAlpha(0f);
            card.postDelayed(() -> enter.to(1f), Math.min(i * 40L, 240L));
        }
        syncShortcuts();
    }

    private void showEmptyState(int iconRes, String title, String message) {
        LinearLayout box = Ui.column(this);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(24), dp(48), dp(24), 0);
        box.addView(new Shapes.Badge(this, 9, t.tertiaryContainer, t.onTertiaryContainer,
                "", getDrawable(iconRes).mutate()), new LinearLayout.LayoutParams(dp(128), dp(128)));
        TextView heading = Ui.text(this, title, 24, 700, t.onSurface);
        heading.setGravity(Gravity.CENTER);
        box.addView(heading, Ui.fill(dp(24)));
        TextView body = Ui.text(this, message, 14, 400, t.onSurfaceVariant);
        body.setGravity(Gravity.CENTER);
        box.addView(body, Ui.fill(dp(8)));
        listContainer.addView(box, Ui.fill(0));
    }

    /**
     * One row of the grouped list. Tapping it expands the row to show labeled actions;
     * only one row is open at a time.
     */
    private View buildModuleCard(Module m, boolean first, boolean last) {
        LinearLayout card = Ui.column(this);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.setClickable(true);
        card.setFocusable(true);
        float outer = dp(28);
        float inner = dp(6);
        Spring shape = Ui.morphOnPress(card, new Ui.Surface(t.surfaceContainerHigh, t.ripple),
                first ? outer : inner, last ? outer : inner, outer, outer);
        LinearLayout header = Ui.row(this);
        card.addView(header, Ui.fill(0));
        // The module's own icon always wins; a module without one shows its shortcut's icon.
        FrameLayout iconSlot = new FrameLayout(this);

        View icon;
        if (m.icon != null) {
            ImageView image = new ImageView(this);
            image.setImageBitmap(m.icon);
            Ui.clipRounded(image, dp(18));
            icon = image;
        } else {
            int[][] tones = {
                    {t.primaryContainer, t.onPrimaryContainer},
                    {t.secondaryContainer, t.onSecondaryContainer},
                    {t.tertiaryContainer, t.onTertiaryContainer}};
            int[] tone = tones[Math.floorMod(m.id.hashCode(), tones.length)];
            int lobes = 6 + Math.floorMod(m.id.hashCode() / 3, 5);
            icon = new Shapes.Badge(this, lobes, tone[0], tone[1], IconArt.initials(m.name), null);
        }
        iconSlot.addView(icon);
        ImageView shortcutIcon = new ImageView(this);
        Ui.clipRounded(shortcutIcon, dp(18));
        shortcutIcon.setVisibility(View.GONE);
        iconSlot.addView(shortcutIcon);
        header.addView(iconSlot, new LinearLayout.LayoutParams(dp(56), dp(56)));

        LinearLayout texts = Ui.column(this);
        TextView name = Ui.text(this, m.name, 16, 700, t.onSurface);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(name);
        String detail = !m.description.isEmpty() ? m.description : m.id;
        TextView description = Ui.text(this, detail, 13, 400, t.onSurfaceVariant);
        description.setMaxLines(2);
        description.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(description, Ui.fill(dp(2)));
        if (!m.version.isEmpty()) {
            TextView chip = Ui.text(this, m.version, 11, 600, t.onSecondaryContainer);
            chip.setSingleLine(true);
            chip.setEllipsize(TextUtils.TruncateAt.END);
            chip.setPadding(dp(8), dp(2), dp(8), dp(2));
            chip.setBackground(Ui.rounded(t.secondaryContainer, dp(8)));
            LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            chipLp.topMargin = dp(8);
            texts.addView(chip, chipLp);
        }
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        textLp.leftMargin = dp(16);
        textLp.rightMargin = dp(8);
        header.addView(texts, textLp);

        ImageView chevron = new ImageView(this);
        chevron.setImageResource(R.drawable.ic_expand);
        chevron.setImageTintList(ColorStateList.valueOf(t.onSurfaceVariant));
        header.addView(chevron, new LinearLayout.LayoutParams(dp(24), dp(24)));

        LinearLayout actions = Ui.row(this);
        actions.setPadding(0, dp(16), 0, 0);
        TextView open = Ui.button(this, t, "Open", R.drawable.ic_open,
                t.primary, t.onPrimary, 48);
        open.setOnClickListener(v -> openWebUI(m));
        TextView pin = Ui.button(this, t, "Add shortcut", R.drawable.ic_pin,
                t.secondaryContainer, t.onSecondaryContainer, 48);
        pin.setOnClickListener(v -> pinShortcut(m));
        actions.addView(open, new LinearLayout.LayoutParams(0, dp(48), 1f));
        LinearLayout.LayoutParams pinLp = new LinearLayout.LayoutParams(0, dp(48), 1f);
        pinLp.leftMargin = dp(8);
        actions.addView(pin, pinLp);
        card.addView(actions, Ui.fill(0));

        long[] shownIcon = {0L};
        cardSyncs.add(pinned -> {
            boolean added = pinned.containsKey(m.id);
            if (added) Shortcuts.adoptModuleIcon(this, m.id, m.icon);
            Ui.setLabel(pin, added ? "Added" : "Add shortcut",
                    added ? R.drawable.ic_check : R.drawable.ic_pin);
            pin.setContentDescription(added ? "Shortcut added. Edit" : "Add shortcut");
            long stamp = added && m.icon == null
                    ? Shortcuts.iconFile(this, m.id).lastModified() : 0L;
            if (stamp == shownIcon[0]) return;
            shownIcon[0] = stamp;
            Bitmap saved = stamp != 0L ? Shortcuts.icon(this, m.id) : null;
            // The other layer stays underneath until the fade is done, so nothing flashes.
            if (saved != null) {
                shortcutIcon.setImageBitmap(saved);
                shortcutIcon.setAlpha(0f);
                shortcutIcon.setVisibility(View.VISIBLE);
                shortcutIcon.animate().alpha(1f).setDuration(200)
                        .withEndAction(() -> icon.setVisibility(View.INVISIBLE)).start();
            } else {
                icon.setVisibility(View.VISIBLE);
                shortcutIcon.animate().alpha(0f).setDuration(200)
                        .withEndAction(() -> shortcutIcon.setVisibility(View.GONE)).start();
            }
        });

        Spring reveal = Ui.reveal(actions, false);
        Spring turn = Spring.fast(0f, p -> chevron.setRotation(180f * p));
        card.setStateDescription("Collapsed");
        boolean[] expanded = {false};
        Runnable toggle = () -> {
            expanded[0] = !expanded[0];
            float target = expanded[0] ? 1f : 0f;
            shape.to(target);
            turn.to(target);
            reveal.to(target, expanded[0] ? () -> keepAboveToolbar(card) : null);
            card.setStateDescription(expanded[0] ? "Expanded" : "Collapsed");
        };
        card.setOnClickListener(v -> {
            if (!expanded[0]) {
                if (collapseCard != null) collapseCard.run();
                collapseCard = toggle;
            } else {
                collapseCard = null;
            }
            toggle.run();
        });
        return card;
    }

    private void keepAboveToolbar(View card) {
        int[] cardAt = new int[2];
        int[] toolbarAt = new int[2];
        card.getLocationInWindow(cardAt);
        toolbar.getLocationInWindow(toolbarAt);
        int hidden = cardAt[1] + card.getHeight() + dp(8) - toolbarAt[1];
        if (hidden > 0) scroll.smoothScrollBy(0, hidden);
    }

    private void syncShortcuts() {
        if (isFinishing() || isDestroyed()) return;
        Map<String, ShortcutInfo> pinned = Shortcuts.pinned(this);
        for (Consumer<Map<String, ShortcutInfo>> sync : cardSyncs) {
            sync.accept(pinned);
        }
    }

    /** Catches shortcuts confirmed or removed while the launcher had focus. */
    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus) return;
        syncShortcuts();
        if (setup != null) setup.onReturn();
    }

    /** Some launchers add shortcuts without ever taking focus, so check again shortly after. */
    private void syncShortcutsSoon() {
        syncShortcuts();
        listContainer.postDelayed(this::syncShortcuts, 600);
        listContainer.postDelayed(this::syncShortcuts, 2000);
    }

    private void openWebUI(Module m) {
        if (isFinishing() || isDestroyed()) return;
        startActivity(WebUIActivity.launchIntent(this, m.id, m.name));
    }

    private void pinShortcut(Module m) {
        ShortcutManager sm = getSystemService(ShortcutManager.class);
        if (sm == null || !sm.isRequestPinShortcutSupported()) {
            Toast.makeText(this, "Launcher does not support pinned shortcuts", Toast.LENGTH_SHORT)
                    .show();
            return;
        }
        pinSheet = new PinSheet(this, t, sm, m, Shortcuts.pinned(this).get(m.id),
                this::pickImage, this::syncShortcutsSoon);
        show(pinSheet);
    }

    private void pickImage() {
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("image/*"), REQ_PICK_IMAGE);
        } catch (Exception e) {
            Toast.makeText(this, "No file picker found", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_PICK_IMAGE || resultCode != RESULT_OK || data == null) return;
        Uri uri = data.getData();
        PinSheet target = pinSheet;
        if (uri == null || target == null) return;
        executor.execute(() -> {
            Bitmap decoded = IconArt.fromUri(getContentResolver(), uri);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (decoded != null) {
                    target.setImage(decoded);
                } else {
                    Toast.makeText(this, "Failed to load image", Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private Bitmap loadModuleBitmap(String id, String iconPath) {
        String modDir = "/data/adb/modules/" + id;
        String[] candidates = new String[] {
                iconPath.isEmpty() ? null : modDir + "/" + iconPath,
                modDir + "/webroot/icon.png",
                modDir + "/icon.png"
        };
        for (String path : candidates) {
            if (path == null || path.contains("..")) continue;
            String lower = path.toLowerCase();
            if (!lower.endsWith(".png") && !lower.endsWith(".jpg") && !lower.endsWith(".jpeg")
                    && !lower.endsWith(".webp")) {
                continue;
            }
            SuShell.Result res = SuShell.run("cat " + SuShell.quote(path));
            if (res.exitCode == 0 && res.stdout.length > 0) {
                Bitmap bmp = IconArt.fromBytes(res.stdout);
                if (bmp != null) return bmp;
            }
        }
        return null;
    }

    private void checkForUpdates(boolean manual) {
        if (manual) {
            Toast.makeText(this, "Checking for updates…", Toast.LENGTH_SHORT).show();
        }
        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(RELEASES_API_URL).openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(5000);
                conn.setReadTimeout(5000);
                conn.setRequestProperty("Accept", "application/vnd.github+json");
                conn.setRequestProperty("User-Agent", "KsuWebUIPin/" + appVersion());
                if (conn.getResponseCode() != 200) {
                    if (manual) {
                        runOnUiThread(() -> Toast.makeText(
                                this, "Update check failed", Toast.LENGTH_SHORT).show());
                    }
                    return;
                }
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                try (InputStream in = conn.getInputStream()) {
                    byte[] buf = new byte[4096];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                    }
                }
                JSONObject json = new JSONObject(out.toString(StandardCharsets.UTF_8));
                String tag = json.optString("tag_name", "").trim();
                String htmlUrl = json.optString("html_url", RELEASES_PAGE_URL).trim();
                String body = json.optString("body", "").trim();
                if (htmlUrl.isEmpty()) htmlUrl = RELEASES_PAGE_URL;
                final String finalUrl = htmlUrl;
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (!tag.isEmpty() && isNewerVersion(tag, appVersion())) {
                        show(InfoSheets.update(this, t, appVersion(), tag, finalUrl, body));
                    } else if (manual) {
                        Toast.makeText(this, "You're on the latest version (v" + appVersion() + ")",
                                Toast.LENGTH_SHORT).show();
                    }
                });
            } catch (Exception ignored) {
                if (manual) {
                    runOnUiThread(() -> {
                        if (!isFinishing() && !isDestroyed()) {
                            Toast.makeText(this, "Update check failed", Toast.LENGTH_SHORT).show();
                        }
                    });
                }
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    private static boolean isNewerVersion(String remoteTag, String localVer) {
        String r = remoteTag.startsWith("v") || remoteTag.startsWith("V")
                ? remoteTag.substring(1) : remoteTag;
        String l = localVer.startsWith("v") || localVer.startsWith("V")
                ? localVer.substring(1) : localVer;
        String[] rp = r.split("[-+ ]", 2)[0].split("[^0-9]+");
        String[] lp = l.split("[-+ ]", 2)[0].split("[^0-9]+");
        int len = Math.max(rp.length, lp.length);
        for (int i = 0; i < len; i++) {
            long rv = versionPart(rp, i);
            long lv = versionPart(lp, i);
            if (rv != lv) return rv > lv;
        }
        return false;
    }

    private static long versionPart(String[] parts, int i) {
        if (i >= parts.length || parts[i].isEmpty()) return 0;
        // Cap the length so a malformed tag cannot overflow and crash the parse.
        return Long.parseLong(parts[i].substring(0, Math.min(parts[i].length(), 18)));
    }

    private String appVersion() {
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            return pi.versionName != null ? pi.versionName : "1.0.1";
        } catch (Exception e) {
            return "1.0.1";
        }
    }

    private int dp(int v) {
        return ThemeTokens.dp(this, v);
    }
}
