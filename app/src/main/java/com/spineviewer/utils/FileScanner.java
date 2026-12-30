package com.spineviewer.utils;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.util.Log;

import com.spineviewer.spine.SpineFileDetector;
import com.spineviewer.spine.SpineFileInfo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

/** Scans a SAF tree using one metadata query per directory. */
public final class FileScanner {
    private static final String TAG = "FileScanner";
    private static final String[] COLUMNS = {
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE
    };

    public static List<SpineFileInfo> scanForSpineFiles(Context context, Uri treeUri) {
        ContentResolver resolver = context.getContentResolver();
        List<SpineFileInfo> results = new ArrayList<>();
        List<String> pending = new ArrayList<>();
        HashSet<String> visited = new HashSet<>();
        pending.add(DocumentsContract.getTreeDocumentId(treeUri));
        while (!pending.isEmpty() && !Thread.currentThread().isInterrupted()) {
            String id = pending.remove(pending.size() - 1);
            if (!visited.add(id)) continue;
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, id);
            scanDirectory(resolver, children, pending, results, visited.size() == 1);
        }
        return results;
    }

    private static void scanDirectory(ContentResolver resolver, Uri children, List<String> pending,
                                      List<SpineFileInfo> results, boolean root) {
        NavigableMap<String, Uri> atlases = new TreeMap<>();
        List<Candidate> candidates = new ArrayList<>();
        int firstDirectory = pending.size();
        try (Cursor cursor = resolver.query(children, COLUMNS, null, null, null)) {
            if (cursor == null) throw new IllegalStateException("Missing directory cursor");
            int idColumn = cursor.getColumnIndexOrThrow(Document.COLUMN_DOCUMENT_ID);
            int nameColumn = cursor.getColumnIndexOrThrow(Document.COLUMN_DISPLAY_NAME);
            int typeColumn = cursor.getColumnIndexOrThrow(Document.COLUMN_MIME_TYPE);
            int sizeColumn = cursor.getColumnIndex(Document.COLUMN_SIZE);
            while (cursor.moveToNext()) {
                if (Thread.currentThread().isInterrupted()) return;
                String id = cursor.getString(idColumn);
                if (id == null) continue;
                if (Document.MIME_TYPE_DIR.equals(cursor.getString(typeColumn))) {
                    pending.add(id);
                    continue;
                }
                String name = cursor.getString(nameColumn);
                if (name == null) continue;
                String lower = name.toLowerCase(Locale.ROOT);
                if (lower.endsWith(".atlas")) {
                    atlases.put(name.substring(0, name.lastIndexOf('.')),
                            DocumentsContract.buildDocumentUriUsingTree(children, id));
                    continue;
                }
                boolean json = lower.endsWith(".json");
                boolean bytes = lower.endsWith(".skel.bytes");
                if (json || bytes || lower.endsWith(".skel")) {
                    long size = sizeColumn < 0 || cursor.isNull(sizeColumn) ? 0 : cursor.getLong(sizeColumn);
                    int end = bytes ? name.length() - ".skel.bytes".length() : name.lastIndexOf('.');
                    candidates.add(new Candidate(DocumentsContract.buildDocumentUriUsingTree(children, id),
                            name.substring(0, end), !json, size));
                }
            }
        } catch (RuntimeException e) {
            // An unreadable root should prompt for access. A single unreadable subfolder
            // should not discard the rest of a valid library.
            if (root) throw new IllegalStateException("Cannot list the selected folder", e);
            Log.w(TAG, "Cannot list directory", e);
        }
        // Preserve the provider's depth-first order when popping the pending directories.
        Collections.reverse(pending.subList(firstDirectory, pending.size()));

        // Close the directory cursor before opening any streams or descending into subdirectories.
        for (Candidate file : candidates) {
            if (Thread.currentThread().isInterrupted()) return;
            SpineFileDetector.DetectionResult detection =
                    SpineFileDetector.detectForScan(resolver, file.uri, file.binary);
            if (detection == null) continue;
            Uri atlas = findAtlas(atlases, file.base);
            results.add(new SpineFileInfo(file.uri, atlas, children, file.base, file.binary, file.size, detection));
        }
    }

    /** Prefer an exact match, then either prefix, then any atlas in the folder. */
    private static Uri findAtlas(NavigableMap<String, Uri> atlases, String base) {
        if (atlases.isEmpty()) return null;
        Map.Entry<String, Uri> match = atlases.ceilingEntry(base);
        if (match != null && match.getKey().startsWith(base)) return match.getValue();
        // Jump over unrelated keys by shortening the prefix to the common part.
        String prefix = base;
        while ((match = atlases.floorEntry(prefix)) != null) {
            String key = match.getKey();
            if (prefix.startsWith(key)) return match.getValue();
            int i = 0;
            while (prefix.charAt(i) == key.charAt(i)) i++;
            prefix = prefix.substring(0, i);
        }
        return atlases.firstEntry().getValue();
    }

    private static final class Candidate {
        final Uri uri;
        final String base;
        final boolean binary;
        final long size;

        Candidate(Uri uri, String base, boolean binary, long size) {
            this.uri = uri;
            this.base = base;
            this.binary = binary;
            this.size = size;
        }
    }
}
