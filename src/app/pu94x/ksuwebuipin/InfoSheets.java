package app.pu94x.ksuwebuipin;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The About and Update bottom sheets. */
final class InfoSheets {

    private static final String SITE_URL = "https://a.devh.in";
    private static final String REPO_URL = "https://github.com/adityaprasad502/KsuWebUIPin";

    private InfoSheets() {}

    static BottomSheet about(Activity activity, ThemeTokens t, String version, boolean rootGranted,
            Runnable checkUpdates) {
        BottomSheet sheet = new BottomSheet(activity, t);
        LinearLayout box = sheet.content;

        ImageView icon = new ImageView(activity);
        icon.setImageResource(R.mipmap.ic_launcher);
        Ui.clipRounded(icon, ThemeTokens.dp(activity, 24));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(
                ThemeTokens.dp(activity, 72), ThemeTokens.dp(activity, 72));
        iconLp.gravity = Gravity.CENTER_HORIZONTAL;
        box.addView(icon, iconLp);
        TextView name = Ui.text(activity, "KsuWebUIPin", 28, 700, t.onSurface);
        name.setGravity(Gravity.CENTER);
        box.addView(name, Ui.fill(ThemeTokens.dp(activity, 12)));
        TextView pkg = Ui.text(activity, "v" + version + "  ·  " + activity.getPackageName(),
                12, 400, t.onSurfaceVariant);
        pkg.setGravity(Gravity.CENTER);
        box.addView(pkg, Ui.fill(ThemeTokens.dp(activity, 4)));

        String[][] rows = {
                {"Root access", rootGranted ? "Granted" : "Not granted"},
                {"JS bridge", "exec · spawn · toast · fullScreen"},
                {"License", "MIT open source"},
        };
        for (int i = 0; i < rows.length; i++) {
            LinearLayout item = Ui.column(activity);
            int pad = ThemeTokens.dp(activity, 16);
            item.setPadding(pad, pad * 3 / 4, pad, pad * 3 / 4);
            Ui.Surface surface = new Ui.Surface(t.surfaceContainerHigh, t.ripple);
            float outer = ThemeTokens.dp(activity, 20);
            float inner = ThemeTokens.dp(activity, 4);
            surface.setCorners(i == 0 ? outer : inner, i == rows.length - 1 ? outer : inner);
            item.setBackground(surface.drawable);
            item.addView(Ui.text(activity, rows[i][0], 12, 500, t.onSurfaceVariant));
            item.addView(Ui.text(activity, rows[i][1], 16, 500, t.onSurface));
            box.addView(item, Ui.fill(ThemeTokens.dp(activity, i == 0 ? 20 : 2)));
        }

        TextView warning = Ui.text(activity, "Module WebUIs run with root (su). Open only modules "
                + "you trust. Provided as is, without warranty.", 13, 400, t.onTertiaryContainer);
        warning.setBackground(Ui.rounded(t.tertiaryContainer, ThemeTokens.dp(activity, 20)));
        int pad = ThemeTokens.dp(activity, 16);
        warning.setPadding(pad, pad, pad, pad);
        box.addView(warning, Ui.fill(ThemeTokens.dp(activity, 12)));

        TextView update = Ui.button(activity, t, "Check for updates", 0, t.primary, t.onPrimary, 56);
        update.setOnClickListener(v -> checkUpdates.run());
        box.addView(update, Ui.fill(ThemeTokens.dp(activity, 16)));

        LinearLayout links = Ui.row(activity);
        TextView site = Ui.button(activity, t, "a.devh.in", 0,
                t.secondaryContainer, t.onSecondaryContainer, 48);
        site.setOnClickListener(v -> openUrl(activity, SITE_URL));
        TextView repo = Ui.button(activity, t, "GitHub", 0,
                t.secondaryContainer, t.onSecondaryContainer, 48);
        repo.setOnClickListener(v -> openUrl(activity, REPO_URL));
        links.addView(site, new LinearLayout.LayoutParams(0, ThemeTokens.dp(activity, 48), 1f));
        LinearLayout.LayoutParams repoLp =
                new LinearLayout.LayoutParams(0, ThemeTokens.dp(activity, 48), 1f);
        repoLp.leftMargin = ThemeTokens.dp(activity, 8);
        links.addView(repo, repoLp);
        box.addView(links, Ui.fill(ThemeTokens.dp(activity, 8)));
        return sheet;
    }

    static BottomSheet update(Activity activity, ThemeTokens t, String version, String tag,
            String releaseUrl, String notes) {
        BottomSheet sheet = new BottomSheet(activity, t);
        LinearLayout box = sheet.content;
        box.addView(Ui.text(activity, "Update available", 28, 700, t.onSurface));
        box.addView(Ui.text(activity, "v" + version + "  →  " + tag, 14, 600, t.primary),
                Ui.fill(ThemeTokens.dp(activity, 4)));

        if (!notes.isEmpty()) {
            TextView body = Ui.text(activity, formatReleaseNotes(t, notes), 14, 400,
                    t.onSurfaceVariant);
            body.setLineSpacing(ThemeTokens.dp(activity, 3), 1.1f);
            body.setBackground(Ui.rounded(t.surfaceContainerHigh, ThemeTokens.dp(activity, 20)));
            int pad = ThemeTokens.dp(activity, 16);
            body.setPadding(pad, pad, pad, pad);
            box.addView(body, Ui.fill(ThemeTokens.dp(activity, 16)));
        }

        TextView go = Ui.button(activity, t, "Open GitHub releases", 0, t.primary, t.onPrimary, 56);
        go.setOnClickListener(v -> {
            sheet.dismissAnimated();
            openUrl(activity, releaseUrl);
        });
        box.addView(go, Ui.fill(ThemeTokens.dp(activity, 16)));
        TextView later = Ui.button(activity, t, "Later", 0,
                t.secondaryContainer, t.onSecondaryContainer, 48);
        later.setOnClickListener(v -> sheet.dismissAnimated());
        box.addView(later, Ui.fill(ThemeTokens.dp(activity, 8)));
        return sheet;
    }

    private static void openUrl(Activity activity, String url) {
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Toast.makeText(activity, "No browser found", Toast.LENGTH_SHORT).show();
        }
    }

    private static CharSequence formatReleaseNotes(ThemeTokens t, String md) {
        SpannableStringBuilder out = new SpannableStringBuilder();
        String[] lines = md.replace("\r\n", "\n").split("\n");
        Pattern inline = Pattern.compile("(\\*\\*([^*]+)\\*\\*|`([^`]+)`|\\[([^\\]]+)]\\([^)]+\\))");
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            if (out.length() > 0) out.append('\n');

            boolean isHeading = line.startsWith("#");
            if (isHeading) {
                line = line.replaceFirst("^#+\\s*", "");
            } else if (line.startsWith("- ") || line.startsWith("* ")) {
                line = "• " + line.substring(2).trim();
            }

            int lineStart = out.length();
            Matcher m = inline.matcher(line);
            int last = 0;
            while (m.find()) {
                if (m.start() > last) {
                    out.append(line.substring(last, m.start()));
                }
                int spanStart = out.length();
                if (m.group(2) != null) {
                    out.append(m.group(2));
                    out.setSpan(new StyleSpan(Typeface.BOLD), spanStart, out.length(),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    out.setSpan(new ForegroundColorSpan(t.onSurface), spanStart, out.length(),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                } else if (m.group(3) != null) {
                    out.append(m.group(3));
                    out.setSpan(new TypefaceSpan("monospace"), spanStart, out.length(),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                } else if (m.group(4) != null) {
                    out.append(m.group(4));
                }
                last = m.end();
            }
            if (last < line.length()) {
                out.append(line.substring(last));
            }
            if (isHeading) {
                out.setSpan(new StyleSpan(Typeface.BOLD), lineStart, out.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new ForegroundColorSpan(t.onSurface), lineStart, out.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        return out;
    }
}
