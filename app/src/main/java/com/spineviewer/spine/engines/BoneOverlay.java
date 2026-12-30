package com.spineviewer.spine.engines;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.FloatArray;

/** Draw only the rig. Contrasting outlines keep it visible on both light and dark textures. */
final class BoneOverlay implements Disposable {
    private static final Color INK = new Color(0x332535ff);
    private static final Color LINE = new Color(0xffefdaff);
    private final ShapeRenderer shapes = new ShapeRenderer();
    private final FloatArray segments = new FloatArray(256);

    void draw(AbstractSpineEngine runtime, Matrix4 projection, float dp) {
        segments.clear();
        runtime.collectBones(segments);
        shapes.setProjectionMatrix(projection);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        float[] points = segments.items;
        for (int i = 0; i < segments.size; i += 4) {
            float x = points[i], y = points[i + 1], tipX = points[i + 2], tipY = points[i + 3];
            if (x == tipX && y == tipY) continue;
            shapes.setColor(INK);
            shapes.rectLine(x, y, tipX, tipY, 2.5f * dp);
            shapes.setColor(LINE);
            shapes.rectLine(x, y, tipX, tipY, 1.4f * dp);
        }
        for (int i = 0; i < segments.size; i += 4) {
            float x = points[i], y = points[i + 1];
            shapes.setColor(LINE);
            shapes.circle(x, y, 3.7f * dp, 12);
            shapes.setColor(INK);
            shapes.circle(x, y, 2.5f * dp, 12);
        }
        shapes.end();
    }

    @Override public void dispose() {
        shapes.dispose();
    }
}
