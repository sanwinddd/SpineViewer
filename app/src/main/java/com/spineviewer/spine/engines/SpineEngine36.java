package com.spineviewer.spine.engines;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.g2d.PolygonSpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureAtlas;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.Array;

import com.spineviewer.spine.runtime.v36.Animation;
import com.spineviewer.spine.runtime.v36.AnimationState;
import com.spineviewer.spine.runtime.v36.AnimationStateData;
import com.spineviewer.spine.runtime.v36.Skeleton;
import com.spineviewer.spine.runtime.v36.SkeletonData;
import com.spineviewer.spine.runtime.v36.SkeletonJson;
import com.spineviewer.spine.runtime.v36.SkeletonBinary;
import com.spineviewer.spine.runtime.v36.SkeletonRenderer;
import com.spineviewer.spine.runtime.v36.Skin;

import java.util.List;

/**
 * Spine 3.6 viewer engine.
 * Uses the bundled spine-libgdx-3.6 runtime.
 */
public class SpineEngine36 extends AbstractSpineEngine {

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

        // Collect animation names
        Array<Animation> anims = skeletonData.getAnimations();
        for (int i = 0; i < anims.size; i++) {
            animationNames.add(anims.get(i).getName());
        }

        // Collect skin names
        Array<Skin> skins = skeletonData.getSkins();
        for (int i = 0; i < skins.size; i++) {
            skinNames.add(skins.get(i).getName());
        }

        // Build skeleton and center on screen
        skeleton = new Skeleton(skeletonData);
        skeleton.setToSetupPose();
        skeleton.updateWorldTransform();
        skeleton.setX(skeletonX);
        skeleton.setY(skeletonY);

        AnimationStateData stateData = new AnimationStateData(skeletonData);
        animationState = new AnimationState(stateData);
    }

    @Override
    public void update(float delta) {
        animationState.update(delta);
        animationState.apply(skeleton);
        skeleton.updateWorldTransform();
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
            skeleton.updateCache();
            skeleton.setSlotsToSetupPose();
        }
    }

    @Override
    public void setSkins(List<String> skinNames) {
        if (skeleton == null || skinNames == null || skinNames.isEmpty()) return;
        if (skinNames.size() == 1) { setSkin(skinNames.get(0)); return; }
        // Build combined skin in reverse order: last selected first for priority
        Skin combined = new Skin("combined");
        int slotCount = skeleton.getSlots().size;
        Array<String> names = new Array<>();
        for (int idx = skinNames.size() - 1; idx >= 0; idx--) {
            Skin skin = skeleton.getData().findSkin(skinNames.get(idx));
            if (skin == null) continue;
            for (int i = 0; i < slotCount; i++) {
                names.clear();
                skin.findNamesForSlot(i, names);
                for (int j = 0; j < names.size; j++) {
                    String attName = names.get(j);
                    com.spineviewer.spine.runtime.v36.attachments.Attachment att = skin.getAttachment(i, attName);
                    if (att != null) combined.addAttachment(i, attName, att);
                }
            }
        }
        skeleton.setSkin(combined);
        skeleton.updateCache();
        // For each slot, use the best attachment from the combined skin
        var slots = skeleton.getSlots();
        for (int i = 0; i < slotCount; i++) {
            names.clear();
            combined.findNamesForSlot(i, names);
            if (names.size > 0)
                slots.get(i).setAttachment(combined.getAttachment(i, names.get(0)));
            else
                slots.get(i).setAttachment(null);
        }
    }
}
