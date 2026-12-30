package com.spineviewer.spine;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.TextureAtlas;
import com.badlogic.gdx.graphics.g2d.TextureAtlas.TextureAtlasData;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.FloatArray;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

public class SpineEngineTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test public void allRuntimesCanShareAnAtlasAndAdvanceAnAnimation() throws Exception {
        FileHandle skeleton = new FileHandle(temp.newFile("fixture.json"));
        skeleton.writeString("""
                {"bones":[{"name":"root","length":30},
                          {"name":"arm","parent":"root","x":50,"y":25,"rotation":90,"length":40}],
                 "animations":{"idle":{}}}
                """, false);
        TextureAtlas atlas = new IndexedTextureAtlas(new TextureAtlasData());
        for (SpineVersion version : SpineVersion.values()) {
            var runtime = SpineEngineFactory.create(version);
            runtime.loadSkeleton(skeleton, atlas, 100, 100);
            assertEquals(version.name(), Collections.singletonList("idle"), runtime.getAnimations());
            runtime.setAnimation("idle", true);
            runtime.update(0f);
            runtime.update(1f / 60f);
            Vector2 size = new Vector2();
            runtime.getBounds(new Vector2(), size, new FloatArray());
            assertFalse(version.name(), size.x > 0 && size.y > 0);
            FloatArray segments = new FloatArray();
            runtime.collectBones(segments);
            assertArrayEquals(version.name(), new float[]{100, 100, 130, 100, 150, 125, 150, 165},
                    segments.toArray(), 0.05f);
            runtime.dispose();
        }
        atlas.dispose();
    }

    @Test public void allRuntimesMeasureAnOffCenterRegionInWorldSpace() throws Exception {
        FileHandle pack = new FileHandle(temp.newFile("bounds.atlas"));
        pack.writeString("""
                page.png
                size: 64,64
                mark
                  bounds: 0,0,32,16
                """, false);
        TextureAtlas atlas = testAtlas(pack);
        FileHandle skeleton = new FileHandle(temp.newFile("bounds.json"));
        Vector2 origin = new Vector2(), size = new Vector2();
        FloatArray scratch = new FloatArray();
        String attachment = """
                {"node":{"mark":{"type":"region","width":160,"height":80,"x":-320,"y":240}}}
                """;
        for (SpineVersion version : SpineVersion.values()) {
            String skins = version.compareTo(SpineVersion.V3_8) < 0
                    ? "{\"default\":" + attachment + "}"
                    : "[{\"name\":\"default\",\"attachments\":" + attachment + "}]";
            skeleton.writeString("""
                    {"bones":[{"name":"root"}],"slots":[{"name":"node","bone":"root","attachment":"mark"}],
                     "skins":%s}
                    """.formatted(skins), false);
            var runtime = SpineEngineFactory.create(version);
            runtime.loadSkeleton(skeleton, atlas, 500, 100);
            runtime.setSkin("default");
            runtime.update(0f);
            runtime.getBounds(origin, size, scratch);
            assertEquals(version.name(), 100f, origin.x, 0.05f);
            assertEquals(version.name(), 300f, origin.y, 0.05f);
            assertEquals(version.name(), 160f, size.x, 0.05f);
            assertEquals(version.name(), 80f, size.y, 0.05f);
            runtime.dispose();
        }
        atlas.dispose();
    }

    @Test public void bundledSampleHasThreePlayableAnimationsAndCompleteSkins() throws Exception {
        FileHandle assets = new FileHandle("src/main/assets/sample");
        assertTrue(assets.child("fox.png").exists());
        PreviewFiles files = PreviewFiles.sample(assets);
        TextureAtlas atlas = testAtlas(assets.child("fox.atlas"));
        var runtime = SpineEngineFactory.create(SpineVersion.V3_8);
        runtime.loadSkeleton(files.skeleton, atlas, 0, 0);
        assertEquals(List.of("Run", "Idle", "Leap"), runtime.getAnimations());
        assertEquals(List.of("Ember", "Glacier", "Orchid"), runtime.getSkins());
        Vector2 origin = new Vector2(), size = new Vector2();
        FloatArray scratch = new FloatArray();
        for (String name : runtime.getSkins()) {
            runtime.setSkin(name);
            for (String animation : runtime.getAnimations()) {
                runtime.setAnimation(animation, true);
                for (int frame = 0; frame < 90; frame++) {
                    runtime.update(1f / 30f);
                    runtime.getBounds(origin, size, scratch);
                    assertTrue(name + " " + animation, size.x > 300 && size.y > 120);
                    assertTrue(name + " " + animation + " " + origin + " " + size,
                            origin.x >= -275 && origin.x + size.x <= 275
                                    && origin.y >= -220 && origin.y + size.y <= 280);
                }
            }
        }
        runtime.dispose();
        atlas.dispose();
        files.delete();
        assertTrue(files.skeleton.exists());
    }

    @Test public void combinesOverlappingSkinsAndHandlesEmptySlots() throws Exception {
        FileHandle skeleton = new FileHandle(temp.newFile("skins.json"));
        skeleton.writeString("""
                {"bones":[{"name":"root"}],
                 "slots":[{"name":"a","bone":"root"},{"name":"empty","bone":"root"},{"name":"b","bone":"root"}],
                 "skins":[{"name":"base","attachments":{"a":{"test":{"type":"point"}}}},
                          {"name":"extra","attachments":{"b":{"end":{"type":"point"}},
                                   "a":{"test":{"type":"point"},"other":{"type":"point"}}}}]}
                """, false);
        TextureAtlas atlas = new IndexedTextureAtlas(new TextureAtlasData());
        for (SpineVersion version : SpineVersion.values()) {
            if (version.compareTo(SpineVersion.V3_8) < 0) continue;
            var runtime = SpineEngineFactory.create(version);
            runtime.loadSkeleton(skeleton, atlas, 0, 0);
            assertEquals(List.of("base", "extra"), runtime.getSkins());
            runtime.setSkins(runtime.getSkins());
            runtime.update(0f);
            runtime.setSkin("base");
            runtime.update(0f);
            runtime.dispose();
        }
        atlas.dispose();
    }

    @Test public void indexedLookupPreservesFirstMatchAfterAtlasSorting() throws Exception {
        FileHandle pack = new FileHandle(temp.newFile("fixture.atlas"));
        pack.writeString("""
                image.png
                size: 8,8
                repeat
                  bounds: 0,0,2,2
                  index: 2
                repeat
                  bounds: 2,0,2,2
                  index: 1
                """, false);
        TextureAtlas atlas = testAtlas(pack);
        assertEquals(1, atlas.findRegion("repeat").index);
        assertSame(atlas.getRegions().first(), atlas.findRegion("repeat"));
        assertNull(atlas.findRegion("missing"));
        atlas.dispose();
    }

    private static TextureAtlas testAtlas(FileHandle pack) {
        TextureAtlasData data = new TextureAtlasData(pack, pack.parent(), false);
        var page = data.getPages().first();
        page.texture = new Texture() {
            @Override public void setWrap(TextureWrap u, TextureWrap v) {}
            @Override public void setFilter(TextureFilter min, TextureFilter mag) {}
            @Override public int getWidth() { return (int) page.width; }
            @Override public int getHeight() { return (int) page.height; }
            @Override public void dispose() {}
        };
        return new IndexedTextureAtlas(data);
    }
}
