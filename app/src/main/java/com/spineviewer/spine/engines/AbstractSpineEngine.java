package com.spineviewer.spine.engines;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.g2d.PolygonSpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureAtlas;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.Disposable;

import java.util.ArrayList;
import java.util.List;

/** One runtime's skeleton and pose. The preview owns the shared atlas, batch and camera. */
public abstract class AbstractSpineEngine implements Disposable {
    protected final List<String> animationNames = new ArrayList<>();
    protected final List<String> skinNames = new ArrayList<>();
    private BoneOverlay overlay;

    public List<String> getAnimations() { return animationNames; }
    public List<String> getSkins() { return skinNames; }

    public abstract void loadSkeleton(FileHandle skeletonFileHandle, TextureAtlas textureAtlas,
                                      float skeletonX, float skeletonY) throws Exception;
    public abstract void update(float delta);
    /** Measure the current pose on load or on an explicit fit, never in the playback loop. */
    public abstract void getBounds(Vector2 offset, Vector2 size, FloatArray scratch);

    // Spine 1.6–2.0 pack position, colour and UV in five floats per vertex.
    protected static void includeVertices(Vector2 min, Vector2 max, float[] vertices) {
        for (int i = 0; i < vertices.length; i += 5) {
            min.x = Math.min(min.x, vertices[i]);
            min.y = Math.min(min.y, vertices[i + 1]);
            max.x = Math.max(max.x, vertices[i]);
            max.y = Math.max(max.y, vertices[i + 1]);
        }
    }

    public abstract void draw(PolygonSpriteBatch batch);
    /** Append start and end coordinates for each active bone, in world space. */
    public abstract void collectBones(FloatArray segments);

    public final void renderDebug(Matrix4 projection, float unitsPerDp) {
        if (overlay == null) overlay = new BoneOverlay();
        overlay.draw(this, projection, unitsPerDp);
    }

    @Override public void dispose() {
        if (overlay != null) overlay.dispose();
        overlay = null;
    }

    public abstract void setAnimation(String name, boolean loop);
    public abstract void setSkin(String name);
    public abstract void setSkins(List<String> skinNames);
}
