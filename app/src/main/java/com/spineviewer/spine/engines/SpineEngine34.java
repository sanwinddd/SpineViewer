package com.spineviewer.spine.engines;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.g2d.PolygonSpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureAtlas;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.Array;

import com.spineviewer.spine.runtime.v34.Animation;
import com.spineviewer.spine.runtime.v34.AnimationState;
import com.spineviewer.spine.runtime.v34.AnimationStateData;
import com.spineviewer.spine.runtime.v34.Skeleton;
import com.spineviewer.spine.runtime.v34.SkeletonData;
import com.spineviewer.spine.runtime.v34.SkeletonJson;
import com.spineviewer.spine.runtime.v34.SkeletonBinary;
import com.spineviewer.spine.runtime.v34.SkeletonRenderer;
import com.spineviewer.spine.runtime.v34.Skin;

import java.util.List;

/**
 * Spine 3.4 viewer engine.
 * Uses the bundled spine-libgdx-3.4 runtime.
 */
public class SpineEngine34 extends AbstractSpineEngine {

    private SkeletonRenderer<PolygonSpriteBatch> skeletonRenderer;
    private Skeleton skeleton;
    private AnimationState animationState;

    @Override
    public void loadSkeleton(FileHandle skeletonFileHandle, TextureAtlas textureAtlas,
                             float skeletonX, float skeletonY) throws Exception {
        skeletonRenderer = new SkeletonRenderer<PolygonSpriteBatch>();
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
        skeleton.getBounds(offset, size);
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
            float x = skeleton.getX() + bone.getWorldX();
            float y = skeleton.getY() + bone.getWorldY();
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
        Skin combined = new Skin("combined");
        int slotCount = skeleton.getSlots().size;
        com.badlogic.gdx.utils.Array<String> names = new com.badlogic.gdx.utils.Array<>();
        for (int idx = skinNames.size() - 1; idx >= 0; idx--) {
            Skin skin = skeleton.getData().findSkin(skinNames.get(idx));
            if (skin == null) continue;
            for (int i = 0; i < slotCount; i++) {
                names.clear();
                skin.findNamesForSlot(i, names);
                for (int j = 0; j < names.size; j++) {
                    com.spineviewer.spine.runtime.v34.attachments.Attachment att = skin.getAttachment(i, names.get(j));
                    if (att != null) combined.addAttachment(i, names.get(j), att);
                }
            }
        }
        skeleton.setSkin(combined);
        skeleton.setSlotsToSetupPose();
    }
}
