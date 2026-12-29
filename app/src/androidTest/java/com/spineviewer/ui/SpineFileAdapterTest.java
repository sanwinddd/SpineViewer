package com.spineviewer.ui;

import android.net.Uri;

import androidx.recyclerview.widget.RecyclerView;

import com.spineviewer.spine.SpineFileDetector;
import com.spineviewer.spine.SpineFileInfo;
import com.spineviewer.spine.SpineVersion;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

public class SpineFileAdapterTest {
    @Test public void filtersAndRescansOnlyNotifyAffectedRows() {
        List<SpineFileInfo> files = new ArrayList<>();
        SpineFileAdapter adapter = new SpineFileAdapter(files, null);
        List<String> events = new ArrayList<>();
        adapter.registerAdapterDataObserver(new RecyclerView.AdapterDataObserver() {
            @Override public void onChanged() { fail("Unexpected full refresh"); }
            @Override public void onItemRangeInserted(int start, int count) {
                events.add("+" + start + "/" + count);
            }
            @Override public void onItemRangeRemoved(int start, int count) {
                events.add("-" + start + "/" + count);
            }
            @Override public void onItemRangeChanged(int start, int count) {
                events.add("~" + start + "/" + count);
            }
        });

        files.add(entry(0, "dash"));
        files.add(entry(1, "jump"));
        files.add(entry(2, "idle"));
        files.add(entry(3, "dash-fast"));
        adapter.refresh();
        assertEquals("[+0/4]", events.toString());
        events.clear();

        adapter.filter("3.8.99");
        assertTrue(events.isEmpty());
        adapter.filter(" DASH ");
        assertEquals("[-1/2]", events.toString());
        assertEquals(2, adapter.getItemCount());
        events.clear();

        files.set(0, entry(0, "dash"));
        files.add(entry(4, "walk"));
        adapter.refresh();
        assertTrue(events.isEmpty());

        files.set(0, entry(0, "dash-slow"));
        files.add(entry(5, "dash-loop"));
        adapter.refresh();
        assertEquals("[~0/1, +2/1]", events.toString());
        events.clear();

        adapter.filter("");
        assertEquals("[+1/2, +4/1]", events.toString());
        assertEquals(6, adapter.getItemCount());
        events.clear();

        files.clear();
        adapter.refresh();
        assertEquals("[-0/6]", events.toString());
        assertEquals(0, adapter.getItemCount());
    }

    private static SpineFileInfo entry(int id, String name) {
        var detection = new SpineFileDetector.DetectionResult(SpineVersion.V3_8, "3.8.99", false, null);
        return new SpineFileInfo(Uri.parse("content://test/" + id), null, null, name, false, 0, detection);
    }
}
