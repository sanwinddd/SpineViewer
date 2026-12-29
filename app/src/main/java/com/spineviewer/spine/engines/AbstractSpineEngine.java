package com.spineviewer.spine.engines;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.g2d.PolygonSpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureAtlas;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.Disposable;

import java.util.ArrayList;
import java.util.List;

/** One runtime's skeleton and pose. The preview owns the shared atlas, batch and camera. */
public abstract class AbstractSpineEngine implements Disposable {
    protected final List<String> animationNames = new ArrayList<>();
    protected final List<String> skinNames = new ArrayList<>();

    public List<String> getAnimations() { return animationNames; }
    public List<String> getSkins() { return skinNames; }

    public abstract void loadSkeleton(FileHandle skeletonFileHandle, TextureAtlas textureAtlas,
                                      float skeletonX, float skeletonY) throws Exception;
    public abstract void update(float delta);
    public abstract void draw(PolygonSpriteBatch batch);
    public abstract void renderDebug(Matrix4 projection);
    public abstract void setAnimation(String name, boolean loop);
    public abstract void setSkin(String name);
    public abstract void setSkins(List<String> skinNames);
}
