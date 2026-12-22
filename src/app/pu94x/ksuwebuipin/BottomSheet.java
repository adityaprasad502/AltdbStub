package app.pu94x.ksuwebuipin;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;

/** Modal M3 bottom sheet with spring entrance, drag-to-dismiss and keyboard avoidance. */
class BottomSheet extends Dialog {

    final ThemeTokens t;
    final LinearLayout content;
    private final View scrim;
    private final ScrollView sheet;
    private final Spring spring;
    private boolean closing;

    @SuppressLint("ClickableViewAccessibility")
    BottomSheet(Activity activity, ThemeTokens t) {
        super(activity, R.style.SheetTheme);
        this.t = t;

        FrameLayout root = new FrameLayout(activity);
        scrim = new View(activity);
        scrim.setBackgroundColor(Color.BLACK);
        scrim.setAlpha(0f);
        scrim.setContentDescription("Close");
        scrim.setOnClickListener(v -> dismissAnimated());
        root.addView(scrim);

        content = Ui.column(activity);
        int side = ThemeTokens.dp(activity, 24);
        content.setPadding(side, 0, side, 0);

        View handle = new View(activity);
        handle.setBackground(Ui.rounded(t.outlineVariant, ThemeTokens.dp(activity, 2)));
        FrameLayout handleArea = new FrameLayout(activity);
        handleArea.addView(handle, new FrameLayout.LayoutParams(
                ThemeTokens.dp(activity, 32), ThemeTokens.dp(activity, 4), Gravity.CENTER));
        content.addView(handleArea, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ThemeTokens.dp(activity, 36)));

        sheet = new ScrollView(activity);
        float radius = ThemeTokens.dp(activity, 28);
        android.graphics.drawable.GradientDrawable bg = Ui.rounded(t.surfaceContainer, 0);
        bg.setCornerRadii(new float[] {radius, radius, radius, radius, 0, 0, 0, 0});
        sheet.setBackground(bg);
        sheet.setClipToOutline(true);
        sheet.setClickable(true);
        sheet.addView(content);
        int maxWidth = ThemeTokens.dp(activity, 640);
        int width = Math.min(maxWidth, activity.getResources().getDisplayMetrics().widthPixels);
        root.addView(sheet, new FrameLayout.LayoutParams(
                width, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));

        spring = Spring.spatial(0f, this::apply);

        float[] downY = new float[1];
        handleArea.setOnTouchListener((v, event) -> {
            float dy = Math.max(0f, event.getRawY() - downY[0]);
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downY[0] = event.getRawY();
                    break;
                case MotionEvent.ACTION_MOVE:
                    sheet.setTranslationY(dy);
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (dy > sheet.getHeight() / 4f) dismissAnimated();
                    else sheet.animate().translationY(0f).setDuration(200).start();
                    break;
                default:
                    break;
            }
            return true;
        });

        root.setOnApplyWindowInsetsListener((v, insets) -> {
            var bars = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            var ime = insets.getInsets(WindowInsets.Type.ime());
            // Margins on the sheet only, so the scrim still covers the whole window.
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) sheet.getLayoutParams();
            lp.topMargin = bars.top + ThemeTokens.dp(activity, 24);
            lp.leftMargin = bars.left;
            lp.rightMargin = bars.right;
            sheet.setLayoutParams(lp);
            content.setPadding(side, 0, side,
                    Math.max(bars.bottom, ime.bottom) + ThemeTokens.dp(activity, 20));
            return WindowInsets.CONSUMED;
        });
        setContentView(root);
    }

    private void apply(float p) {
        sheet.setTranslationY((1f - p) * sheet.getHeight());
        scrim.setAlpha(Math.max(0f, Math.min(1f, p)) * 0.45f);
    }

    @Override
    public void show() {
        Window window = getWindow();
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        window.setDecorFitsSystemWindows(false);
        window.setNavigationBarContrastEnforced(false);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        sheet.setAlpha(0f);
        super.show();
        WindowInsetsController ctrl = window.getInsetsController();
        if (ctrl != null) {
            ctrl.setSystemBarsAppearance(
                    t.isDark ? 0 : WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
        }
        sheet.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                sheet.getViewTreeObserver().removeOnPreDrawListener(this);
                sheet.setAlpha(1f);
                apply(0f);
                spring.to(1f);
                return true;
            }
        });
    }

    void dismissAnimated() {
        if (closing) return;
        closing = true;
        float from = 1f - sheet.getTranslationY() / Math.max(1, sheet.getHeight());
        float scrimFrom = scrim.getAlpha();
        sheet.animate()
                .translationY(sheet.getHeight())
                .setDuration(from > 0 ? 200 : 0)
                .setInterpolator(new android.view.animation.AccelerateInterpolator())
                .setUpdateListener(a -> scrim.setAlpha(scrimFrom * (1f - a.getAnimatedFraction())))
                .withEndAction(() -> {
                    if (isShowing()) dismiss();
                })
                .start();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        dismissAnimated();
    }
}
