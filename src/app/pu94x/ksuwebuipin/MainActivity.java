package app.pu94x.ksuwebuipin;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Lists KernelSU modules with a WebUI and lets the user launch or pin custom shortcuts. */
public final class MainActivity extends Activity {

    private static final int REQ_PICK_IMAGE = 1001;
    private static final String SITE_URL = "https://a.devh.in";
    private static final String REPO_URL = "https://github.com/adityaprasad502/KsuWebUIPin";
    private static final int[] PALETTE = {
            0xFF10B981, 0xFF3B82F6, 0xFFF59E0B, 0xFFEC4899,
            0xFF8B5CF6, 0xFF06B6D4, 0xFFEF4444, 0xFF84CC16
    };

    private static final String MODULES_SCAN_CMD =
            "for d in /data/adb/modules/*; do "
            + "[ -d \"$d/webroot\" ] && [ ! -f \"$d/disable\" ] && [ ! -f \"$d/remove\" ] || continue; "
            + "id=${d##*/}; name=$id; ver=''; desc=''; icon=''; "
            + "if [ -f \"$d/module.prop\" ]; then "
            + "while IFS='=' read -r k v; do "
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
    private LinearLayout listContainer;
    private TextView subtitleBadge;
    private TextView statusText;
    private volatile boolean loading;
    private boolean rootGranted;
    private Bitmap pendingCustomBitmap;
    private ImageView pendingPreview;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        t = ThemeTokens.of(this);

        Window window = getWindow();
        window.setDecorFitsSystemWindows(false);
        window.setStatusBarColor(android.graphics.Color.TRANSPARENT);
        window.setNavigationBarColor(android.graphics.Color.TRANSPARENT);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(t.surface);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            var sys = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(sys.left, sys.top, sys.right, sys.bottom);
            return WindowInsets.CONSUMED;
        });

        // Expressive M3 Header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(24), dp(22), dp(20), dp(16));

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);

        TextView title = new TextView(this);
        title.setText("KsuWebUIPin");
        title.setTextColor(t.onSurface);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        title.setLetterSpacing(-0.02f);
        titleCol.addView(title);

        subtitleBadge = new TextView(this);
        subtitleBadge.setText("Scanning modules…");
        subtitleBadge.setTextColor(t.onSurfaceVariant);
        subtitleBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        subtitleBadge.setPadding(0, dp(2), 0, 0);
        titleCol.addView(subtitleBadge);

        header.addView(titleCol, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView aboutBtn = pillButton("Info", t.surfaceContainerHigh, t.onSurface);
        aboutBtn.setOnClickListener(v -> showAboutDialog());
        LinearLayout.LayoutParams aboutLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        aboutLp.rightMargin = dp(8);
        header.addView(aboutBtn, aboutLp);

        TextView refreshBtn = pillButton("Refresh", t.primaryContainer, t.onPrimaryContainer);
        refreshBtn.setOnClickListener(v -> loadModules());
        header.addView(refreshBtn);
        root.addView(header);

        statusText = new TextView(this);
        statusText.setTextColor(t.onSurfaceVariant);
        statusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        statusText.setPadding(dp(22), dp(8), dp(22), dp(8));
        root.addView(statusText);

        ScrollView scroll = new ScrollView(this);
        scroll.setOverScrollMode(View.OVER_SCROLL_ALWAYS);
        listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        listContainer.setPadding(dp(16), dp(4), dp(16), dp(24));
        scroll.addView(listContainer);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        WindowInsetsController ctrl = window.getInsetsController();
        if (ctrl != null) {
            int lightFlags = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            ctrl.setSystemBarsAppearance(t.isDark ? 0 : lightFlags, lightFlags);
        }
        root.requestApplyInsets();
        loadModules();
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }

    private void loadModules() {
        if (loading) return;
        loading = true;
        statusText.setVisibility(View.VISIBLE);
        statusText.setText("Loading modules…");
        subtitleBadge.setText("Scanning…");
        listContainer.removeAllViews();

        executor.execute(() -> {
            SuShell.Result res = SuShell.run(MODULES_SCAN_CMD);
            List<ModuleItem> items = new ArrayList<>();
            if (res.exitCode == 0) {
                for (String line : res.stdoutText().split("\n")) {
                    if (line.trim().isEmpty()) continue;
                    String[] parts = line.split("\t", -1);
                    if (parts.length >= 2) {
                        String id = parts[0];
                        String name = parts[1].isEmpty() ? id : parts[1];
                        String ver = parts.length > 2 ? parts[2] : "";
                        String desc = parts.length > 3 ? parts[3] : "";
                        String icon = parts.length > 4 ? parts[4] : "";
                        Bitmap bmp = loadModuleBitmap(id, icon);
                        items.add(new ModuleItem(id, name, ver, desc, icon, bmp));
                    }
                }
            }
            runOnUiThread(() -> {
                loading = false;
                if (!isFinishing() && !isDestroyed()) {
                    renderModules(res.exitCode == 0, items);
                }
            });
        });
    }

    private void renderModules(boolean ok, List<ModuleItem> items) {
        listContainer.removeAllViews();
        rootGranted = ok;
        if (!ok) {
            subtitleBadge.setText("Root required");
            statusText.setVisibility(View.VISIBLE);
            statusText.setText("Grant root access to app.pu94x.ksuwebuipin in SukiSU, then tap Refresh.");
            listContainer.addView(buildFooter());
            return;
        }
        if (items.isEmpty()) {
            subtitleBadge.setText("0 modules");
            statusText.setVisibility(View.VISIBLE);
            statusText.setText("No enabled modules with a WebUI found.");
            listContainer.addView(buildFooter());
            return;
        }
        subtitleBadge.setText(items.size() + (items.size() == 1 ? " WebUI ready" : " WebUIs ready"));
        statusText.setVisibility(View.GONE);
        for (int i = 0; i < items.size(); i++) {
            View card = buildModuleCard(items.get(i));
            card.setAlpha(0f);
            card.setTranslationY(dp(12));
            listContainer.addView(card);
            card.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(220)
                    .setStartDelay(Math.min(i * 35L, 210L))
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
        }
        listContainer.addView(buildFooter());
    }

    @SuppressLint("ClickableViewAccessibility")
    private View buildModuleCard(ModuleItem m) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.setElevation(0f);
        card.setStateListAnimator(null);
        card.setBackground(ThemeTokens.cardRipple(
                t.surfaceContainer, 0, 0, t.ripple, dp(24)));

        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cardLp.bottomMargin = dp(10);
        card.setLayoutParams(cardLp);

        ImageView iconView = new ImageView(this);
        Bitmap previewBmp = m.cachedBitmap != null
                ? m.cachedBitmap
                : renderMonogramIcon(defaultInitials(m.name), accentFor(m.id));
        iconView.setImageBitmap(previewBmp);
        iconView.setClipToOutline(true);
        GradientDrawable iconClip = new GradientDrawable();
        iconClip.setCornerRadius(dp(14));
        iconView.setBackground(iconClip);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(44), dp(44));
        iconLp.rightMargin = dp(14);
        card.addView(iconView, iconLp);

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp =
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        colLp.rightMargin = dp(12);

        LinearLayout titleRow = new LinearLayout(this) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                int maxW = MeasureSpec.getSize(widthMeasureSpec);
                if (maxW > 0 && getChildCount() == 2) {
                    View pill = getChildAt(1);
                    measureChildWithMargins(pill, widthMeasureSpec, 0, heightMeasureSpec, 0);
                    int pillW = pill.getMeasuredWidth()
                            + ((MarginLayoutParams) pill.getLayoutParams()).leftMargin;
                    ((TextView) getChildAt(0)).setMaxWidth(Math.max(dp(60), maxW - pillW));
                }
                super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            }
        };
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText(m.name);
        title.setTextColor(t.onSurface);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        title.setMaxLines(1);
        title.setEllipsize(TextUtils.TruncateAt.END);
        titleRow.addView(title);

        if (!m.version.isEmpty()) {
            TextView verPill = new TextView(this);
            verPill.setText(m.version);
            verPill.setTextColor(t.onSecondaryContainer);
            verPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            verPill.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            verPill.setPadding(dp(8), dp(2), dp(8), dp(2));
            verPill.setMaxLines(1);
            verPill.setEllipsize(TextUtils.TruncateAt.END);
            GradientDrawable pillBg = new GradientDrawable();
            pillBg.setColor(t.secondaryContainer);
            pillBg.setCornerRadius(dp(100));
            verPill.setBackground(pillBg);
            LinearLayout.LayoutParams verLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            verLp.leftMargin = dp(8);
            titleRow.addView(verPill, verLp);
        }
        textCol.addView(titleRow);

        String descText = m.description.isEmpty() ? m.id : m.description;
        TextView sub = new TextView(this);
        sub.setText(descText);
        sub.setTextColor(t.onSurfaceVariant);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        sub.setMaxLines(3);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        sub.setLineSpacing(dp(2), 1.08f);
        sub.setPadding(0, dp(4), 0, 0);
        textCol.addView(sub);

        card.addView(textCol, colLp);
        card.setOnClickListener(v -> openWebUI(m));
        card.setOnTouchListener((v, ev) -> {
            if (ev.getAction() == MotionEvent.ACTION_DOWN) {
                v.animate().scaleX(0.98f).scaleY(0.98f).setDuration(90).start();
            } else if (ev.getAction() == MotionEvent.ACTION_UP
                    || ev.getAction() == MotionEvent.ACTION_CANCEL) {
                v.animate().scaleX(1f).scaleY(1f).setDuration(140).start();
            }
            return false;
        });

        TextView pinBtn = pillButton("Pin", t.primaryContainer, t.onPrimaryContainer);
        pinBtn.setOnClickListener(v -> pinShortcut(m));
        card.addView(pinBtn);

        return card;
    }

    private View buildFooter() {
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setGravity(Gravity.CENTER_HORIZONTAL);
        footer.setPadding(dp(12), dp(14), dp(12), dp(8));

        TextView info = new TextView(this);
        info.setText("KsuWebUIPin v" + appVersion() + "  ·  a.devh.in");
        info.setTextColor(t.onSurfaceVariant);
        info.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        info.setGravity(Gravity.CENTER);
        footer.addView(info);

        TextView note = new TextView(this);
        note.setText("Runs module WebUIs with root (su). Tap for info & disclaimer.");
        note.setTextColor(t.onSurfaceVariant);
        note.setAlpha(0.75f);
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        note.setGravity(Gravity.CENTER);
        note.setPadding(0, dp(2), 0, 0);
        footer.addView(note);

        footer.setOnClickListener(v -> showAboutDialog());
        return footer;
    }

    private void showAboutDialog() {
        if (isFinishing() || isDestroyed()) return;

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(22), dp(22), dp(18));

        // Hero header
        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.HORIZONTAL);
        hero.setGravity(Gravity.CENTER_VERTICAL);

        ImageView appIcon = new ImageView(this);
        appIcon.setImageResource(R.mipmap.ic_launcher);
        appIcon.setClipToOutline(true);
        GradientDrawable icClip = new GradientDrawable();
        icClip.setCornerRadius(dp(14));
        appIcon.setBackground(icClip);
        LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(dp(46), dp(46));
        icLp.rightMargin = dp(14);
        hero.addView(appIcon, icLp);

        LinearLayout heroText = new LinearLayout(this);
        heroText.setOrientation(LinearLayout.VERTICAL);
        LinearLayout nameRow = new LinearLayout(this);
        nameRow.setOrientation(LinearLayout.HORIZONTAL);
        nameRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView appTitle = new TextView(this);
        appTitle.setText("KsuWebUIPin");
        appTitle.setTextColor(t.onSurface);
        appTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        appTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        nameRow.addView(appTitle);

        TextView verChip = new TextView(this);
        verChip.setText("v" + appVersion());
        verChip.setTextColor(t.onPrimaryContainer);
        verChip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        verChip.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        verChip.setPadding(dp(8), dp(2), dp(8), dp(2));
        GradientDrawable vcBg = new GradientDrawable();
        vcBg.setColor(t.primaryContainer);
        vcBg.setCornerRadius(dp(99));
        verChip.setBackground(vcBg);
        LinearLayout.LayoutParams vcLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        vcLp.leftMargin = dp(8);
        nameRow.addView(verChip, vcLp);
        heroText.addView(nameRow);

        TextView pkgLine = new TextView(this);
        pkgLine.setText(getPackageName());
        pkgLine.setTextColor(t.onSurfaceVariant);
        pkgLine.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        pkgLine.setPadding(0, dp(2), 0, 0);
        heroText.addView(pkgLine);
        hero.addView(heroText, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(hero);

        // Segmented info card
        LinearLayout infoCard = new LinearLayout(this);
        infoCard.setOrientation(LinearLayout.VERTICAL);
        infoCard.setPadding(dp(16), dp(6), dp(16), dp(6));
        GradientDrawable icBg = new GradientDrawable();
        icBg.setColor(t.surface);
        icBg.setCornerRadius(dp(20));
        infoCard.setBackground(icBg);
        LinearLayout.LayoutParams infoLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        infoLp.topMargin = dp(16);

        addInfoRow(infoCard, "Root", rootGranted ? "Granted (su active)" : "Not granted", true);
        addInfoRow(infoCard, "JS Bridge", "exec · spawn · toast · fullScreen", true);
        addInfoRow(infoCard, "License", "MIT Open Source", false);
        box.addView(infoCard, infoLp);

        // Safety note
        TextView warn = new TextView(this);
        warn.setText("Runs module WebUIs with root (su). Use only trusted modules. "
                + "Provided AS IS without warranty; author is not responsible for any damage.");
        warn.setTextColor(t.onSurfaceVariant);
        warn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        warn.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable wBg = new GradientDrawable();
        wBg.setColor(t.surface);
        wBg.setCornerRadius(dp(16));
        warn.setBackground(wBg);
        LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        wLp.topMargin = dp(10);
        box.addView(warn, wLp);

        // Action pills
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        actLp.topMargin = dp(16);

        TextView siteBtn = pillButton("a.devh.in", t.secondaryContainer, t.onSecondaryContainer);
        siteBtn.setOnClickListener(v -> openUrl(SITE_URL));
        actions.addView(siteBtn);

        TextView repoBtn = pillButton("GitHub", t.secondaryContainer, t.onSecondaryContainer);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rlp.leftMargin = dp(8);
        repoBtn.setOnClickListener(v -> openUrl(REPO_URL));
        actions.addView(repoBtn, rlp);

        View spacer = new View(this);
        actions.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        int dlgTheme = t.isDark
                ? android.R.style.Theme_DeviceDefault_Dialog_Alert
                : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert;
        AlertDialog dlg = new AlertDialog.Builder(this, dlgTheme)
                .setView(box)
                .create();

        TextView closeBtn = pillButton("Done", t.primary, t.onPrimary);
        closeBtn.setOnClickListener(v -> dlg.dismiss());
        actions.addView(closeBtn);
        box.addView(actions, actLp);

        styleDialog(dlg);
        dlg.show();
    }

    private void addInfoRow(LinearLayout parent, String label, String value, boolean divider) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(10), 0, dp(10));

        TextView k = new TextView(this);
        k.setText(label);
        k.setTextColor(t.onSurfaceVariant);
        k.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        row.addView(k, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView v = new TextView(this);
        v.setText(value);
        v.setTextColor(t.onSurface);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        v.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        row.addView(v);
        parent.addView(row);

        if (divider) {
            View line = new View(this);
            line.setBackgroundColor(t.outlineVariant);
            line.setAlpha(0.45f);
            parent.addView(line, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(1)));
        }
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Toast.makeText(this, "No browser found", Toast.LENGTH_SHORT).show();
        }
    }

    private String appVersion() {
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            return pi.versionName != null ? pi.versionName : "1.0.1";
        } catch (Exception e) {
            return "1.0.1";
        }
    }

    private TextView pillButton(String label, int bgColor, int fgColor) {
        TextView btn = new TextView(this);
        btn.setText(label);
        btn.setTextColor(fgColor);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        btn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        btn.setPadding(dp(16), dp(9), dp(16), dp(9));
        btn.setElevation(0f);
        btn.setStateListAnimator(null);
        btn.setBackground(ThemeTokens.pillRipple(bgColor, t.ripple, dp(99)));
        return btn;
    }

    private void openWebUI(ModuleItem m) {
        if (isFinishing() || isDestroyed()) return;
        Intent i = new Intent(this, WebUIActivity.class);
        i.putExtra(WebUIActivity.EXTRA_MODULE_ID, m.id);
        i.putExtra(WebUIActivity.EXTRA_MODULE_NAME, m.name);
        startActivity(i);
    }

    private void pinShortcut(ModuleItem m) {
        if (isFinishing() || isDestroyed()) return;
        ShortcutManager sm = getSystemService(ShortcutManager.class);
        if (sm == null || !sm.isRequestPinShortcutSupported()) {
            Toast.makeText(this, "Launcher does not support pinned shortcuts", Toast.LENGTH_SHORT).show();
            return;
        }
        showPinDialog(sm, m);
    }

    private void showPinDialog(ShortcutManager sm, ModuleItem m) {
        if (isFinishing() || isDestroyed()) return;
        pendingCustomBitmap = m.cachedBitmap;
        final int[] selectedColor = {accentFor(m.id)};

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(16), dp(22), dp(8));
        box.setBackgroundColor(t.surfaceContainerHigh);

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        pendingPreview = new ImageView(this);
        pendingPreview.setClipToOutline(true);
        GradientDrawable prevClip = new GradientDrawable();
        prevClip.setCornerRadius(dp(18));
        pendingPreview.setBackground(prevClip);
        LinearLayout.LayoutParams prevLp = new LinearLayout.LayoutParams(dp(64), dp(64));
        prevLp.rightMargin = dp(14);
        topRow.addView(pendingPreview, prevLp);

        LinearLayout inputs = new LinearLayout(this);
        inputs.setOrientation(LinearLayout.VERTICAL);

        EditText labelInput = styledEditText("Shortcut label", m.name, 24);
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        textLp.topMargin = dp(8);
        EditText textInput = styledEditText("Icon text (max 3)", defaultInitials(m.name), 3);

        inputs.addView(labelInput);
        inputs.addView(textInput, textLp);
        topRow.addView(inputs, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(topRow);

        Runnable refreshPreview = () -> {
            if (pendingPreview == null) return;
            if (pendingCustomBitmap != null) {
                pendingPreview.setImageBitmap(pendingCustomBitmap);
            } else {
                String txt = textInput.getText().toString().trim();
                pendingPreview.setImageBitmap(
                        renderMonogramIcon(txt.isEmpty() ? defaultInitials(m.name) : txt, selectedColor[0]));
            }
        };
        refreshPreview.run();

        textInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                pendingCustomBitmap = null;
                refreshPreview.run();
            }
        });

        LinearLayout colorsRow = new LinearLayout(this);
        colorsRow.setOrientation(LinearLayout.HORIZONTAL);
        colorsRow.setPadding(0, dp(16), 0, dp(12));
        final List<View> dots = new ArrayList<>();
        Runnable refreshDots = () -> {
            for (int i = 0; i < PALETTE.length; i++) {
                GradientDrawable gd = new GradientDrawable();
                gd.setShape(GradientDrawable.OVAL);
                gd.setColor(PALETTE[i]);
                if (PALETTE[i] == selectedColor[0] && pendingCustomBitmap == null) {
                    gd.setStroke(dp(3), t.onSurface);
                }
                dots.get(i).setBackground(gd);
            }
        };
        for (int color : PALETTE) {
            View dot = new View(this);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(28), dp(28));
            dlp.rightMargin = dp(8);
            dot.setOnClickListener(v -> {
                selectedColor[0] = color;
                pendingCustomBitmap = null;
                refreshPreview.run();
                refreshDots.run();
            });
            dots.add(dot);
            colorsRow.addView(dot, dlp);
        }
        refreshDots.run();
        box.addView(colorsRow);

        LinearLayout imgRow = new LinearLayout(this);
        imgRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView pickBtn = pillButton("Pick Image", t.secondaryContainer, t.onSecondaryContainer);
        pickBtn.setOnClickListener(v -> {
            try {
                Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("image/*");
                startActivityForResult(pick, REQ_PICK_IMAGE);
            } catch (Exception e) {
                Toast.makeText(this, "No file picker found", Toast.LENGTH_SHORT).show();
            }
        });
        TextView resetBtn = pillButton("Use Text", t.surfaceContainer, t.onSurfaceVariant);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rlp.leftMargin = dp(10);
        resetBtn.setOnClickListener(v -> {
            pendingCustomBitmap = null;
            refreshPreview.run();
            refreshDots.run();
        });
        imgRow.addView(pickBtn);
        imgRow.addView(resetBtn, rlp);
        box.addView(imgRow);

        int dlgTheme = t.isDark
                ? android.R.style.Theme_DeviceDefault_Dialog_Alert
                : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert;
        AlertDialog dlg = new AlertDialog.Builder(this, dlgTheme)
                .setTitle("Pin " + m.name)
                .setView(box)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Pin", (d, w) -> {
                    try {
                        String label = labelInput.getText().toString().trim();
                        if (label.isEmpty()) label = m.name;
                        String txt = textInput.getText().toString().trim();
                        Bitmap bmp = pendingCustomBitmap != null
                                ? pendingCustomBitmap
                                : renderMonogramIcon(
                                        txt.isEmpty() ? defaultInitials(label) : txt, selectedColor[0]);
                        Intent launch = new Intent(this, WebUIActivity.class)
                                .setAction(Intent.ACTION_VIEW)
                                .putExtra(WebUIActivity.EXTRA_MODULE_ID, m.id)
                                .putExtra(WebUIActivity.EXTRA_MODULE_NAME, label);
                        ShortcutInfo info = new ShortcutInfo.Builder(this, "webui_" + m.id)
                                .setShortLabel(label)
                                .setLongLabel(label + " WebUI")
                                .setIcon(Icon.createWithAdaptiveBitmap(bmp))
                                .setIntent(launch)
                                .build();
                        sm.requestPinShortcut(info, null);
                    } catch (Exception e) {
                        Toast.makeText(this, "Failed to pin shortcut", Toast.LENGTH_SHORT).show();
                    }
                })
                .create();
        styleDialog(dlg);
        dlg.show();
        Button pos = dlg.getButton(AlertDialog.BUTTON_POSITIVE);
        if (pos != null) pos.setTextColor(t.primary);
        Button neg = dlg.getButton(AlertDialog.BUTTON_NEGATIVE);
        if (neg != null) neg.setTextColor(t.onSurfaceVariant);
    }

    private void styleDialog(AlertDialog dlg) {
        if (dlg.getWindow() != null) {
            GradientDrawable dlgBg = new GradientDrawable();
            dlgBg.setColor(t.surfaceContainerHigh);
            dlgBg.setCornerRadius(dp(28));
            dlg.getWindow().setBackgroundDrawable(dlgBg);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_IMAGE && resultCode == RESULT_OK && data != null) {
            Uri uri = data.getData();
            if (uri == null) return;
            executor.execute(() -> {
                Bitmap decoded = decodeDownsampled(uri, 192);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (decoded != null) {
                        pendingCustomBitmap = decoded;
                        if (pendingPreview != null) {
                            pendingPreview.setImageBitmap(pendingCustomBitmap);
                        }
                    } else {
                        Toast.makeText(this, "Failed to load image", Toast.LENGTH_SHORT).show();
                    }
                });
            });
        }
    }

    private Bitmap decodeDownsampled(Uri uri, int targetSize) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) return null;
                BitmapFactory.decodeStream(in, null, bounds);
            }
            int sample = 1;
            int minDim = Math.min(bounds.outWidth, bounds.outHeight);
            while (minDim / (sample * 2) >= targetSize) {
                sample *= 2;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) return null;
                Bitmap raw = BitmapFactory.decodeStream(in, null, opts);
                if (raw == null) return null;
                Bitmap scaled = centerCropScale(raw, targetSize);
                if (scaled != raw) raw.recycle();
                return scaled;
            }
        } catch (Exception e) {
            return null;
        }
    }

    private EditText styledEditText(String hint, String initial, int maxLen) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setText(initial);
        et.setSingleLine(true);
        et.setTextColor(t.onSurface);
        et.setHintTextColor(t.onSurfaceVariant);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        et.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(t.surfaceContainer);
        bg.setCornerRadius(dp(14));
        bg.setStroke(dp(1), t.outlineVariant);
        et.setBackground(bg);
        et.setFilters(new InputFilter[]{new InputFilter.LengthFilter(maxLen)});
        return et;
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
                Bitmap raw = BitmapFactory.decodeByteArray(res.stdout, 0, res.stdout.length);
                if (raw != null) {
                    Bitmap scaled = centerCropScale(raw, 192);
                    if (scaled != raw) raw.recycle();
                    return scaled;
                }
            }
        }
        return null;
    }

    private static int accentFor(String id) {
        return PALETTE[Math.abs(id.hashCode()) % PALETTE.length];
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

    private static String defaultInitials(String name) {
        StringBuilder letters = new StringBuilder();
        for (int i = 0; i < name.length() && letters.length() < 2; i++) {
            char ch = name.charAt(i);
            if (Character.isLetterOrDigit(ch)) {
                letters.append(Character.toUpperCase(ch));
            }
        }
        return letters.length() > 0 ? letters.toString() : "WU";
    }

    private static Bitmap renderMonogramIcon(String label, int accent) {
        Bitmap bmp = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.drawColor(0xFF111917);

        Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
        txt.setColor(accent);
        txt.setTextSize(label.length() > 2 ? 42f : 56f);
        txt.setTypeface(Typeface.DEFAULT_BOLD);
        txt.setTextAlign(Paint.Align.CENTER);
        Paint.FontMetrics fm = txt.getFontMetrics();
        float y = 96f - (fm.ascent + fm.descent) / 2f;
        c.drawText(label, 96f, y, txt);
        return bmp;
    }

    private int dp(int v) {
        return ThemeTokens.dp(this, v);
    }

    private static final class ModuleItem {
        final String id;
        final String name;
        final String version;
        final String description;
        final String iconPath;
        final Bitmap cachedBitmap;

        ModuleItem(String id, String name, String version, String description,
                String iconPath, Bitmap cachedBitmap) {
            this.id = id;
            this.name = name;
            this.version = version;
            this.description = description;
            this.iconPath = iconPath;
            this.cachedBitmap = cachedBitmap;
        }
    }
}
