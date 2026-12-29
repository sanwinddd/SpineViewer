package com.spineviewer.spine;

import android.util.Log;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.PolygonSpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureAtlas;
import com.badlogic.gdx.math.MathUtils;
import com.spineviewer.spine.engines.AbstractSpineEngine;

import java.util.List;

/**
 * One GL session per preview. All mutations run on the GL thread via AndroidApplication.postRunnable,
 * which also requests a frame for gestures and controls while continuous rendering is off.
 */
public final class SpineViewerEngine extends ApplicationAdapter {
    public interface StateListener {
        void onLoaded(List<String> animations, List<String> skins, SpineVersion version);
        void onError(String message);
    }

    private final StateListener listener;
    private final OrthographicCamera camera = new OrthographicCamera();
    private PolygonSpriteBatch batch;
    private TextureAtlas atlas;
    private AbstractSpineEngine runtime;
    private float skeletonX, skeletonY;
    private boolean cameraDirty = true;
    private boolean poseDirty;
    private boolean showBones;
    private boolean paused;
    private float timeScale = 1f;

    public SpineViewerEngine(StateListener listener) {
        this.listener = listener;
    }

    @Override
    public void create() {
        Gdx.graphics.setContinuousRendering(false);
        batch = new PolygonSpriteBatch();
    }

    /** Changing runtime keeps the GL surface, batch and uploaded textures alive. */
    public void load(PreviewFiles files, SpineVersion version) {
        if (runtime != null) {
            runtime.dispose();
            runtime = null;
        }
        try {
            if (atlas == null) atlas = files.uploadAtlas();
            skeletonX = Gdx.graphics.getWidth() / 2f;
            skeletonY = Gdx.graphics.getHeight() / 3f;
            resetCamera();

            AbstractSpineEngine next = SpineEngineFactory.create(version);
            next.loadSkeleton(files.skeleton, atlas, skeletonX, skeletonY);
            if (!next.getAnimations().isEmpty()) next.setAnimation(next.getAnimations().get(0), true);
            if (!next.getSkins().isEmpty()) next.setSkin(next.getSkins().get(0));
            runtime = next;
            poseDirty = true;
        } catch (Exception e) {
            updateRenderMode();
            Log.e("SpineViewerEngine", "Failed to load skeleton", e);
            listener.onError("Failed to load skeleton: " + e.getMessage());
            return;
        }
        updateRenderMode();
        listener.onLoaded(runtime.getAnimations(), runtime.getSkins(), version);
    }

    private boolean playing() {
        return runtime != null && !paused && !runtime.getAnimations().isEmpty();
    }

    private void updateRenderMode() {
        Gdx.graphics.setContinuousRendering(playing());
    }

    @Override
    public void resume() {
        updateRenderMode();
    }

    public void setPaused(boolean paused) {
        this.paused = paused;
        updateRenderMode();
    }

    public void setTimeScale(float scale) { timeScale = scale; }
    public void setShowBones(boolean show) { showBones = show; }

    public void setAnimation(String name) {
        if (runtime == null) return;
        runtime.setAnimation(name, true);
        poseDirty = true;
    }

    public void setSkins(List<String> skins) {
        if (runtime == null) return;
        runtime.setSkins(skins);
        poseDirty = true;
    }

    public void onZoom(float scaleFactor) {
        camera.zoom = MathUtils.clamp(camera.zoom / scaleFactor, 0.1f, 10f);
        cameraDirty = true;
    }

    public void onPan(float dx, float dy) {
        camera.translate(-dx * camera.zoom, dy * camera.zoom);
        cameraDirty = true;
    }

    public void resetCamera() {
        camera.zoom = 1f;
        camera.position.set(skeletonX, skeletonY, 0);
        cameraDirty = true;
    }

    @Override
    public void resize(int width, int height) {
        camera.viewportWidth = width;
        camera.viewportHeight = height;
        cameraDirty = true;
    }

    @Override
    public void render() {
        Gdx.gl.glClearColor(0.15f, 0.15f, 0.18f, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        if (runtime == null) return;

        if (cameraDirty) {
            camera.update(false); // Only the combined matrix is used, no picking or frustum culling.
            batch.setProjectionMatrix(camera.combined);
            cameraDirty = false;
        }
        boolean playing = playing();
        if (playing || poseDirty) {
            float delta = playing ? Math.min(Gdx.graphics.getDeltaTime(), 0.033f) * timeScale : 0f;
            runtime.update(delta);
            poseDirty = false;
        }
        batch.begin();
        runtime.draw(batch);
        batch.end();
        if (showBones) runtime.renderDebug(camera.combined);
    }

    @Override
    public void dispose() {
        if (runtime != null) runtime.dispose();
        if (atlas != null) atlas.dispose();
        if (batch != null) batch.dispose();
        // libGDX can retain the last AndroidApplication until another preview starts.
        runtime = null;
        atlas = null;
        batch = null;
    }
}
