package com.spineviewer.spine;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.TextureAtlas;
import com.badlogic.gdx.graphics.g2d.TextureAtlas.TextureAtlasData;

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
                {"bones":[{"name":"root"}],"animations":{"idle":{}}}
                """, false);
        TextureAtlas atlas = new IndexedTextureAtlas(new TextureAtlasData());
        for (SpineVersion version : SpineVersion.values()) {
            var runtime = SpineEngineFactory.create(version);
            runtime.loadSkeleton(skeleton, atlas, 100, 100);
            assertEquals(version.name(), Collections.singletonList("idle"), runtime.getAnimations());
            runtime.setAnimation("idle", true);
            runtime.update(0f);
            runtime.update(1f / 60f);
            runtime.dispose();
        }
        atlas.dispose();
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
        TextureAtlasData data = new TextureAtlasData(pack, pack.parent(), false);
        data.getPages().first().texture = new Texture() {
            @Override public void setWrap(TextureWrap u, TextureWrap v) {}
            @Override public void setFilter(TextureFilter min, TextureFilter mag) {}
            @Override public int getWidth() { return 8; }
            @Override public int getHeight() { return 8; }
            @Override public void dispose() {}
        };
        IndexedTextureAtlas atlas = new IndexedTextureAtlas(data);
        assertEquals(1, atlas.findRegion("repeat").index);
        assertSame(atlas.getRegions().first(), atlas.findRegion("repeat"));
        assertNull(atlas.findRegion("missing"));
        atlas.dispose();
    }
}
