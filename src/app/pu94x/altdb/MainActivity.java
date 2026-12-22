package app.pu94x.altdb;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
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

/** Lists KernelSU modules with a WebUI and lets the user launch or pin home-screen shortcuts. */
public final class MainActivity extends Activity {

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

    private static final int REQ_PICK_IMAGE = 1001;
    private static final int[] PALETTE = {
            0xFF10B981, 0xFF3B82F6, 0xFFF59E0B, 0xFFEC4899,
            0xFF8B5CF6, 0xFF06B6D4, 0xFFEF4444, 0xFF84CC16
    };

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private LinearLayout listContainer;
    private TextView statusText;
    private Bitmap pendingCustomBitmap;
    private ImageView pendingPreview;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Window window = getWindow();
        window.setDecorFitsSystemWindows(false);
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#0D1311"));
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            var sys = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(sys.left, sys.top, sys.right, sys.bottom);
            return WindowInsets.CONSUMED;
        });

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(20), dp(16), dp(20), dp(12));

        TextView title = new TextView(this);
        title.setText("WebUI Launcher");
        title.setTextColor(Color.parseColor("#ECFDF5"));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams titleLp =
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        header.addView(title, titleLp);

        TextView refreshBtn = pillButton("Refresh", "#1E2925", "#A7F3D0");
        refreshBtn.setOnClickListener(v -> loadModules());
        header.addView(refreshBtn);
        root.addView(header);

        statusText = new TextView(this);
        statusText.setTextColor(Color.parseColor("#9CA3AF"));
        statusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        statusText.setPadding(dp(20), dp(8), dp(20), dp(8));
        root.addView(statusText);

        ScrollView scroll = new ScrollView(this);
        listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        listContainer.setPadding(dp(16), dp(4), dp(16), dp(20));
        scroll.addView(listContainer);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        root.requestApplyInsets();
        loadModules();
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }

    private void loadModules() {
        statusText.setVisibility(View.VISIBLE);
        statusText.setText("Loading modules...");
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
                        items.add(new ModuleItem(id, name, ver, desc, icon));
                    }
                }
            }
            runOnUiThread(() -> renderModules(res.exitCode == 0, items));
        });
    }

    private void renderModules(boolean ok, List<ModuleItem> items) {
        listContainer.removeAllViews();
        if (!ok) {
            statusText.setVisibility(View.VISIBLE);
            statusText.setText("Grant root access to app.pu94x.altdb in SukiSU, then tap Refresh.");
            return;
        }
        if (items.isEmpty()) {
            statusText.setVisibility(View.VISIBLE);
            statusText.setText("No enabled modules with a WebUI found.");
            return;
        }
        statusText.setVisibility(View.GONE);
        for (ModuleItem m : items) {
            listContainer.addView(buildModuleCard(m));
        }
    }

    private View buildModuleCard(ModuleItem m) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(16), dp(14), dp(14), dp(14));

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#161F1C"));
        bg.setCornerRadius(dp(16));
        bg.setStroke(dp(1), Color.parseColor("#24332E"));
        card.setBackground(bg);

        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cardLp.bottomMargin = dp(10);
        card.setLayoutParams(cardLp);

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp =
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        colLp.rightMargin = dp(12);

        TextView title = new TextView(this);
        title.setText(m.version.isEmpty() ? m.name : m.name + "  " + m.version);
        title.setTextColor(Color.parseColor("#F3F4F6"));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setMaxLines(1);
        title.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(title);

        TextView sub = new TextView(this);
        sub.setText(m.description.isEmpty() ? m.id : m.description);
        sub.setTextColor(Color.parseColor("#9CA3AF"));
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        sub.setMaxLines(2);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        sub.setPadding(0, dp(3), 0, 0);
        textCol.addView(sub);

        card.addView(textCol, colLp);
        card.setOnClickListener(v -> openWebUI(m));

        TextView pinBtn = pillButton("Pin", "#11382B", "#34D399");
        pinBtn.setOnClickListener(v -> pinShortcut(m));
        card.addView(pinBtn);

        return card;
    }

    private TextView pillButton(String label, String bgHex, String fgHex) {
        TextView btn = new TextView(this);
        btn.setText(label);
        btn.setTextColor(Color.parseColor(fgHex));
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setPadding(dp(14), dp(8), dp(14), dp(8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(bgHex));
        bg.setCornerRadius(dp(99));
        btn.setBackground(bg);
        return btn;
    }

    private void openWebUI(ModuleItem m) {
        Intent i = new Intent(this, WebUIActivity.class);
        i.putExtra(WebUIActivity.EXTRA_MODULE_ID, m.id);
        i.putExtra(WebUIActivity.EXTRA_MODULE_NAME, m.name);
        startActivity(i);
    }

    private void pinShortcut(ModuleItem m) {
        ShortcutManager sm = getSystemService(ShortcutManager.class);
        if (sm == null || !sm.isRequestPinShortcutSupported()) {
            Toast.makeText(this, "Launcher does not support pinned shortcuts", Toast.LENGTH_SHORT).show();
            return;
        }
        executor.execute(() -> {
            Bitmap defaultModuleBmp = loadModuleBitmap(m);
            runOnUiThread(() -> showPinDialog(sm, m, defaultModuleBmp));
        });
    }

    private void showPinDialog(ShortcutManager sm, ModuleItem m, Bitmap moduleBmp) {
        pendingCustomBitmap = moduleBmp;
        final int[] selectedColor = {PALETTE[Math.abs(m.id.hashCode()) % PALETTE.length]};

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(14), dp(20), dp(8));
        box.setBackgroundColor(Color.parseColor("#161F1C"));

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        pendingPreview = new ImageView(this);
        LinearLayout.LayoutParams prevLp = new LinearLayout.LayoutParams(dp(56), dp(56));
        prevLp.rightMargin = dp(14);
        topRow.addView(pendingPreview, prevLp);

        LinearLayout inputs = new LinearLayout(this);
        inputs.setOrientation(LinearLayout.VERTICAL);

        EditText labelInput = styledEditText("Shortcut label", m.name, 24);
        EditText textInput = styledEditText("Icon text (2 chars)", defaultInitials(m.name), 3);
        inputs.addView(labelInput);
        inputs.addView(textInput);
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

        textInput.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(android.text.Editable s) {
                pendingCustomBitmap = null;
                refreshPreview.run();
            }
        });

        LinearLayout colorsRow = new LinearLayout(this);
        colorsRow.setOrientation(LinearLayout.HORIZONTAL);
        colorsRow.setPadding(0, dp(14), 0, dp(10));
        for (int color : PALETTE) {
            View dot = new View(this);
            GradientDrawable gd = new GradientDrawable();
            gd.setShape(GradientDrawable.OVAL);
            gd.setColor(color);
            gd.setStroke(dp(2), Color.parseColor("#ECFDF5"));
            dot.setBackground(gd);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(28), dp(28));
            dlp.rightMargin = dp(8);
            dot.setOnClickListener(v -> {
                selectedColor[0] = color;
                pendingCustomBitmap = null;
                refreshPreview.run();
            });
            colorsRow.addView(dot, dlp);
        }
        box.addView(colorsRow);

        LinearLayout imgRow = new LinearLayout(this);
        imgRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView pickBtn = pillButton("Pick Image", "#1E2925", "#A7F3D0");
        pickBtn.setOnClickListener(v -> {
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("image/*");
            startActivityForResult(pick, REQ_PICK_IMAGE);
        });
        TextView resetBtn = pillButton("Use Text", "#1E2925", "#9CA3AF");
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rlp.leftMargin = dp(10);
        resetBtn.setOnClickListener(v -> {
            pendingCustomBitmap = null;
            refreshPreview.run();
        });
        imgRow.addView(pickBtn);
        imgRow.addView(resetBtn, rlp);
        box.addView(imgRow);

        AlertDialog dlg = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Pin " + m.name)
                .setView(box)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Pin", (d, w) -> {
                    String label = labelInput.getText().toString().trim();
                    if (label.isEmpty()) label = m.name;
                    String txt = textInput.getText().toString().trim();
                    Bitmap bmp = pendingCustomBitmap != null
                            ? pendingCustomBitmap
                            : renderMonogramIcon(txt.isEmpty() ? defaultInitials(label) : txt, selectedColor[0]);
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
                })
                .create();
        dlg.show();
        Button pos = dlg.getButton(AlertDialog.BUTTON_POSITIVE);
        if (pos != null) pos.setTextColor(Color.parseColor("#34D399"));
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_IMAGE && resultCode == RESULT_OK && data != null) {
            Uri uri = data.getData();
            if (uri != null) {
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    Bitmap raw = BitmapFactory.decodeStream(in);
                    if (raw != null) {
                        pendingCustomBitmap = centerCropScale(raw, 192);
                        if (pendingCustomBitmap != raw) raw.recycle();
                        if (pendingPreview != null) {
                            pendingPreview.setImageBitmap(pendingCustomBitmap);
                        }
                    }
                } catch (Exception e) {
                    Toast.makeText(this, "Failed to load image", Toast.LENGTH_SHORT).show();
                }
            }
        }
    }

    private EditText styledEditText(String hint, String initial, int maxLen) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setText(initial);
        et.setSingleLine(true);
        et.setTextColor(Color.parseColor("#F3F4F6"));
        et.setHintTextColor(Color.parseColor("#6B7280"));
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        et.setFilters(new InputFilter[]{new InputFilter.LengthFilter(maxLen)});
        return et;
    }

    private Bitmap loadModuleBitmap(ModuleItem m) {
        String modDir = "/data/adb/modules/" + m.id;
        String[] candidates = new String[] {
                m.iconPath.isEmpty() ? null : modDir + "/" + m.iconPath,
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

        // Full-bleed dark background so any launcher mask (circle/squircle/teardrop) clips cleanly.
        c.drawColor(0xFF111917);

        // Keep text inside the adaptive icon 66/108 (~61%) safe zone.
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
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private static final class ModuleItem {
        final String id;
        final String name;
        final String version;
        final String description;
        final String iconPath;

        ModuleItem(String id, String name, String version, String description, String iconPath) {
            this.id = id;
            this.name = name;
            this.version = version;
            this.description = description;
            this.iconPath = iconPath;
        }
    }
}
