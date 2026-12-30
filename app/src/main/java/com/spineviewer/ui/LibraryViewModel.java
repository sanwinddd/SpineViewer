package com.spineviewer.ui;

import android.app.Application;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;

import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.MutableLiveData;

import com.spineviewer.spine.SpineFileInfo;
import com.spineviewer.utils.FileScanner;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Keeps the session and any in-flight folder scan across rotation without holding an activity. */
public final class LibraryViewModel extends AndroidViewModel {
    enum Status { IDLE, SCANNING, EMPTY, FAILED }

    final Map<Uri, SpineFileInfo> files = new LinkedHashMap<>();
    final MutableLiveData<Status> status = new MutableLiveData<>(Status.IDLE);
    private final Handler main = new Handler(Looper.getMainLooper());
    private ExecutorService scan;
    private SpineFileInfo preview;
    private boolean unmatched;

    public LibraryViewModel(Application app) {
        super(app);
    }

    void scan(Uri tree, Uri selectedFile) {
        if (scan != null) scan.shutdownNow();
        ExecutorService task = Executors.newSingleThreadExecutor();
        scan = task;
        status.setValue(Status.SCANNING);
        task.execute(() -> {
            try {
                List<SpineFileInfo> found = FileScanner.scanForSpineFiles(getApplication(), tree);
                main.post(() -> {
                    if (task != scan) return;
                    scan = null;
                    for (SpineFileInfo info : found) {
                        SpineFileInfo old = files.put(info.skeletonUri, info);
                        if (old != null && old.getSelectedVersion() != null) {
                            info.selectVersion(old.getSelectedVersion());
                        }
                    }
                    if (selectedFile != null) {
                        preview = find(selectedFile, found);
                        unmatched = preview == null && !found.isEmpty();
                    }
                    status.setValue(found.isEmpty() ? Status.EMPTY : Status.IDLE);
                });
            } catch (SecurityException | IllegalArgumentException | IllegalStateException e) {
                main.post(() -> {
                    if (task != scan) return;
                    scan = null;
                    status.setValue(Status.FAILED);
                });
            } finally {
                task.shutdown();
            }
        });
    }

    /** A single-file URI and a tree URI can refer to the same document. */
    static SpineFileInfo find(Uri file, Iterable<SpineFileInfo> candidates) {
        String requested = documentId(file);
        for (SpineFileInfo info : candidates) {
            Uri uri = info.skeletonUri;
            if (uri.equals(file)) return info;
            if (requested != null && uri.getAuthority() != null && uri.getAuthority().equals(file.getAuthority())
                    && requested.equals(documentId(uri))) return info;
        }
        return null;
    }

    private static String documentId(Uri uri) {
        try {
            return DocumentsContract.getDocumentId(uri);
        } catch (IllegalArgumentException ignored) {
            return null; // An external app may supply a file URI or a non-document provider.
        }
    }

    SpineFileInfo takePreview() {
        SpineFileInfo result = preview;
        preview = null;
        return result;
    }

    boolean takeUnmatched() {
        boolean result = unmatched;
        unmatched = false;
        return result;
    }

    void cancelScan() {
        if (scan != null) scan.shutdownNow();
        scan = null;
        status.setValue(Status.IDLE);
    }

    void clearLibrary() {
        files.clear();
        preview = null;
        unmatched = false;
        cancelScan();
    }

    @Override protected void onCleared() {
        if (scan != null) scan.shutdownNow();
        scan = null;
    }
}
