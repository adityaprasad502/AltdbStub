package app.pu94x.ksuwebuipin;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Bitmap;
import android.graphics.drawable.Icon;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.List;

/** Customizes a module shortcut, then adds it or updates the one already added. */
final class PinSheet extends BottomSheet {

    private final CropView preview;
    private final TextView cropHint;
    private final EditText labelInput;
    private final EditText monogramInput;
    private final LinearLayout monogramOptions;
    private final Spring reveal;
    private boolean optionsShown;
    private final Ui.Surface monogramSegment;
    private final Ui.Surface imageSegment;
    private final TextView monogramButton;
    private final TextView imageButton;
    private final Spring[] swatchSprings = new Spring[IconArt.PALETTE.length];
    private final Module module;
    private final Runnable pickImage;
    private final ShortcutInfo existing;
    private Bitmap image;
    private boolean useImage;
    private int color;

    PinSheet(Activity activity, ThemeTokens t, ShortcutManager shortcuts, Module module,
            ShortcutInfo existing, Runnable pickImage, Runnable onSaved) {
        super(activity, t);
        this.module = module;
        this.pickImage = pickImage;
        this.existing = existing;
        image = module.icon;
        useImage = image != null;
        color = IconArt.accentFor(module.id);
        String savedText = IconArt.initials(module.name);
        String savedLabel = module.name;
        if (existing != null) {
            // Start from what is on the home screen now.
            SharedPreferences saved = Shortcuts.choices(activity);
            Bitmap icon = Shortcuts.icon(activity, module.id);
            useImage = saved.getBoolean(module.id + ".image", useImage);
            savedText = saved.getString(module.id + ".text", savedText);
            color = saved.getInt(module.id + ".color", color);
            if (useImage && icon != null) image = icon;
            if (existing.getShortLabel() != null) savedLabel = existing.getShortLabel().toString();
        }
        String action = existing == null ? "Add shortcut" : "Update shortcut";

        TextView title = Ui.text(activity, action, 24, 700, t.onSurface);
        title.setGravity(Gravity.CENTER);
        content.addView(title, Ui.fill(0));

        preview = new CropView(activity);
        preview.setContentDescription("Shortcut icon preview");
        Ui.clipRounded(preview, dp(28));
        LinearLayout.LayoutParams previewLp = new LinearLayout.LayoutParams(dp(160), dp(160));
        previewLp.gravity = Gravity.CENTER_HORIZONTAL;
        previewLp.topMargin = dp(16);
        content.addView(preview, previewLp);
        cropHint = Ui.text(activity, "Drag or pinch to crop", 12, 400, t.onSurfaceVariant);
        cropHint.setGravity(Gravity.CENTER);
        content.addView(cropHint, Ui.fill(dp(8)));

        labelInput = field("Shortcut label", savedLabel, 24);
        content.addView(labelInput, Ui.fill(dp(12)));

        // Connected button group: the selected segment morphs to a full pill.
        LinearLayout group = Ui.row(activity);
        monogramSegment = new Ui.Surface(t.surfaceContainerHighest, t.ripple);
        imageSegment = new Ui.Surface(t.surfaceContainerHighest, t.ripple);
        monogramButton = segment("Monogram", monogramSegment);
        imageButton = segment("Image", imageSegment);
        monogramButton.setOnClickListener(v -> select(false));
        imageButton.setOnClickListener(v -> {
            if (useImage || image == null) this.pickImage.run();
            else select(true);
        });
        LinearLayout.LayoutParams first = new LinearLayout.LayoutParams(0, dp(48), 1f);
        LinearLayout.LayoutParams second = new LinearLayout.LayoutParams(0, dp(48), 1f);
        second.leftMargin = dp(2);
        group.addView(monogramButton, first);
        group.addView(imageButton, second);
        content.addView(group, Ui.fill(dp(16)));

        monogramOptions = Ui.column(activity);
        monogramInput = field("Icon text (max 3)", savedText, 3);
        monogramOptions.addView(monogramInput, Ui.fill(dp(12)));
        LinearLayout swatches = Ui.row(activity);
        for (int i = 0; i < IconArt.PALETTE.length; i++) {
            swatches.addView(swatch(i), new LinearLayout.LayoutParams(0, dp(48), 1f));
        }
        monogramOptions.addView(swatches, Ui.fill(dp(8)));
        content.addView(monogramOptions, Ui.fill(0));
        optionsShown = !useImage;
        reveal = Ui.reveal(monogramOptions, optionsShown);

        TextView pin = Ui.button(activity, t, action, 0, t.primary, t.onPrimary, 56);
        pin.setOnClickListener(v -> {
            pin(activity, shortcuts);
            dismissAnimated();
            onSaved.run();
        });
        content.addView(pin, Ui.fill(dp(16)));

        monogramInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                select(false);
            }
        });
        refresh();
    }

    void setImage(Bitmap picked) {
        image = picked;
        select(true);
    }

    private void select(boolean imageMode) {
        useImage = imageMode;
        refresh();
    }

    private void refresh() {
        boolean cropping = useImage && image != null;
        preview.show(cropping ? image : monogramIcon(), cropping);
        // Space stays reserved so switching modes does not shift the sheet.
        cropHint.setVisibility(cropping ? View.VISIBLE : View.INVISIBLE);
        style(monogramButton, monogramSegment, !useImage, true);
        style(imageButton, imageSegment, useImage, false);
        imageButton.setText(useImage ? "Change image" : "Image");
        if (optionsShown == useImage) {
            optionsShown = !useImage;
            reveal.to(optionsShown ? 1f : 0f);
        }
        for (int i = 0; i < swatchSprings.length; i++) {
            swatchSprings[i].to(!useImage && IconArt.PALETTE[i] == color ? 1f : 0f);
        }
    }

    private void style(TextView button, Ui.Surface surface, boolean selected, boolean leading) {
        float outer = dp(24);
        float inner = selected ? outer : dp(8);
        float left = leading ? outer : inner;
        float right = leading ? inner : outer;
        surface.setColor(selected ? t.primary : t.surfaceContainerHighest);
        ((android.graphics.drawable.GradientDrawable) surface.drawable.getDrawable(0))
                .setCornerRadii(new float[] {left, left, right, right, right, right, left, left});
        ((android.graphics.drawable.GradientDrawable) surface.drawable.getDrawable(1))
                .setCornerRadii(new float[] {left, left, right, right, right, right, left, left});
        button.setTextColor(selected ? t.onPrimary : t.onSurface);
        button.setSelected(selected);
    }

    private TextView segment(String label, Ui.Surface surface) {
        TextView view = Ui.text(getContext(), label, 14, 600, t.onSurface);
        view.setGravity(Gravity.CENTER);
        view.setBackground(surface.drawable);
        view.setClickable(true);
        view.setFocusable(true);
        return view;
    }

    /** A color dot that morphs from circle to rounded square, with a check, when selected. */
    private View swatch(int index) {
        int value = IconArt.PALETTE[index];
        FrameLayout cell = new FrameLayout(getContext());
        TextView dot = Ui.text(getContext(), "✓", 14, 700, IconArt.onColor(value));
        dot.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable shape = Ui.rounded(value, dp(16));
        dot.setBackground(shape);
        cell.addView(dot, new FrameLayout.LayoutParams(dp(32), dp(32), Gravity.CENTER));
        swatchSprings[index] = Spring.fast(0f, p -> {
            shape.setCornerRadius(Math.max(0f, dp(16) - dp(7) * p));
            dot.setTextColor(ThemeTokens.blend(
                    IconArt.onColor(value) & 0x00FFFFFF, IconArt.onColor(value),
                    Math.max(0f, Math.min(1f, p))));
        });
        dot.setTextColor(0);
        cell.setContentDescription("Icon color " + (index + 1));
        cell.setOnClickListener(v -> {
            color = value;
            select(false);
        });
        return cell;
    }

    private EditText field(String hint, String initial, int maxLength) {
        EditText input = new EditText(getContext());
        input.setHint(hint);
        input.setText(initial);
        input.setSingleLine(true);
        input.setTextSize(16);
        input.setTextColor(t.onSurface);
        input.setHintTextColor(t.onSurfaceVariant);
        input.setMinHeight(dp(56));
        input.setPadding(dp(16), 0, dp(16), 0);
        input.setBackground(Ui.rounded(t.surfaceContainerHighest, dp(16)));
        input.setFilters(new InputFilter[] {new InputFilter.LengthFilter(maxLength)});
        return input;
    }

    private Bitmap monogramIcon() {
        String text = monogramInput.getText().toString().trim();
        return IconArt.monogram(text.isEmpty() ? IconArt.initials(module.name) : text, color);
    }

    private void pin(Activity activity, ShortcutManager shortcuts) {
        try {
            String label = labelInput.getText().toString().trim();
            if (label.isEmpty()) label = module.name;
            Intent launch = WebUIActivity.launchIntent(activity, module.id, label);
            Bitmap icon = preview.render(IconArt.SIZE);
            ShortcutInfo info = new ShortcutInfo.Builder(activity, Shortcuts.idFor(module.id))
                    .setShortLabel(label)
                    .setLongLabel(label + " WebUI")
                    .setIcon(Icon.createWithAdaptiveBitmap(IconArt.adaptive(icon)))
                    .setIntent(launch)
                    .build();
            String text = monogramInput.getText().toString().trim();
            Shortcuts.save(activity, module.id, icon, useImage && image != null, text, color,
                    module.icon != null);
            // Also refreshes a shortcut the launcher still remembers.
            shortcuts.updateShortcuts(List.of(info));
            if (existing != null) {
                // Not requesting again avoids a second copy on the home screen.
                Toast.makeText(activity, "Shortcut updated", Toast.LENGTH_SHORT).show();
            } else {
                shortcuts.requestPinShortcut(info, null);
            }
        } catch (Exception e) {
            Toast.makeText(activity, "Failed to save shortcut", Toast.LENGTH_SHORT).show();
        }
    }

    private int dp(int value) {
        return ThemeTokens.dp(getContext(), value);
    }
}
