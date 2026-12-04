package xyz.zood.george;

import android.content.Context;
import android.content.res.ColorStateList;

import androidx.annotation.ColorRes;
import androidx.annotation.NonNull;

import com.google.android.material.button.MaterialButton;

/**
 * The one way to recolour a button in code, so fills, text and icons stay consistent with the theme's Zood.Button
 * styles: a filled button gets an action colour fill with text and icon in action_on_fill; a text button gets its
 * text and icon in the same action colour. Disabled buttons use the same greys everywhere.
 */
public final class Buttons {
    private Buttons() {}

    private static final int[][] STATES = {{-android.R.attr.state_enabled}, {}};

    /** A filled button in one of the four action colours (action_blue, action_positive, action_draft, action_destructive). */
    public static void filled(@NonNull MaterialButton button, @ColorRes int action) {
        Context context = button.getContext();
        button.setBackgroundTintList(new ColorStateList(STATES,
                new int[]{context.getColor(R.color.outline), context.getColor(action)}));
        ColorStateList onFill = new ColorStateList(STATES,
                new int[]{context.getColor(R.color.text_secondary), context.getColor(R.color.action_on_fill)});
        button.setTextColor(onFill);
        button.setIconTint(onFill);
    }

    /** A text (borderless or outlined) button whose text and icon are both the given action colour. */
    public static void text(@NonNull MaterialButton button, @ColorRes int action) {
        Context context = button.getContext();
        ColorStateList color = new ColorStateList(STATES,
                new int[]{context.getColor(R.color.text_tertiary), context.getColor(action)});
        button.setTextColor(color);
        button.setIconTint(color);
    }
}
