package com.spineviewer.ui;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.SystemClock;
import android.provider.DocumentsContract;
import android.widget.EditText;

import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.platform.app.InstrumentationRegistry;

import com.spineviewer.FixtureProvider;
import com.spineviewer.R;
import com.spineviewer.spine.SpineFileInfo;
import com.spineviewer.spine.SpineVersion;

import org.junit.Test;

import static org.junit.Assert.*;

public class LibraryTest {
    private final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
    private final Context context = instrumentation.getTargetContext();

    @Test public void folderSearchAndClearingKeepTheCorrectScreenVisible() {
        Intent intent = new Intent(context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        MainActivity activity = (MainActivity) instrumentation.startActivitySync(intent);
        try {
            LibraryViewModel[] model = new LibraryViewModel[1];
            instrumentation.runOnMainSync(() -> {
                assertTrue(activity.findViewById(R.id.empty_view).isShown());
                assertTrue(activity.findViewById(R.id.try_demo).isShown());
                model[0] = new ViewModelProvider(activity).get(LibraryViewModel.class);
                model[0].scan(FixtureProvider.TREE, null);
            });
            LibraryViewModel library = model[0];
            awaitScan(library, LibraryViewModel.Status.IDLE);
            instrumentation.runOnMainSync(() -> {
                RecyclerView list = activity.findViewById(R.id.recycler_view);
                EditText search = activity.findViewById(R.id.search);
                assertTrue(list.isShown());
                assertEquals(2, list.getAdapter().getItemCount());
                search.setText("4.2");
                assertEquals(1, list.getAdapter().getItemCount());
                search.setText("missing");
                assertTrue(activity.findViewById(R.id.no_results).isShown());
                assertFalse(list.isShown());
                activity.findViewById(R.id.reset_search).performClick();
                assertTrue(list.isShown());
                assertEquals(2, list.getAdapter().getItemCount());

                Uri single = DocumentsContract.buildDocumentUri(FixtureProvider.TREE.getAuthority(), "0");
                SpineFileInfo selected = LibraryViewModel.find(single, library.files.values());
                assertNotNull(selected);
                assertEquals("motion", selected.name);
                assertNull(LibraryViewModel.find(DocumentsContract.buildDocumentUri("other", "0"),
                        library.files.values()));
                selected.selectVersion(SpineVersion.V4_0);
                library.scan(FixtureProvider.TREE, null);
            });
            awaitScan(library, LibraryViewModel.Status.IDLE);
            instrumentation.runOnMainSync(() -> {
                assertEquals(2, library.files.size());
                assertEquals(SpineVersion.V4_0, library.files.values().iterator().next().getSelectedVersion());
                library.scan(DocumentsContract.buildTreeDocumentUri(FixtureProvider.TREE.getAuthority(),
                        "denied"), null);
            });
            awaitScan(library, LibraryViewModel.Status.FAILED);
            instrumentation.runOnMainSync(() -> {
                assertEquals(2, library.files.size());
                library.scan(FixtureProvider.TREE, null);
                library.clearLibrary();
                assertEquals(LibraryViewModel.Status.IDLE, library.status.getValue());
                assertTrue(library.files.isEmpty());
                assertTrue(activity.findViewById(R.id.open_folder).isShown());
                assertFalse(activity.findViewById(R.id.library_view).isShown());
            });
        } finally {
            instrumentation.runOnMainSync(activity::finish);
            instrumentation.waitForIdleSync();
        }
    }

    private static void awaitScan(LibraryViewModel library, LibraryViewModel.Status expected) {
        long deadline = SystemClock.elapsedRealtime() + 20000;
        while (library.status.getValue() == LibraryViewModel.Status.SCANNING
                && SystemClock.elapsedRealtime() < deadline) {
            SystemClock.sleep(50);
        }
        assertEquals(expected, library.status.getValue());
    }
}
