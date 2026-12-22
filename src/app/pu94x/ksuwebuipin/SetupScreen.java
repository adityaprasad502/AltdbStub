package app.pu94x.ksuwebuipin;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Build;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.concurrent.ExecutorService;

/** First-launch walkthrough: root access, app hiding and the risk notice. */
final class SetupScreen extends ScrollView {

    private final Activity activity;
    private final ThemeTokens t;
    private final ExecutorService executor;
    private final TextView rootStatus;
    private final TextView rootButton;
    private final FrameLayout rootBadge;
    private final LinearLayout page;
    private boolean asked;
    private boolean checking;
    private boolean granted;

    SetupScreen(Activity activity, ThemeTokens t, ExecutorService executor, Runnable onDone) {
        super(activity);
        this.activity = activity;
        this.t = t;
        this.executor = executor;
        setBackgroundColor(t.surface);
        setFillViewport(true);
        setClipToPadding(false);
        setClickable(true);

        page = Ui.column(activity);
        page.setPadding(dp(16), dp(32), dp(16), dp(16));
        addView(page);

        page.addView(Ui.text(activity, "Welcome", 14, 700, t.primary));
        page.addView(Ui.text(activity, "Set up", 45, 800, t.onSurface));
        page.addView(Ui.text(activity, "Three quick things before your modules.",
                16, 400, t.onSurfaceVariant));

        LinearLayout root = step(0, "Root access",
                "Allow this app in your root manager, then check.");
        rootBadge = (FrameLayout) ((LinearLayout) root.getChildAt(0)).getChildAt(0);
        rootStatus = Ui.text(activity, "Not checked yet", 13, 600, t.onSurface);
        root.addView(rootStatus, Ui.fill(dp(12)));
        rootButton = Ui.button(activity, t, "Check root access", R.drawable.ic_lock,
                t.primary, t.onPrimary, 48);
        rootButton.setOnClickListener(v -> checkRoot());
        root.addView(rootButton, Ui.fill(dp(12)));

        LinearLayout hide = step(1, "App hiding (optional)",
                "Banking and integrity apps may notice root apps. Add this package to your "
                        + "hide list, such as HMA-OSS.");
        TextView copy = Ui.button(activity, t, "Copy package name", 0,
                t.secondaryContainer, t.onSecondaryContainer, 48);
        copy.setOnClickListener(v -> copyPackageName());
        hide.addView(copy, Ui.fill(dp(12)));

        step(2, "Trusted modules only",
                "Module WebUIs run commands as root. Provided as is, without warranty.");

        page.addView(new View(activity), new LinearLayout.LayoutParams(0, dp(24), 1f));
        TextView done = Ui.button(activity, t, "Continue", 0,
                t.primaryContainer, t.onPrimaryContainer, 56);
        done.setOnClickListener(v -> {
            done.setEnabled(false);
            onDone.run();
        });
        page.addView(done, Ui.fill(0));
    }

    void applyInsets(int top, int bottom) {
        setPadding(0, top, 0, bottom);
    }

    /** Re-checks after a trip to the root manager. */
    void onReturn() {
        if (asked && !granted) checkRoot();
    }

    private void checkRoot() {
        if (checking || granted) return;
        checking = true;
        asked = true;
        rootStatus.setText("Checking…");
        executor.execute(() -> {
            SuShell.Result result = SuShell.run("id -u");
            boolean ok = result.exitCode == 0 && "0".equals(result.stdoutText().trim());
            post(() -> {
                checking = false;
                showRoot(ok);
            });
        });
    }

    private void showRoot(boolean ok) {
        granted = ok;
        rootStatus.setText(ok ? "Granted" : "Not granted yet");
        rootStatus.setTextColor(ok ? t.primary : t.onSurface);
        if (!ok) return;
        Ui.setLabel(rootButton, "Root access granted", R.drawable.ic_check);
        rootButton.setEnabled(false);
        rootButton.animate().alpha(0.6f).setDuration(200).start();

        View check = new Shapes.Badge(activity, 9, t.primary, t.onPrimary, "",
                activity.getDrawable(R.drawable.ic_check).mutate());
        // Fades the numbered shape so its lobes do not peek out behind the check.
        rootBadge.getChildAt(0).animate().alpha(0f).setDuration(150).start();
        rootBadge.addView(check);
        Spring pop = Spring.fast(0f, p -> {
            check.setScaleX(p);
            check.setScaleY(p);
        });
        check.setScaleX(0f);
        check.setScaleY(0f);
        pop.to(1f);
    }

    /** A card in the grouped list, led by a numbered shape. */
    private LinearLayout step(int index, String title, String message) {
        LinearLayout card = Ui.column(activity);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        Ui.Surface surface = new Ui.Surface(t.surfaceContainerHigh, t.ripple);
        surface.setCorners(index == 0 ? dp(28) : dp(6), index == 2 ? dp(28) : dp(6));
        card.setBackground(surface.drawable);

        LinearLayout header = Ui.row(activity);
        FrameLayout badge = new FrameLayout(activity);
        badge.addView(new Shapes.Badge(activity, 6 + index * 2, t.secondaryContainer,
                t.onSecondaryContainer, String.valueOf(index + 1), null));
        header.addView(badge, new LinearLayout.LayoutParams(dp(48), dp(48)));
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        titleLp.leftMargin = dp(16);
        header.addView(Ui.text(activity, title, 18, 700, t.onSurface), titleLp);
        card.addView(header, Ui.fill(0));
        card.addView(Ui.text(activity, message, 14, 400, t.onSurfaceVariant), Ui.fill(dp(12)));

        page.addView(card, Ui.fill(index == 0 ? dp(24) : dp(3)));
        return card;
    }

    private void copyPackageName() {
        ClipboardManager clipboard =
                (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText("Package name", activity.getPackageName()));
        // Android 13 and later show their own confirmation.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(activity, "Copied", Toast.LENGTH_SHORT).show();
        }
    }

    private int dp(int value) {
        return ThemeTokens.dp(activity, value);
    }
}
