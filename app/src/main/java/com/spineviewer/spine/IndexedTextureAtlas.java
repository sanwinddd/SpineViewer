package com.spineviewer.spine;

import com.badlogic.gdx.graphics.g2d.TextureAtlas;

import java.util.HashMap;
import java.util.Map;

/** Read-only during playback. Spine resolves every attachment by name when loading a skeleton. */
final class IndexedTextureAtlas extends TextureAtlas {
    private final Map<String, AtlasRegion> regionsByName = new HashMap<>();

    IndexedTextureAtlas(TextureAtlasData data) {
        try {
            load(data);
            // Match TextureAtlas.findRegion's first match, including regions sorted by index.
            for (AtlasRegion region : getRegions()) regionsByName.putIfAbsent(region.name, region);
        } catch (RuntimeException e) {
            dispose();
            throw e;
        }
    }

    @Override
    public AtlasRegion findRegion(String name) {
        return regionsByName.get(name);
    }
}
