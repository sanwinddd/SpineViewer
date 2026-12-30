package com.spineviewer.ui;

import android.app.Activity;
import android.view.View;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.spineviewer.R;
import com.spineviewer.spine.SpineVersion;

import java.util.function.Consumer;

final class ViewerUi {
    private ViewerUi() {}

    /** Keep controls out of cutouts, gesture areas and the keyboard on edge-to-edge displays. */
    static void inset(Activity activity, View controls) {
        WindowCompat.setDecorFitsSystemWindows(activity.getWindow(), false);
        ViewCompat.setOnApplyWindowInsetsListener(controls, (view, insets) -> {
            Insets safe = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            return insets;
        });
        ViewCompat.requestApplyInsets(controls);
    }

    static void chooseRuntime(Activity activity, SpineVersion selected, SpineVersion automatic,
                              Consumer<SpineVersion> apply) {
        SpineVersion[] versions = SpineVersion.values();
        int offset = automatic == null ? 0 : 1;
        String[] labels = new String[versions.length + offset];
        int current = 0;
        if (offset == 1) labels[0] = activity.getString(R.string.auto_version, automatic.getDisplayName());
        for (int i = 0; i < versions.length; i++) {
            SpineVersion version = versions[versions.length - 1 - i];
            labels[i + offset] = activity.getString(R.string.runtime_label, version.getDisplayName());
            if (selected == version) current = i + offset;
        }
        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.runtime_title)
                .setSingleChoiceItems(labels, current, (dialog, index) -> {
                    dialog.dismiss();
                    apply.accept(index < offset ? null : versions[labels.length - 1 - index]);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }
}
