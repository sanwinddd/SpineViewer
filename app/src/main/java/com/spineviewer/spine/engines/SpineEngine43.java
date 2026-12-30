package com.spineviewer.spine.engines;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.g2d.PolygonSpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureAtlas;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.Array;

import com.spineviewer.spine.runtime.v43.Animation;
import com.spineviewer.spine.runtime.v43.AnimationState;
import com.spineviewer.spine.runtime.v43.AnimationStateData;
import com.spineviewer.spine.runtime.v43.Physics;
import com.spineviewer.spine.runtime.v43.Skeleton;
import com.spineviewer.spine.runtime.v43.SkeletonData;
import com.spineviewer.spine.runtime.v43.SkeletonJson;
import com.spineviewer.spine.runtime.v43.SkeletonBinary;
import com.spineviewer.spine.runtime.v43.SkeletonRenderer;
import com.spineviewer.spine.runtime.v43.Skin;

import java.util.List;

/**
 * Spine 4.3 viewer engine.
 * Uses the bundled spine-libgdx-4.3 runtime.
 * Requires libgdx 1.13.0+ (LongSet, JsonMatcher, Array factory constructor).
 * API changes vs 4.2: setToSetupPose() -> setupPose(), setSlotsToSetupPose() -> setupPoseSlots().
 */
public class SpineEngine43 extends AbstractSpineEngine {

    private SkeletonRenderer skeletonRenderer;
    private Skeleton skeleton;
    private AnimationState animationState;

    @Override
    public void loadSkeleton(FileHandle skeletonFileHandle, TextureAtlas textureAtlas,
                             float skeletonX, float skeletonY) throws Exception {
        skeletonRenderer = new SkeletonRenderer();
        skeletonRenderer.setPremultipliedAlphaColors(false);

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
        skeleton.setupPose();                              // renamed from setToSetupPose() in 4.3
        skeleton.updateWorldTransform(Physics.update);
        skeleton.setX(skeletonX);
        skeleton.setY(skeletonY);

        AnimationStateData stateData = new AnimationStateData(skeletonData);
        animationState = new AnimationState(stateData);
    }

    @Override
    public void update(float delta) {
        animationState.update(delta);
        animationState.apply(skeleton);
        skeleton.updateWorldTransform(Physics.update);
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
            var pose = bone.getAppliedPose();
            float x = pose.getWorldX();
            float y = pose.getWorldY();
            float length = bone.getData().getLength();
            segments.add(x, y, x + length * pose.getA(), y + length * pose.getC());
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
            skeleton.setupPoseSlots();                     // renamed from setSlotsToSetupPose() in 4.3
        }
    }

    @Override
    public void setSkins(List<String> skinNames) {
        if (skeleton == null || skinNames == null || skinNames.isEmpty()) return;
        if (skinNames.size() == 1) { setSkin(skinNames.get(0)); return; }
        // Build combined skin in reverse: last selected skin first for priority
        Skin combined = new Skin("combined");
        for (int idx = skinNames.size() - 1; idx >= 0; idx--) {
            Skin skin = skeleton.getData().findSkin(skinNames.get(idx));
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
            if (first[i] != null) slots.get(i).getPose().setAttachment(first[i].getAttachment());
        }
    }
}
