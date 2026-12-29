package com.spineviewer.ui;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SearchView;
import androidx.appcompat.widget.Toolbar;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.spineviewer.R;
import com.spineviewer.spine.SpineFileDetector;
import com.spineviewer.spine.SpineFileInfo;
import com.spineviewer.spine.SpineVersion;
import com.spineviewer.utils.FileScanner;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity
        implements SpineFileAdapter.OnFileClickListener {

    private RecyclerView recyclerView;
    private SpineFileAdapter adapter;
    private View emptyView;
    private View loadingView;
    private final Map<Uri, SpineFileInfo> files = new LinkedHashMap<>();
    private ExecutorService scanner = Executors.newSingleThreadExecutor();
    private int pendingScans;

    private ActivityResultLauncher<Uri> folderPickerLauncher;
    private ActivityResultLauncher<String[]> permissionLauncher;
    private ActivityResultLauncher<String> filePicker;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);

        recyclerView = findViewById(R.id.recycler_view);
        emptyView = findViewById(R.id.empty_view);
        loadingView = findViewById(R.id.loading_view);

        adapter = new SpineFileAdapter(files.values(), this);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        recyclerView.setAdapter(adapter);

        // FAB to open folder picker
        FloatingActionButton fab = findViewById(R.id.fab_open);
        fab.setOnClickListener(v -> openFolderPicker());

        // Register folder picker
        folderPickerLauncher = registerForActivityResult(
                new ActivityResultContracts.OpenDocumentTree(),
                uri -> {
                    if (uri != null) {
                        getContentResolver().takePersistableUriPermission(uri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        scanFolder(uri);
                    }
                });

        // Register file picker (for single file open)
        filePicker = registerForActivityResult(
                new ActivityResultContracts.GetContent(),
                uri -> {
                    if (uri != null) {
                        openSingleFile(uri);
                    }
                });

        // Permission launcher
        permissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(),
                result -> {
                    boolean granted = true;
                    for (Boolean v : result.values()) {
                        if (!v) { granted = false; break; }
                    }
                    if (granted) openFolderPicker();
                    else Toast.makeText(this, "Storage permission needed to browse files", Toast.LENGTH_LONG).show();
                });

        // Handle intent (file opened from another app)
        handleIncomingIntent(getIntent());

        updateEmptyView();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_main, menu);

        MenuItem searchItem = menu.findItem(R.id.action_search);
        SearchView searchView = (SearchView) searchItem.getActionView();
        searchView.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
            @Override
            public boolean onQueryTextSubmit(String query) { return false; }
            @Override
            public boolean onQueryTextChange(String newText) {
                adapter.filter(newText);
                return true;
            }
        });
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == R.id.action_open_file) {
            filePicker.launch("*/*");
            return true;
        }
        if (item.getItemId() == R.id.action_clear) {
            if (pendingScans > 0) {
                scanner.shutdownNow();
                scanner = Executors.newSingleThreadExecutor();
                pendingScans = 0;
                loadingView.setVisibility(View.GONE);
            }
            files.clear();
            adapter.refresh();
            updateEmptyView();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void openFolderPicker() {
        if (needsPermissions()) {
            requestPermissions();
            return;
        }
        folderPickerLauncher.launch(null);
    }

    private boolean needsPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return false;
        return ContextCompat.checkSelfPermission(this,
                Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED;
    }

    private void requestPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissionLauncher.launch(new String[]{
                    Manifest.permission.READ_MEDIA_IMAGES
            });
        } else {
            permissionLauncher.launch(new String[]{
                    Manifest.permission.READ_EXTERNAL_STORAGE
            });
        }
    }

    private void scanFolder(Uri treeUri) {
        pendingScans++;
        loadingView.setVisibility(View.VISIBLE);
        emptyView.setVisibility(View.GONE);

        ExecutorService queue = scanner;
        queue.execute(() -> {
            List<SpineFileInfo> found = FileScanner.scanForSpineFiles(this, treeUri);
            runOnUiThread(() -> {
                // A clear may have cancelled the scan after its result was posted.
                if (queue.isShutdown() || isFinishing()) return;
                if (--pendingScans == 0) loadingView.setVisibility(View.GONE);
                for (SpineFileInfo info : found) {
                    SpineFileInfo previous = files.put(info.skeletonUri, info);
                    if (previous != null && previous.getSelectedVersion() != null) {
                        info.selectVersion(previous.getSelectedVersion());
                    }
                }
                adapter.refresh();
                updateEmptyView();
                if (found.isEmpty()) {
                    Toast.makeText(this, "No Spine files found in selected folder", Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(this, "Found " + found.size() + " Spine skeleton(s)", Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void openSingleFile(Uri uri) {
        scanner.execute(() -> {
            SpineFileDetector.DetectionResult result = SpineFileDetector.detect(this, uri);
            String name = getFileNameFromUri(uri);
            SpineFileInfo info = new SpineFileInfo(uri, null, null, name, result.isBinaryFormat, 0, result);
            runOnUiThread(() -> {
                if (!isDestroyed() && !isFinishing()) openPreview(info);
            });
        });
    }

    @Override
    protected void onDestroy() {
        scanner.shutdownNow();
        super.onDestroy();
    }

    private void handleIncomingIntent(Intent intent) {
        if (intent == null) return;
        Uri data = intent.getData();
        if (data != null) {
            openSingleFile(data);
        }
    }

    @Override
    public void onFileClick(SpineFileInfo info) {
        openPreview(info);
    }

    @Override
    public void onVersionChangeClick(SpineFileInfo info) {
        showVersionPicker(info);
    }

    private void openPreview(SpineFileInfo info) {
        startActivity(SpinePreviewActivity.intentFor(this, info));
    }

    private void showVersionPicker(SpineFileInfo info) {
        SpineVersion[] versions = SpineVersion.values();
        String[] labels = new String[versions.length];
        int currentIdx = 0;
        for (int i = 0; i < versions.length; i++) {
            labels[i] = "Spine " + versions[i].getDisplayName();
            if (versions[i] == info.getEffectiveVersion()) currentIdx = i;
        }

        new AlertDialog.Builder(this)
                .setTitle("Select Runtime Version for: " + info.name)
                .setSingleChoiceItems(labels, currentIdx, (dialog, which) -> {
                    SpineFileInfo current = files.get(info.skeletonUri);
                    if (current != null) {
                        current.selectVersion(versions[which]);
                        adapter.versionChanged(current);
                    }
                    dialog.dismiss();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void updateEmptyView() {
        if (files.isEmpty() && pendingScans == 0) {
            emptyView.setVisibility(View.VISIBLE);
            recyclerView.setVisibility(View.GONE);
        } else {
            emptyView.setVisibility(View.GONE);
            recyclerView.setVisibility(View.VISIBLE);
        }
    }

    private String getFileNameFromUri(Uri uri) {
        String path = uri.getPath();
        if (path == null) return "skeleton";
        int slash = path.lastIndexOf('/');
        String name = slash >= 0 ? path.substring(slash + 1) : path;
        int dot = name.lastIndexOf('.');
        return dot >= 0 ? name.substring(0, dot) : name;
    }
}
