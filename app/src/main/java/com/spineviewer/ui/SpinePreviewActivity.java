package com.spineviewer.ui;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.badlogic.gdx.backends.android.AndroidApplication;
import com.badlogic.gdx.backends.android.AndroidApplicationConfiguration;
import com.spineviewer.R;
import com.spineviewer.spine.PreviewFiles;
import com.spineviewer.spine.SpineFileInfo;
import com.spineviewer.spine.SpineVersion;
import com.spineviewer.spine.SpineViewerEngine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Full-screen Spine animation preview.
 * Extends AndroidApplication to host the libGDX GL view.
 */
public class SpinePreviewActivity extends AndroidApplication
        implements SpineViewerEngine.StateListener {

    private static final String EXTRA_SKELETON_URI = "skeleton_uri";
    private static final String EXTRA_ATLAS_URI    = "atlas_uri";
    private static final String EXTRA_VERSION      = "version";
    private static final String EXTRA_BINARY       = "binary";
    private static final String EXTRA_CHILDREN_URI = "children_uri";

    private SpineViewerEngine engine;

    // UI
    private View controlPanel;
    private Spinner spinnerAnimation;
    private android.widget.Button btnSkin;
    private SeekBar seekTimeScale;
    private TextView tvTimeScale, tvStatus, tvVersion;
    private ImageButton btnTogglePanel, btnResetCamera, btnShowBones;
    private ImageButton btnPause, btnPrev, btnNext, btnChangeVersion;

    // Touch
    private ScaleGestureDetector scaleDetector;
    private float lastTouchX, lastTouchY;
    private boolean panelVisible = true;
    private boolean showBones = false;

    // State
    private SpineVersion currentVersion;
    private Thread loader;
    private PreviewFiles files;
    private boolean paused;
    private List<String> animations;
    private List<String> skins;
    private int currentAnimIdx = 0;
    private boolean[] selectedSkins;

    static Intent intentFor(Context context, SpineFileInfo info) {
        Intent intent = new Intent(context, SpinePreviewActivity.class);
        intent.putExtra(EXTRA_SKELETON_URI, info.skeletonUri.toString());
        if (info.atlasUri != null)
            intent.putExtra(EXTRA_ATLAS_URI, info.atlasUri.toString());
        intent.putExtra(EXTRA_VERSION, info.getEffectiveVersion().name());
        intent.putExtra(EXTRA_BINARY, info.isBinary);
        if (info.childrenUri != null) {
            intent.putExtra(EXTRA_CHILDREN_URI, info.childrenUri.toString());
        }
        return intent;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Set our custom layout (which includes the GL container + UI overlay)
        setContentView(R.layout.activity_spine_preview);

        String versionName = getIntent().getStringExtra(EXTRA_VERSION);
        currentVersion = versionName != null ? SpineVersion.valueOf(versionName) : SpineVersion.latest();
        engine = new SpineViewerEngine(this);
        bindViews();
        createGlView();
        loadVersion(currentVersion);
    }

    private void bindViews() {
        controlPanel     = findViewById(R.id.control_panel);
        spinnerAnimation = findViewById(R.id.spinner_animation);
        btnSkin          = findViewById(R.id.spinner_skin);
        seekTimeScale    = findViewById(R.id.seek_time_scale);
        tvTimeScale      = findViewById(R.id.tv_time_scale);
        tvStatus         = findViewById(R.id.tv_status);
        tvVersion        = findViewById(R.id.tv_version_badge);
        btnTogglePanel   = findViewById(R.id.btn_toggle_panel);
        btnResetCamera   = findViewById(R.id.btn_reset_camera);
        btnShowBones     = findViewById(R.id.btn_show_bones);
        btnPause         = findViewById(R.id.btn_pause);
        btnPrev          = findViewById(R.id.btn_prev_anim);
        btnNext          = findViewById(R.id.btn_next_anim);
        btnChangeVersion = findViewById(R.id.btn_change_version);

        tvVersion.setText("v" + currentVersion.getDisplayName());
        tvStatus.setText("Loading…");

        seekTimeScale.setMax(19);
        seekTimeScale.setProgress(9);
        tvTimeScale.setText("1.0×");
        seekTimeScale.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                float scale = (p + 1) / 10f;
                tvTimeScale.setText(String.format(Locale.getDefault(), "%.1f×", scale));
                postRunnable(() -> engine.setTimeScale(scale));
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });

        btnTogglePanel.setOnClickListener(v -> {
            panelVisible = !panelVisible;
            controlPanel.setVisibility(panelVisible ? View.VISIBLE : View.GONE);
        });

        btnResetCamera.setOnClickListener(v -> postRunnable(engine::resetCamera));

        btnShowBones.setOnClickListener(v -> {
            showBones = !showBones;
            boolean show = showBones;
            postRunnable(() -> engine.setShowBones(show));
            btnShowBones.setAlpha(showBones ? 1.0f : 0.4f);
        });

        btnPause.setOnClickListener(v -> {
            paused = !paused;
            boolean pause = paused;
            postRunnable(() -> engine.setPaused(pause));
            btnPause.setImageResource(paused
                    ? android.R.drawable.ic_media_play
                    : android.R.drawable.ic_media_pause);
        });

        btnPrev.setOnClickListener(v -> stepAnimation(-1));
        btnNext.setOnClickListener(v -> stepAnimation(1));

        btnChangeVersion.setOnClickListener(v -> showVersionPicker());

        ImageButton btnBack = findViewById(R.id.btn_back);
        if (btnBack != null) btnBack.setOnClickListener(v -> finish());

        spinnerAnimation.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                if (animations == null || pos == currentAnimIdx || pos < 0 || pos >= animations.size()) return;
                selectAnimation(pos);
            }
            @Override public void onNothingSelected(AdapterView<?> p) {}
        });

        btnSkin.setOnClickListener(v -> showSkinPicker());

        // Pinch-to-zoom
        scaleDetector = new ScaleGestureDetector(this,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override public boolean onScale(ScaleGestureDetector d) {
                        float scale = d.getScaleFactor();
                        postRunnable(() -> engine.onZoom(scale));
                        return true;
                    }
                });
    }

    void loadVersion(SpineVersion version) {
        currentVersion = version;
        tvVersion.setText("v" + version.getDisplayName());
        tvStatus.setText("Loading…");
        btnChangeVersion.setEnabled(false);
        animations = skins = null;
        spinnerAnimation.setAdapter(null);
        if (files != null) {
            postRunnable(() -> engine.load(files, version));
            return;
        }

        Uri skeleton = Uri.parse(getIntent().getStringExtra(EXTRA_SKELETON_URI));
        String atlas = getIntent().getStringExtra(EXTRA_ATLAS_URI);
        String children = getIntent().getStringExtra(EXTRA_CHILDREN_URI);
        boolean binary = getIntent().getBooleanExtra(EXTRA_BINARY, false);
        loader = new Thread(() -> {
            try {
                PreviewFiles prepared = PreviewFiles.prepare(getApplicationContext(), skeleton, binary,
                        atlas == null ? null : Uri.parse(atlas), children == null ? null : Uri.parse(children));
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        prepared.delete();
                        return;
                    }
                    files = prepared;
                    postRunnable(() -> engine.load(prepared, version));
                });
            } catch (Exception e) {
                if (!Thread.currentThread().isInterrupted()) onError("Failed to load skeleton: " + e.getMessage());
            }
        }, "Spine file loader");
        loader.start();
    }

    @Override
    protected void onDestroy() {
        if (loader != null) loader.interrupt();
        if (files != null) files.delete();
        super.onDestroy();
    }

    private void createGlView() {
        FrameLayout container = findViewById(R.id.gl_container);
        AndroidApplicationConfiguration config = new AndroidApplicationConfiguration();
        config.useGL30 = false;
        config.numSamples = 2;
        config.disableAudio = true;
        config.useAccelerometer = false;
        config.useCompass = false;

        // initializeForView creates the GL surface; we embed it in our container
        View glView = initializeForView(engine, config);
        container.addView(glView, 0,
                new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT));

        // Touch on GL view
        glView.setOnTouchListener(this::onGlTouch);
    }

    private boolean onGlTouch(View v, MotionEvent event) {
        scaleDetector.onTouchEvent(event);
        if (!scaleDetector.isInProgress()) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    lastTouchX = event.getX();
                    lastTouchY = event.getY();
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (event.getPointerCount() == 1) {
                        float dx = event.getX() - lastTouchX;
                        float dy = event.getY() - lastTouchY;
                        postRunnable(() -> engine.onPan(dx, dy));
                        lastTouchX = event.getX();
                        lastTouchY = event.getY();
                    }
                    break;
            }
        }
        return true;
    }

    private void stepAnimation(int dir) {
        if (animations == null || animations.isEmpty()) return;
        selectAnimation((currentAnimIdx + dir + animations.size()) % animations.size());
        spinnerAnimation.setSelection(currentAnimIdx);
    }

    private void selectAnimation(int position) {
        currentAnimIdx = position;
        String name = animations.get(position);
        postRunnable(() -> engine.setAnimation(name));
    }

    private void showVersionPicker() {
        SpineVersion[] versions = SpineVersion.values();
        String[] labels = new String[versions.length];
        int sel = 0;
        for (int i = 0; i < versions.length; i++) {
            labels[i] = "Spine " + versions[i].getDisplayName();
            if (versions[i] == currentVersion) sel = i;
        }
        new AlertDialog.Builder(this)
                .setTitle("Switch Runtime Version")
                .setSingleChoiceItems(labels, sel, (dialog, which) -> {
                    dialog.dismiss();
                    if (versions[which] != currentVersion) {
                        loadVersion(versions[which]);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ─── StateListener ──────────────────────────────────────────────────────

    @Override
    public void onLoaded(List<String> animations, List<String> skins, SpineVersion version) {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            this.animations = animations;
            this.skins = skins;
            currentAnimIdx = 0;
            selectedSkins = new boolean[skins.size()];
            if (!skins.isEmpty()) selectedSkins[0] = true;
            btnChangeVersion.setEnabled(true);
            tvStatus.setText("✓  " + animations.size() + " animations  •  "
                    + skins.size() + " skins");
            tvVersion.setText("v" + version.getDisplayName());

            ArrayAdapter<String> animAdapter = new ArrayAdapter<>(this,
                    android.R.layout.simple_spinner_item, animations);
            animAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            spinnerAnimation.setAdapter(animAdapter);

            updateSkinButton(activeSkins());
        });
    }

    private void showSkinPicker() {
        if (skins == null || skins.isEmpty()) return;
        String[] labels = skins.toArray(new String[0]);
        boolean[] checked = selectedSkins.clone();

        new AlertDialog.Builder(this)
                .setTitle("Select Skins (multi-select)")
                .setMultiChoiceItems(labels, checked, (dialog, which, isChecked) -> {
                    checked[which] = isChecked;
                })
                .setPositiveButton("Apply", (dialog, which) -> {
                    // Ensure at least one skin is selected
                    boolean anySelected = false;
                    for (boolean b : checked) if (b) { anySelected = true; break; }
                    if (!anySelected && checked.length > 0) checked[0] = true;
                    if (Arrays.equals(selectedSkins, checked)) return;
                    selectedSkins = checked;
                    List<String> active = activeSkins();
                    updateSkinButton(active);
                    postRunnable(() -> engine.setSkins(active));
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private List<String> activeSkins() {
        List<String> active = new ArrayList<>();
        for (int i = 0; i < skins.size(); i++) {
            if (selectedSkins[i]) active.add(skins.get(i));
        }
        return active;
    }

    private void updateSkinButton(List<String> active) {
        if (active.isEmpty()) {
            btnSkin.setText("none");
        } else if (active.size() == 1) {
            btnSkin.setText(active.get(0));
        } else {
            btnSkin.setText(active.size() + " skins selected");
        }
    }

    @Override
    public void onError(String message) {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            btnChangeVersion.setEnabled(true);
            tvStatus.setText("⚠ " + message);
            new AlertDialog.Builder(this)
                    .setTitle("Load Error — Spine " + currentVersion.getDisplayName())
                    .setMessage(message + "\n\nTry a different runtime version?")
                    .setPositiveButton("Switch Version", (d, w) -> showVersionPicker())
                    .setNegativeButton("Close", (d, w) -> finish())
                    .show();
        });
    }
}
