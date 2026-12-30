package com.spineviewer.ui;

import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Bundle;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.TooltipCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.badlogic.gdx.backends.android.AndroidApplication;
import com.badlogic.gdx.backends.android.AndroidApplicationConfiguration;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.spineviewer.R;
import com.spineviewer.databinding.ActivitySpinePreviewBinding;
import com.spineviewer.spine.PreviewFiles;
import com.spineviewer.spine.SpineFileInfo;
import com.spineviewer.spine.SpineVersion;
import com.spineviewer.spine.SpineViewerEngine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class SpinePreviewActivity extends AndroidApplication implements SpineViewerEngine.StateListener {
    private static final String EXTRA_SKELETON_URI = "skeleton_uri";
    private static final String EXTRA_ATLAS_URI = "atlas_uri";
    private static final String EXTRA_VERSION = "version";
    private static final String EXTRA_BINARY = "binary";
    private static final String EXTRA_CHILDREN_URI = "children_uri";
    private static final String EXTRA_NAME = "name";
    private static final String EXTRA_SAMPLE = "sample";

    private ActivitySpinePreviewBinding ui;
    private SpineViewerEngine engine;
    private Thread loader;
    private PreviewFiles files;
    private SpineVersion currentVersion;
    private boolean sample;
    private boolean paused;
    private boolean lightBackground;
    private boolean panelVisible = true;
    private List<String> animations;
    private List<String> skins;
    private int currentAnimIdx;
    private boolean[] selectedSkins;

    static Intent intentFor(Context context, SpineFileInfo info) {
        Intent intent = new Intent(context, SpinePreviewActivity.class)
                .putExtra(EXTRA_SKELETON_URI, info.skeletonUri.toString())
                .putExtra(EXTRA_NAME, info.name)
                .putExtra(EXTRA_VERSION, info.getEffectiveVersion().name())
                .putExtra(EXTRA_BINARY, info.isBinary);
        if (info.atlasUri != null) intent.putExtra(EXTRA_ATLAS_URI, info.atlasUri.toString());
        if (info.childrenUri != null) intent.putExtra(EXTRA_CHILDREN_URI, info.childrenUri.toString());
        return intent;
    }

    static Intent demoIntent(Context context) {
        return new Intent(context, SpinePreviewActivity.class)
                .putExtra(EXTRA_SAMPLE, true)
                .putExtra(EXTRA_VERSION, SpineVersion.V3_8.name());
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        ui = ActivitySpinePreviewBinding.inflate(getLayoutInflater());
        sample = getIntent().getBooleanExtra(EXTRA_SAMPLE, false);
        String version = getIntent().getStringExtra(EXTRA_VERSION);
        currentVersion = version == null ? SpineVersion.latest() : SpineVersion.valueOf(version);
        engine = new SpineViewerEngine(this);
        createGlView();
        ViewerUi.inset(this, ui.getRoot());
        bindControls();
        layoutDock(getResources().getConfiguration());
        loadVersion(currentVersion);
    }

    private void bindControls() {
        ui.tvTitle.setText(sample ? getString(R.string.sample_name) : getIntent().getStringExtra(EXTRA_NAME));
        ui.btnBack.setOnClickListener(v -> finish());
        ui.btnTogglePanel.setOnClickListener(v -> togglePanel());
        ui.btnResetCamera.setOnClickListener(v -> postRunnable(engine::resetCamera));
        ui.btnShowBones.setOnClickListener(v -> {
            boolean enabled = !v.isSelected();
            v.setSelected(enabled);
            describe(v, enabled ? R.string.hide_bones : R.string.show_bones);
            postRunnable(() -> engine.setShowBones(enabled));
        });
        ui.btnBackground.setOnClickListener(v -> {
            lightBackground = !lightBackground;
            boolean light = lightBackground;
            v.setSelected(light);
            postRunnable(() -> engine.setLightBackground(light));
            updateSystemBars();
        });
        if (sample) {
            ui.btnChangeVersion.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, 0, 0);
            ui.btnChangeVersion.setClickable(false);
            ui.btnChangeVersion.setFocusable(false);
        } else {
            ui.btnChangeVersion.setOnClickListener(v -> showVersionPicker());
        }
        ui.btnPause.setImageTintList(ColorStateList.valueOf(getColor(R.color.on_accent)));
        ui.btnPause.setOnClickListener(v -> {
            paused = !paused;
            boolean pause = paused;
            postRunnable(() -> engine.setPaused(pause));
            ui.btnPause.setImageResource(paused ? R.drawable.ic_play : R.drawable.ic_pause);
            describe(v, paused ? R.string.play : R.string.pause);
        });
        ui.btnPrevAnim.setOnClickListener(v -> stepAnimation(-1));
        ui.btnNextAnim.setOnClickListener(v -> stepAnimation(1));
        ui.spinnerAnimation.setOnClickListener(v -> showAnimationPicker());
        ui.spinnerSkin.setOnClickListener(v -> showSkinPicker());
        ui.tvTimeScale.setOnClickListener(v -> ui.seekTimeScale.setProgress(9));
        updateSpeed(1f);
        ui.seekTimeScale.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                float scale = (progress + 1) / 10f;
                updateSpeed(scale);
                postRunnable(() -> engine.setTimeScale(scale));
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        for (View button : new View[]{ui.btnBack, ui.btnTogglePanel, ui.btnResetCamera, ui.btnShowBones,
                ui.btnBackground, ui.btnPause, ui.btnPrevAnim, ui.btnNextAnim}) {
            TooltipCompat.setTooltipText(button, button.getContentDescription());
        }
        ui.stage.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> updateStage());
        ui.stageTools.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> updateStage());
    }

    private void describe(View button, int description) {
        button.setContentDescription(getString(description));
        TooltipCompat.setTooltipText(button, button.getContentDescription());
    }

    private void updateSpeed(float speed) {
        String formatted = getString(R.string.time_scale, speed);
        ui.tvTimeScale.setText(formatted);
        ui.tvTimeScale.setContentDescription(getString(R.string.reset_speed, formatted));
    }

    @Override public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        layoutDock(configuration);
    }

    // The GL activity survives rotation, so its existing views must adapt in place.
    private void layoutDock(Configuration config) {
        boolean landscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE;
        boolean wide = config.screenWidthDp >= 600 || (landscape && config.screenWidthDp >= 480);
        boolean compact = wide && config.screenHeightDp < 340;
        ui.labelAnimation.setVisibility(compact ? View.GONE : View.VISIBLE);
        ui.labelSkin.setVisibility(compact ? View.GONE : View.VISIBLE);
        ui.controlPanel.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        int gap = wide ? 0 : Math.round(7 * getResources().getDisplayMetrics().density);
        for (int i = 0; i < ui.controlPanel.getChildCount(); i++) {
            View row = ui.controlPanel.getChildAt(i);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) row.getLayoutParams();
            lp.width = wide ? 0 : LinearLayout.LayoutParams.MATCH_PARENT;
            // On small landscape displays keep the speed slider usable beside the buttons.
            lp.weight = !wide ? 0 : (i == 0 && config.screenWidthDp < 600 ? 0.78f : 1);
            lp.topMargin = lp.bottomMargin = gap;
            row.setLayoutParams(lp);
        }
        ui.stage.post(this::updateStage);
    }

    private void updateStage() {
        if (isFinishing() || isDestroyed() || ui.stage.getWidth() == 0) return;
        int[] xy = new int[2];
        ui.stage.getLocationInWindow(xy);
        boolean compact = ui.stage.getHeight() < 148 * getResources().getDisplayMetrics().density;
        ui.stageTools.setOrientation(compact ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        int top = panelVisible ? xy[1] : 0;
        int toolsWidth = ui.stageTools.getMeasuredWidth()
                + ((FrameLayout.LayoutParams) ui.stageTools.getLayoutParams()).getMarginEnd();
        boolean rtl = ui.stage.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        int left = panelVisible ? xy[0] + (rtl ? toolsWidth : 0) : 0;
        int width = panelVisible ? ui.stage.getWidth() - toolsWidth : ui.getRoot().getWidth();
        int height = panelVisible ? ui.stage.getHeight() : ui.getRoot().getHeight();
        postRunnable(() -> engine.setStage(left, top, width, height));
    }

    private void togglePanel() {
        panelVisible = !panelVisible;
        ui.panels.setVisibility(panelVisible ? View.VISIBLE : View.INVISIBLE);
        ui.btnTogglePanel.setImageResource(panelVisible ? R.drawable.ic_expand : R.drawable.ic_collapse);
        ui.btnTogglePanel.setBackgroundResource(panelVisible ? 0 : R.drawable.bg_tool);
        describe(ui.btnTogglePanel, panelVisible ? R.string.hide_controls : R.string.show_controls);
        updateSystemBars();
        ui.stage.post(this::updateStage);
    }

    private void updateSystemBars() {
        ui.previewHeader.setBackgroundResource(lightBackground ? R.color.stage_light : R.color.stage);
        int primary = getColor(lightBackground ? R.color.stage : R.color.text_primary);
        ui.tvTitle.setTextColor(primary);
        ui.tvStatus.setTextColor(getColor(lightBackground ? R.color.light_secondary : R.color.text_secondary));
        ui.btnBack.setImageTintList(ColorStateList.valueOf(primary));
        ui.btnTogglePanel.setImageTintList(ColorStateList.valueOf(
                panelVisible ? primary : getColor(R.color.text_primary)));
        WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(getWindow(), ui.getRoot());
        bars.setAppearanceLightNavigationBars(lightBackground);
        bars.setAppearanceLightStatusBars(lightBackground);
        bars.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        if (panelVisible) bars.show(WindowInsetsCompat.Type.systemBars());
        else bars.hide(WindowInsetsCompat.Type.systemBars());
    }

    private void createGlView() {
        AndroidApplicationConfiguration config = new AndroidApplicationConfiguration();
        config.numSamples = 2;
        config.useImmersiveMode = false; // Only the expand button should hide system bars.
        config.disableAudio = true;
        config.useAccelerometer = false;
        config.useCompass = false;
        View surface = initializeForView(engine, config);
        setContentView(surface);
        addContentView(ui.getRoot(), new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        ScaleGestureDetector scale = new ScaleGestureDetector(this,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override public boolean onScale(ScaleGestureDetector detector) {
                        float factor = detector.getScaleFactor();
                        postRunnable(() -> engine.onZoom(factor));
                        return true;
                    }
                });
        GestureDetector gestures = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onDoubleTap(MotionEvent e) {
                postRunnable(engine::resetCamera);
                return true;
            }
            @Override public boolean onSingleTapUp(MotionEvent e) { return true; }
            @Override public boolean onScroll(MotionEvent start, MotionEvent now, float dx, float dy) {
                if (!scale.isInProgress() && now.getPointerCount() == 1) {
                    postRunnable(() -> engine.onPan(-dx, -dy));
                }
                return true;
            }
        });
        surface.setOnTouchListener((v, event) -> {
            scale.onTouchEvent(event);
            boolean handled = gestures.onTouchEvent(event);
            if (handled && event.getActionMasked() == MotionEvent.ACTION_UP) v.performClick();
            return true;
        });
    }

    void loadVersion(SpineVersion version) {
        currentVersion = version;
        ui.btnChangeVersion.setText(getString(R.string.version_badge, version.getDisplayName()));
        ui.btnChangeVersion.setContentDescription(sample
                ? getString(R.string.runtime_label, version.getDisplayName())
                : getString(R.string.runtime_for, ui.tvTitle.getText(), version.getDisplayName()));
        ui.tvStatus.setText(R.string.loading);
        ui.previewProgress.setVisibility(View.VISIBLE);
        ui.btnChangeVersion.setEnabled(false);
        animations = skins = null;
        updateEnabled();
        if (files != null) {
            postRunnable(() -> engine.load(files, version));
            return;
        }

        loader = new Thread(() -> {
            try {
                PreviewFiles prepared = sample ? PreviewFiles.sample(getFiles().internal("sample"))
                        : PreviewFiles.prepare(getApplicationContext(), uriExtra(EXTRA_SKELETON_URI),
                            getIntent().getBooleanExtra(EXTRA_BINARY, false),
                            uriExtra(EXTRA_ATLAS_URI), uriExtra(EXTRA_CHILDREN_URI));
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        prepared.delete();
                        return;
                    }
                    files = prepared;
                    postRunnable(() -> engine.load(prepared, version));
                });
            } catch (Exception e) {
                if (!Thread.currentThread().isInterrupted()) onError(e.getMessage());
            }
        }, "Spine file loader");
        loader.start();
    }

    private Uri uriExtra(String key) {
        String value = getIntent().getStringExtra(key);
        return value == null ? null : Uri.parse(value);
    }

    @Override protected void onDestroy() {
        if (loader != null) loader.interrupt();
        if (files != null) files.delete();
        super.onDestroy();
    }

    private void showVersionPicker() {
        ViewerUi.chooseRuntime(this, currentVersion, null, version -> {
            if (version != currentVersion || animations == null) loadVersion(version);
        });
    }

    @Override public void onLoaded(List<String> animations, List<String> skins, SpineVersion version) {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed() || version != currentVersion) return;
            this.animations = animations;
            this.skins = skins;
            currentAnimIdx = 0;
            selectedSkins = new boolean[skins.size()];
            if (!skins.isEmpty()) selectedSkins[0] = true;
            ui.previewProgress.setVisibility(View.GONE);
            ui.btnChangeVersion.setEnabled(!sample);
            ui.tvStatus.setText(getString(R.string.counts, quantity(R.plurals.animation_count, animations.size()),
                    quantity(R.plurals.skin_count, skins.size())));
            updateEnabled();
        });
    }

    private String quantity(int resource, int count) {
        return getResources().getQuantityString(resource, count, count);
    }

    private void updateEnabled() {
        int count = animations == null ? 0 : animations.size();
        int skinCount = skins == null ? 0 : skins.size();
        ui.btnShowBones.setEnabled(animations != null);
        ui.btnResetCamera.setEnabled(animations != null);
        ui.btnPause.setEnabled(count > 0);
        ui.seekTimeScale.setEnabled(count > 0);
        ui.tvTimeScale.setEnabled(count > 0);
        ui.btnPrevAnim.setEnabled(count > 1);
        ui.btnNextAnim.setEnabled(count > 1);
        setPicker(ui.spinnerAnimation, R.string.animation, count, count > 0 ? animations.get(0) : null);
        setPicker(ui.spinnerSkin, R.string.skin, skinCount, skinCount > 0 ? skins.get(0) : null);
    }

    private void setPicker(TextView picker, int label, int count, String value) {
        String text = value == null ? getString(R.string.none) : value;
        picker.setEnabled(count > 1);
        picker.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, count > 1 ? R.drawable.ic_down : 0, 0);
        picker.setText(text);
        picker.setContentDescription(getString(R.string.change_selection, getString(label), text));
    }

    private void showAnimationPicker() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.select_animation)
                .setSingleChoiceItems(animations.toArray(new String[0]), currentAnimIdx, (dialog, index) -> {
                    dialog.dismiss();
                    selectAnimation(index);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void stepAnimation(int direction) {
        selectAnimation((currentAnimIdx + direction + animations.size()) % animations.size());
    }

    private void selectAnimation(int index) {
        if (currentAnimIdx == index) return;
        currentAnimIdx = index;
        String name = animations.get(index);
        setPicker(ui.spinnerAnimation, R.string.animation, animations.size(), name);
        postRunnable(() -> engine.setAnimation(name));
    }

    AlertDialog showSkinPicker() {
        String[] names = skins.toArray(new String[0]);
        boolean[] choices = selectedSkins.clone();
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.select_skins)
                .setNegativeButton(R.string.cancel, null);
        if (sample) {
            // Each colour variant covers every slot, so the sample has one active skin.
            int current = 0;
            for (int i = 0; i < choices.length; i++) if (choices[i]) current = i;
            dialog.setSingleChoiceItems(names, current, (d, index) -> {
                Arrays.fill(choices, false);
                choices[index] = true;
                applySkins(choices);
                d.dismiss();
            });
        } else {
            dialog.setMultiChoiceItems(names, choices, (d, index, checked) -> {
                choices[index] = checked;
                boolean any = false;
                for (boolean selected : choices) any |= selected;
                ((AlertDialog) d).getButton(DialogInterface.BUTTON_POSITIVE).setEnabled(any);
            }).setPositiveButton(R.string.apply, (d, which) -> applySkins(choices));
        }
        return dialog.show();
    }

    private void applySkins(boolean[] choices) {
        if (Arrays.equals(selectedSkins, choices)) return;
        List<String> active = new ArrayList<>();
        for (int i = 0; i < choices.length; i++) if (choices[i]) active.add(skins.get(i));
        if (active.isEmpty()) return;
        selectedSkins = choices;
        setPicker(ui.spinnerSkin, R.string.skin, skins.size(),
                active.size() == 1 ? active.get(0) : quantity(R.plurals.skin_count, active.size()));
        postRunnable(() -> engine.setSkins(active));
    }

    @Override public void onError(String message) {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            ui.previewProgress.setVisibility(View.GONE);
            ui.tvStatus.setText(R.string.preview_error);
            boolean canChangeRuntime = files != null && !sample;
            ui.btnChangeVersion.setEnabled(canChangeRuntime);
            String help = getString(canChangeRuntime ? R.string.version_error : R.string.file_error);
            MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.preview_error)
                    .setMessage(message == null ? help : help + "\n\n" + message)
                    .setNegativeButton(R.string.back, (d, which) -> finish());
            if (canChangeRuntime) {
                dialog.setPositiveButton(R.string.change_version, (d, which) -> showVersionPicker());
            }
            dialog.show();
        });
    }
}
