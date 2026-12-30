package com.spineviewer.ui;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.opengl.GLSurfaceView;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.DocumentsContract;
import android.view.View;
import android.widget.CheckedTextView;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.test.platform.app.InstrumentationRegistry;

import com.badlogic.gdx.backends.android.AndroidGraphics;
import com.spineviewer.FixtureProvider;
import com.spineviewer.R;
import com.spineviewer.spine.SpineFileInfo;
import com.spineviewer.spine.SpineVersion;
import com.spineviewer.utils.FileScanner;

import org.junit.Test;

import java.util.List;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;

public class PreviewTest {
    private final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
    private final Context context = instrumentation.getTargetContext();

    @Test public void scanUsesOneQueryAndOneOpenPerCandidate() {
        counts();
        List<SpineFileInfo> files = FileScanner.scanForSpineFiles(context, FixtureProvider.TREE);
        Bundle scan = counts();
        assertEquals(1, scan.getInt("queries"));
        assertEquals(3, scan.getInt("opens")); // Two JSON files and one binary.
        assertEquals(2, files.size());
        assertEquals("motion", files.get(0).name);
        assertTrue(files.get(0).fileSizeBytes > 0);
        assertEquals(SpineVersion.V3_8, files.get(0).detectedVersion);
        assertEquals("other", files.get(1).name);
        assertTrue(files.get(1).isBinary);
        assertEquals(SpineVersion.V4_2, files.get(1).detectedVersion);
        assertEquals("6", DocumentsContract.getDocumentId(files.get(1).atlasUri));
    }

    @Test public void pairsPrefixesIndependentlyInNestedFolders() {
        counts();
        var tree = DocumentsContract.buildTreeDocumentUri(FixtureProvider.TREE.getAuthority(), "nested");
        List<SpineFileInfo> files = FileScanner.scanForSpineFiles(context, tree);
        assertEquals(2, files.size());
        assertEquals("1", DocumentsContract.getDocumentId(files.get(0).atlasUri));
        assertEquals("7", DocumentsContract.getDocumentId(files.get(1).atlasUri));
        assertEquals("sub", DocumentsContract.getDocumentId(files.get(1).childrenUri));
        assertEquals(2, counts().getInt("queries"));
    }

    @Test public void previewOpensOnlyReferencedPagesAndReusesThemAcrossRuntimes() throws Exception {
        SpineFileInfo file = FileScanner.scanForSpineFiles(context, FixtureProvider.TREE).get(0);
        counts();
        Intent intent = SpinePreviewActivity.intentFor(context, file).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        SpinePreviewActivity activity = (SpinePreviewActivity) instrumentation.startActivitySync(intent);
        try {
            awaitLoaded(activity, 2);
            Bundle preview = counts();
            assertEquals(1, preview.getInt("queries"));
            assertEquals(4, preview.getInt("opens")); // Skeleton, atlas, two pages (not region.png).
            AndroidGraphics graphics = (AndroidGraphics) activity.getGraphics();
            assertTrue(graphics.isContinuousRendering());

            instrumentation.runOnMainSync(() -> activity.findViewById(R.id.btn_pause).performClick());
            awaitRenderMode(graphics, false);
            long frame = frameId(graphics);
            instrumentation.runOnMainSync(() -> {
                activity.findViewById(R.id.btn_next_anim).performClick();
                activity.findViewById(R.id.btn_show_bones).performClick();
            });
            long deadline = SystemClock.elapsedRealtime() + 10000;
            while (frameId(graphics) == frame && SystemClock.elapsedRealtime() < deadline) {
                SystemClock.sleep(50);
            }
            assertTrue("Paused controls must redraw", frameId(graphics) > frame);
            assertFalse(graphics.isContinuousRendering());

            instrumentation.runOnMainSync(() -> activity.loadVersion(SpineVersion.V4_0));
            awaitLoaded(activity, 2);
            assertSame(graphics, activity.getGraphics());
            assertFalse(graphics.isContinuousRendering());
            Bundle switched = counts();
            assertEquals(0, switched.getInt("queries"));
            assertEquals(0, switched.getInt("opens"));

            instrumentation.runOnMainSync(() -> activity.findViewById(R.id.btn_pause).performClick());
            awaitRenderMode(graphics, true);
        } finally {
            instrumentation.runOnMainSync(activity::finish);
            instrumentation.waitForIdleSync();
        }
    }

    @Test public void demoCanSwitchSkinsAndRestoreControlsWhilePaused() {
        counts();
        Intent intent = SpinePreviewActivity.demoIntent(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        SpinePreviewActivity activity = (SpinePreviewActivity) instrumentation.startActivitySync(intent);
        try {
            awaitLoaded(activity, 3);
            AndroidGraphics graphics = (AndroidGraphics) activity.getGraphics();
            AlertDialog[] picker = new AlertDialog[1];
            instrumentation.runOnMainSync(() -> activity.findViewById(R.id.btn_pause).performClick());
            awaitRenderMode(graphics, false);
            instrumentation.runOnMainSync(() -> {
                TextView animation = activity.findViewById(R.id.spinner_animation);
                assertEquals("Run", animation.getText().toString());
                activity.findViewById(R.id.btn_prev_anim).performClick();
                assertEquals("Leap", animation.getText().toString());
                activity.findViewById(R.id.btn_next_anim).performClick();
                assertEquals("Run", animation.getText().toString());
                SeekBar speed = activity.findViewById(R.id.seek_time_scale);
                speed.setProgress(19);
                activity.findViewById(R.id.tv_time_scale).performClick();
                assertEquals(9, speed.getProgress());
                View panels = activity.findViewById(R.id.panels);
                activity.findViewById(R.id.btn_toggle_panel).performClick();
                assertEquals(View.INVISIBLE, panels.getVisibility());
                activity.findViewById(R.id.btn_toggle_panel).performClick();
                assertEquals(View.VISIBLE, panels.getVisibility());
                View background = activity.findViewById(R.id.btn_background);
                background.performClick();
                assertTrue(background.isSelected());
                assertTrue(activity.findViewById(R.id.spinner_skin).isEnabled());
                picker[0] = activity.showSkinPicker();
            });
            instrumentation.waitForIdleSync();
            instrumentation.runOnMainSync(() -> {
                // A dialog owns a separate window. Check the real radio indicator and
                // click the actual list item, independent of accessibility-window focus.
                ListView choices = picker[0].getListView();
                assertEquals(0, choices.getCheckedItemPosition());
                assertEquals("Glacier", choices.getItemAtPosition(1));
                CheckedTextView row = (CheckedTextView) choices.getChildAt(1 - choices.getFirstVisiblePosition());
                assertNotNull(row);
                assertNotNull(row.getCheckMarkDrawable());
                assertTrue(choices.performItemClick(row, 1, choices.getItemIdAtPosition(1)));
                TextView skin = activity.findViewById(R.id.spinner_skin);
                assertEquals("Glacier", skin.getText().toString());
            });
            assertFalse(graphics.isContinuousRendering());
            Bundle reads = counts();
            assertEquals(0, reads.getInt("queries"));
            assertEquals(0, reads.getInt("opens"));
        } finally {
            instrumentation.runOnMainSync(activity::finish);
            instrumentation.waitForIdleSync();
        }
    }

    private Bundle counts() {
        return context.getContentResolver().call(FixtureProvider.TREE, "reset", null, null);
    }

    private void awaitLoaded(SpinePreviewActivity activity, int animationCount) {
        long deadline = SystemClock.elapsedRealtime() + 30000;
        String[] status = {""};
        do {
            instrumentation.runOnMainSync(() ->
                    status[0] = ((TextView) activity.findViewById(R.id.tv_status)).getText().toString());
            if (!status[0].equals(activity.getString(R.string.loading))) break;
            SystemClock.sleep(50);
        } while (SystemClock.elapsedRealtime() < deadline);
        String expected = activity.getResources().getQuantityString(R.plurals.animation_count,
                animationCount, animationCount);
        assertTrue(status[0], status[0].contains(expected));
    }

    private static void awaitRenderMode(AndroidGraphics graphics, boolean playing) {
        GLSurfaceView view = (GLSurfaceView) graphics.getView();
        int mode = playing ? GLSurfaceView.RENDERMODE_CONTINUOUSLY : GLSurfaceView.RENDERMODE_WHEN_DIRTY;
        long deadline = SystemClock.elapsedRealtime() + 10000;
        while (view.getRenderMode() != mode && SystemClock.elapsedRealtime() < deadline) {
            SystemClock.sleep(50);
        }
        assertEquals(mode, view.getRenderMode());
    }

    // Unlike postRunnable, queueEvent samples the frame counter without requesting a redraw.
    private static long frameId(AndroidGraphics graphics) throws Exception {
        FutureTask<Long> sample = new FutureTask<>(graphics::getFrameId);
        ((GLSurfaceView) graphics.getView()).queueEvent(sample);
        return sample.get(10, TimeUnit.SECONDS);
    }
}
