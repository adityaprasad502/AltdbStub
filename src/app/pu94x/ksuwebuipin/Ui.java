package app.pu94x.ksuwebuipin;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ImageSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Shared building blocks: type scale, shape-morphing surfaces and buttons. */
final class Ui {

    private Ui() {}

    static int dp(View v, int value) {
        return ThemeTokens.dp(v.getContext(), value);
    }

    static TextView text(Context ctx, CharSequence value, float sp, int weight, int color) {
        TextView view = new TextView(ctx);
        view.setText(value);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTextColor(color);
        view.setTypeface(Typeface.create(Typeface.SANS_SERIF, weight, false));
        return view;
    }

    static GradientDrawable rounded(int color, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        return d;
    }

    /** Ripple surface whose four corners can be changed at runtime. */
    static final class Surface {
        final RippleDrawable drawable;
        private final GradientDrawable content;
        private final GradientDrawable mask;

        Surface(int color, int rippleColor) {
            content = rounded(color, 0);
            mask = rounded(Color.WHITE, 0);
            drawable = new RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask);
        }

        void setCorners(float top, float bottom) {
            float[] radii = {top, top, top, top, bottom, bottom, bottom, bottom};
            content.setCornerRadii(radii);
            mask.setCornerRadii(radii);
        }

        void setColor(int color) {
            content.setColor(color);
        }
    }

    /**
     * Springs the corners between rest and pressed radii (the M3 Expressive shape morph).
     * The returned spring holds the pressed shape while at 1, for selected or expanded states.
     */
    @SuppressLint("ClickableViewAccessibility")
    static Spring morphOnPress(View view, Surface surface,
            float top, float bottom, float pressedTop, float pressedBottom) {
        surface.setCorners(top, bottom);
        view.setBackground(surface.drawable);
        float[] press = {0f};
        float[] hold = {0f};
        Runnable apply = () -> {
            float p = Math.max(press[0], hold[0]);
            surface.setCorners(
                    Math.max(0f, top + (pressedTop - top) * p),
                    Math.max(0f, bottom + (pressedBottom - bottom) * p));
        };
        Spring pressing = Spring.fast(0f, p -> {
            press[0] = p;
            apply.run();
        });
        view.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                pressing.to(1f);
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                pressing.to(0f);
            }
            return false;
        });
        return Spring.fast(0f, p -> {
            hold[0] = p;
            apply.run();
        });
    }

    /** Grows or collapses a section of a vertical layout; drive the result between 0 and 1. */
    static Spring reveal(View section, boolean shown) {
        section.setVisibility(shown ? View.VISIBLE : View.GONE);
        return Spring.effects(shown ? 1f : 0f, p -> {
            ViewGroup.LayoutParams lp = section.getLayoutParams();
            if (p >= 1f) {
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            } else {
                View parent = (View) section.getParent();
                int width = parent.getWidth() - parent.getPaddingLeft() - parent.getPaddingRight();
                section.measure(
                        View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                lp.height = Math.round(section.getMeasuredHeight() * Math.max(0f, p));
            }
            section.setAlpha(Math.max(0f, Math.min(1f, p)));
            section.setVisibility(p <= 0f ? View.GONE : View.VISIBLE);
            section.setLayoutParams(lp);
        });
    }

    /** Pill button, optionally with a leading icon; squares off while pressed. */
    static TextView button(Context ctx, ThemeTokens t, String label, int iconRes,
            int background, int foreground, int heightDp) {
        TextView btn = text(ctx, label, heightDp >= 56 ? 16 : 14, 600, foreground);
        btn.setGravity(Gravity.CENTER);
        int height = ThemeTokens.dp(ctx, heightDp);
        int side = ThemeTokens.dp(ctx, heightDp >= 56 ? 24 : 16);
        btn.setMinHeight(height);
        btn.setPadding(side, 0, side, 0);
        setLabel(btn, label, iconRes);
        btn.setClickable(true);
        btn.setFocusable(true);
        float full = height / 2f;
        float pressed = ThemeTokens.dp(ctx, 12);
        morphOnPress(btn, new Surface(background, t.ripple), full, full, pressed, pressed);
        return btn;
    }

    /** Sets a button's label, with a leading icon in the text color when one is given. */
    static void setLabel(TextView btn, String label, int iconRes) {
        btn.setContentDescription(label);
        if (iconRes == 0) {
            btn.setText(label);
            return;
        }
        Context ctx = btn.getContext();
        Drawable icon = ctx.getDrawable(iconRes).mutate();
        icon.setTint(btn.getCurrentTextColor());
        int size = ThemeTokens.dp(ctx, 20);
        icon.setBounds(0, 0, size, size);
        // An inline span keeps icon and label centered together at any button width.
        SpannableString content = new SpannableString("\u00a0\u2002" + label);
        content.setSpan(new CenteredIcon(icon), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        btn.setText(content);
    }

    /** 48dp icon button. */
    static ImageView iconButton(Context ctx, ThemeTokens t, int iconRes,
            int background, int foreground, String description) {
        ImageView btn = new ImageView(ctx);
        btn.setImageResource(iconRes);
        btn.setImageTintList(ColorStateList.valueOf(foreground));
        int pad = ThemeTokens.dp(ctx, 13);
        btn.setPadding(pad, pad, pad, pad);
        btn.setContentDescription(description);
        btn.setTooltipText(description);
        btn.setClickable(true);
        btn.setFocusable(true);
        float full = ThemeTokens.dp(ctx, 24);
        float pressed = ThemeTokens.dp(ctx, 12);
        morphOnPress(btn, new Surface(background, t.ripple), full, full, pressed, pressed);
        return btn;
    }

    /** Inline icon centered on the text's own midline, without changing the line height. */
    private static final class CenteredIcon extends ImageSpan {
        CenteredIcon(Drawable icon) {
            super(icon);
        }

        @Override
        public int getSize(Paint paint, CharSequence text, int start, int end,
                Paint.FontMetricsInt fm) {
            return getDrawable().getBounds().width();
        }

        @Override
        public void draw(Canvas canvas, CharSequence text, int start, int end, float x,
                int top, int y, int bottom, Paint paint) {
            Paint.FontMetricsInt metrics = paint.getFontMetricsInt();
            float middle = y + (metrics.ascent + metrics.descent) / 2f;
            canvas.save();
            canvas.translate(x, middle - getDrawable().getBounds().height() / 2f);
            getDrawable().draw(canvas);
            canvas.restore();
        }
    }

    static void clipRounded(View view, float radius) {
        view.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline outline) {
                outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius);
            }
        });
        view.setClipToOutline(true);
    }

    static LinearLayout column(Context ctx) {
        LinearLayout layout = new LinearLayout(ctx);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    static LinearLayout row(Context ctx) {
        LinearLayout layout = new LinearLayout(ctx);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    static LinearLayout.LayoutParams fill(int topMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = topMargin;
        return lp;
    }
}
