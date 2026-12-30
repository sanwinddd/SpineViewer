package com.spineviewer;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;

import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

/** Read-only test tree. Document IDs are deliberately unrelated to filenames. */
public class FixtureProvider extends ContentProvider {
    public static final Uri TREE = DocumentsContract.buildTreeDocumentUri("com.spineviewer.test.files", "root");
    private static final String[] NAMES = {
            "motion.json", "motion.atlas", "page 1.png", "图.png", "settings.json", "other.SKEL.BYTES",
            "other.atlas", "region.png"
    };
    private static final int FILE_COUNT = 40;
    private static final String SKELETON = """
            {"skeleton":{"spine":"3.8.99"},"bones":[{"name":"root"}],
             "slots":[{"name":"slot","bone":"root","attachment":"region.png"}],
             "skins":[{"name":"default","attachments":{"slot":{"region.png":{"width":96,"height":80}}}}],
             "animations":{"spin":{"bones":{"root":{"rotate":[{"time":0},{"time":1,"angle":90}]}}},"idle":{}}}
            """;
    private static final String ATLAS = """
            page 1.png
            size: 2,2
            region.png
              bounds: 0,0,2,2

            图.png
            size: 2,2
            second
              bounds: 0,0,2,2
            """;
    private final AtomicInteger queries = new AtomicInteger();
    private final AtomicInteger opens = new AtomicInteger();
    private byte[] png;

    @Override public boolean onCreate() {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        Bitmap bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(0xff00bbcc);
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, output);
        bitmap.recycle();
        png = output.toByteArray();
        return true;
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) {
        queries.incrementAndGet();
        MatrixCursor cursor = new MatrixCursor(projection);
        String folder = DocumentsContract.getDocumentId(uri);
        if ("denied".equals(folder)) throw new SecurityException("No permission to list this folder");
        if ("nested".equals(folder)) {
            cursor.newRow().add(Document.COLUMN_DOCUMENT_ID, "sub")
                    .add(Document.COLUMN_MIME_TYPE, Document.MIME_TYPE_DIR);
            addRow(cursor, 0, "hero-skeleton.json");
            addRow(cursor, 1, "hero.atlas");
            addRow(cursor, 6, "hero-a.atlas");
        } else if ("sub".equals(folder)) {
            addRow(cursor, 5, "hero.skel");
            addRow(cursor, 7, "hero-texture.atlas");
        } else {
            for (int id = 0; id < FILE_COUNT; id++) {
                addRow(cursor, id, id < NAMES.length ? NAMES[id] : "unused-" + id + ".png");
            }
        }
        return cursor;
    }

    private void addRow(MatrixCursor cursor, int id, String name) {
        cursor.newRow().add(Document.COLUMN_DOCUMENT_ID, String.valueOf(id))
                .add(Document.COLUMN_DISPLAY_NAME, name)
                .add(Document.COLUMN_SIZE, id == 0 ? SKELETON.length() : null)
                .add(Document.COLUMN_MIME_TYPE, "application/octet-stream");
    }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        opens.incrementAndGet();
        int id = Integer.parseInt(DocumentsContract.getDocumentId(uri));
        byte[] bytes;
        if (id == 0) bytes = SKELETON.getBytes(StandardCharsets.UTF_8);
        else if (id == 1 || id == 6) bytes = ATLAS.getBytes(StandardCharsets.UTF_8);
        else if (id == 4) bytes = "{}".getBytes(StandardCharsets.UTF_8);
        else if (id == 5) bytes = new byte[]{0, 0, 0, 0, 0, 0, 0, 0, 6, '4', '.', '2', '.', '1'};
        else bytes = png;
        try {
            ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
            try (ParcelFileDescriptor.AutoCloseOutputStream out = new ParcelFileDescriptor.AutoCloseOutputStream(pipe[1])) {
                out.write(bytes);
            }
            return pipe[0];
        } catch (IOException e) {
            throw new FileNotFoundException(e.toString());
        }
    }

    @Override public Bundle call(String method, String arg, Bundle extras) {
        Bundle counts = new Bundle();
        counts.putInt("queries", queries.getAndSet(0));
        counts.putInt("opens", opens.getAndSet(0));
        return counts;
    }

    @Override public String getType(Uri uri) { return "application/octet-stream"; }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String s, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues v, String s, String[] args) { throw new UnsupportedOperationException(); }
}
