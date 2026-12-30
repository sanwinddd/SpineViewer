package com.spineviewer.spine.engines;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.g2d.PolygonSpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureAtlas;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.Array;

import com.spineviewer.spine.runtime.v42.Animation;
import com.spineviewer.spine.runtime.v42.AnimationState;
import com.spineviewer.spine.runtime.v42.AnimationStateData;
import com.spineviewer.spine.runtime.v42.Skeleton;
import com.spineviewer.spine.runtime.v42.SkeletonData;
import com.spineviewer.spine.runtime.v42.SkeletonJson;
import com.spineviewer.spine.runtime.v42.SkeletonBinary;
import com.spineviewer.spine.runtime.v42.SkeletonRenderer;
import com.spineviewer.spine.runtime.v42.Skin;

import java.util.List;

/**
 * Spine 4.2 viewer engine.
 * Uses the bundled spine-libgdx-4.2 runtime.
 * Note: Physics is an inner enum of Skeleton in 4.2 (Skeleton.Physics).
 */
public class SpineEngine42 extends AbstractSpineEngine {

    private SkeletonRenderer skeletonRenderer;
    private Skeleton skeleton;
    private AnimationState animationState;

    @Override
    public void loadSkeleton(FileHandle skeletonFileHandle, TextureAtlas textureAtlas,
                             float skeletonX, float skeletonY) throws Exception {
        skeletonRenderer = new SkeletonRenderer();
        skeletonRenderer.setPremultipliedAlpha(false);

        SkeletonData skeletonData;
        if (skeletonFileHandle.extension().equals("skel")) {
            SkeletonBinary binary = new SkeletonBinary(textureAtlas);
            binary.setScale(1.0f);
            skeletonData = binary.readSkeletonData(skeletonFileHandle);
        } else {
            SkeletonJson json = new SkeletonJson(textureAtlas);
            json.setScale(1.0f);
            skeletonData = json.readSkeletonData(skeletonFileHandle);
        }

        Array<Animation> anims = skeletonData.getAnimations();
        for (int i = 0; i < anims.size; i++) animationNames.add(anims.get(i).getName());
        Array<Skin> skins = skeletonData.getSkins();
        for (int i = 0; i < skins.size; i++) skinNames.add(skins.get(i).getName());

        skeleton = new Skeleton(skeletonData);
        skeleton.setToSetupPose();
        // Physics is an inner enum of Skeleton in 4.2
        skeleton.updateWorldTransform(Skeleton.Physics.update);
        skeleton.setX(skeletonX);
        skeleton.setY(skeletonY);

        AnimationStateData stateData = new AnimationStateData(skeletonData);
        animationState = new AnimationState(stateData);
    }

    @Override
    public void update(float delta) {
        animationState.update(delta);
        animationState.apply(skeleton);
        skeleton.updateWorldTransform(Skeleton.Physics.update);
    }

    @Override
    public void getBounds(Vector2 offset, Vector2 size, FloatArray scratch) {
        skeleton.getBounds(offset, size, scratch);
    }

    @Override
    public void draw(PolygonSpriteBatch batch) {
        skeletonRenderer.draw(batch, skeleton);
    }

    @Override
    public void collectBones(FloatArray segments) {
        var bones = skeleton.getBones();
        for (int i = 0; i < bones.size; i++) {
            var bone = bones.get(i);
            if (!bone.isActive()) continue;
            float x = bone.getWorldX();
            float y = bone.getWorldY();
            float length = bone.getData().getLength();
            segments.add(x, y, x + length * bone.getA(), y + length * bone.getC());
        }
    }

    @Override
    public void setAnimation(String name, boolean loop) {
        animationState.setAnimation(0, name, loop);
    }

    @Override
    public void setSkin(String name) {
        if (skeleton != null) {
            skeleton.setSkin(name);
            skeleton.setSlotsToSetupPose();
        }
    }

    @Override
    public void setSkins(List<String> skinNames) {
        if (skeleton == null || skinNames == null || skinNames.isEmpty()) return;
        if (skinNames.size() == 1) { setSkin(skinNames.get(0)); return; }
        // Build combined skin in reverse order: last selected first for priority
        Skin combined = new Skin("combined");
        for (int i = skinNames.size() - 1; i >= 0; i--) {
            Skin skin = skeleton.getData().findSkin(skinNames.get(i));
            if (skin != null) combined.addSkin(skin);
        }
        skeleton.setSkin(combined);
        // Preserve the first attachment per slot without rescanning the skin for every slot.
        var slots = skeleton.getSlots();
        Skin.SkinEntry[] first = new Skin.SkinEntry[slots.size];
        for (var entry : combined.getAttachments()) {
            int slot = entry.getSlotIndex();
            if (first[slot] == null) first[slot] = entry;
        }
        for (int i = 0; i < slots.size; i++) {
            slots.get(i).setAttachment(first[i] == null ? null : first[i].getAttachment());
        }
    }
}
