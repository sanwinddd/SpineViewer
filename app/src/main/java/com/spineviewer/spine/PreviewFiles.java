package com.spineviewer.spine;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.g2d.TextureAtlas.TextureAtlasData;
import com.badlogic.gdx.graphics.g2d.TextureAtlas.TextureAtlasData.Page;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** The files needed by a single preview, including managed textures for GL context restoration. */
public final class PreviewFiles {
    private final FileHandle directory;
    final FileHandle skeleton;
    private TextureAtlasData atlas;

    private PreviewFiles(FileHandle directory, FileHandle skeleton, TextureAtlasData atlas) {
        this.directory = directory;
        this.skeleton = skeleton;
        this.atlas = atlas;
    }

    /** The bundled demo can be opened directly. It never owns a writable cache directory. */
    public static PreviewFiles sample(FileHandle assets) {
        return new PreviewFiles(null, assets.child("fox.json"),
                new TextureAtlasData(assets.child("fox.atlas"), assets, false));
    }

    boolean isSample() {
        return directory == null;
    }

    /** Runs off the GL thread. Use the actual atlas parser so region names are never taken for pages. */
    public static PreviewFiles prepare(Context context, Uri skeletonUri, boolean binary,
                                       Uri atlasUri, Uri childrenUri) throws IOException {
        if (atlasUri == null || childrenUri == null) {
            throw new IOException("No .atlas file found. Please open the folder containing the skeleton, atlas and textures.");
        }
        FileHandle directory = new FileHandle(new File(context.getCacheDir(), "spine-" + UUID.randomUUID()));
        if (!directory.file().mkdir()) throw new IOException("Cannot create preview directory");
        try {
            ContentResolver resolver = context.getContentResolver();
            byte[] buffer = new byte[32768];
            FileHandle atlasFile = directory.child("skeleton.atlas");
            copy(resolver, atlasUri, atlasFile, buffer);
            TextureAtlasData data = new TextureAtlasData(atlasFile, directory, false);
            copyPages(resolver, childrenUri, data, directory, buffer);
            FileHandle skeleton = directory.child(binary ? "skeleton.skel" : "skeleton.json");
            copy(resolver, skeletonUri, skeleton, buffer);
            return new PreviewFiles(directory, skeleton, data);
        } catch (IOException | RuntimeException e) {
            directory.deleteDirectory();
            throw e;
        }
    }

    private static void copyPages(ContentResolver resolver, Uri children, TextureAtlasData data,
                                  FileHandle directory, byte[] buffer) throws IOException {
        Map<String, FileHandle> targets = new HashMap<>();
        for (Page page : data.getPages()) {
            String name = page.name;
            if (name.startsWith("./")) name = name.substring(2);
            if (name.isEmpty() || name.contains("/") || name.equals(".") || name.equals("..")) {
                throw new IOException("Invalid atlas page: " + page.name);
            }
            // Keep provider names out of cache paths and preserve extensions for libGDX's decoder.
            FileHandle target = targets.get(name);
            if (target == null) {
                target = directory.child("page-" + targets.size() + "." + page.textureFile.extension());
                targets.put(name, target);
            }
            page.textureFile = target;
        }

        Map<String, Uri> sources = new HashMap<>();
        String[] columns = {Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME};
        try (Cursor cursor = resolver.query(children, columns, null, null, null)) {
            if (cursor == null) throw new IOException("Cannot list atlas folder");
            int idColumn = cursor.getColumnIndexOrThrow(Document.COLUMN_DOCUMENT_ID);
            int nameColumn = cursor.getColumnIndexOrThrow(Document.COLUMN_DISPLAY_NAME);
            while (sources.size() < targets.size() && cursor.moveToNext()) {
                String name = cursor.getString(nameColumn);
                if (targets.containsKey(name)) {
                    sources.put(name, DocumentsContract.buildDocumentUriUsingTree(children, cursor.getString(idColumn)));
                }
            }
        }
        for (Map.Entry<String, FileHandle> entry : targets.entrySet()) {
            Uri uri = sources.get(entry.getKey());
            if (uri == null) throw new IOException("Missing atlas page: " + entry.getKey());
            copy(resolver, uri, entry.getValue(), buffer);
        }
    }

    private static void copy(ContentResolver resolver, Uri uri, FileHandle target, byte[] buffer)
            throws IOException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
        try (InputStream input = resolver.openInputStream(uri);
             FileOutputStream output = new FileOutputStream(target.file())) {
            if (input == null) throw new IOException("Cannot read " + uri);
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
                output.write(buffer, 0, count);
            }
        }
    }

    IndexedTextureAtlas uploadAtlas() {
        try {
            IndexedTextureAtlas result = new IndexedTextureAtlas(atlas);
            atlas = null; // Do not retain two copies of all region metadata.
            return result;
        } catch (RuntimeException e) {
            // A failed partial upload disposed these textures. Retrying must create new ones.
            for (Page page : atlas.getPages()) page.texture = null;
            throw e;
        }
    }

    public void delete() {
        if (directory != null) directory.deleteDirectory();
    }
}
