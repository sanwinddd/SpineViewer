package com.spineviewer.ui;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.GridLayoutManager;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.spineviewer.R;
import com.spineviewer.databinding.ActivityMainBinding;
import com.spineviewer.spine.SpineFileInfo;
import com.spineviewer.spine.SpineVersion;

public class MainActivity extends AppCompatActivity implements SpineFileAdapter.OnFileClickListener {
    private static final String SELECTED_FILE = "selectedFile";
    private ActivityMainBinding ui;
    private LibraryViewModel library;
    private SpineFileAdapter adapter;
    private Uri selectedFile;
    private Menu menu;

    // The system picker grants read access to the chosen tree, including its atlas and textures.
    private final ActivityResultLauncher<Uri> folderPicker = registerForActivityResult(
            new ActivityResultContracts.OpenDocumentTree(), tree -> {
                Uri selected = selectedFile;
                selectedFile = null;
                if (tree != null) library.scan(tree, selected);
            });
    private final ActivityResultLauncher<String[]> filePicker = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) openSingleFile(uri);
            });

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        ui = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(ui.getRoot());
        ViewerUi.inset(this, ui.getRoot());
        setSupportActionBar(ui.toolbar);
        getSupportActionBar().setDisplayShowTitleEnabled(false);
        ui.toolbar.setOverflowIcon(AppCompatResources.getDrawable(this, R.drawable.ic_more));

        library = new ViewModelProvider(this).get(LibraryViewModel.class);
        adapter = new SpineFileAdapter(library.files.values(), this);
        int columns = Math.max(1, getResources().getConfiguration().screenWidthDp / 360);
        ui.recyclerView.setLayoutManager(new GridLayoutManager(this, columns));
        ui.recyclerView.setAdapter(adapter);

        ui.openFolder.setOnClickListener(v -> chooseFolder(null));
        ui.fabOpen.setOnClickListener(v -> chooseFolder(null));
        ui.stopScan.setOnClickListener(v -> library.cancelScan());
        ui.tryDemo.setOnClickListener(v -> openDemo());
        ui.clearSearch.setOnClickListener(v -> ui.search.setText(""));
        ui.resetSearch.setOnClickListener(v -> {
            ui.search.setText("");
            hideKeyboard();
        });
        ui.search.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            hideKeyboard();
            return true;
        });
        ui.search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable text) {
                adapter.filter(text.toString());
                updateResults();
                ui.recyclerView.scrollToPosition(0);
            }
        });

        library.status.observe(this, status -> {
            if (status != LibraryViewModel.Status.SCANNING) adapter.refresh();
            updateViews();
            if (status == LibraryViewModel.Status.FAILED) {
                Toast.makeText(this, R.string.scan_error, Toast.LENGTH_LONG).show();
            } else if (status == LibraryViewModel.Status.EMPTY && !library.files.isEmpty()) {
                Toast.makeText(this, R.string.no_files, Toast.LENGTH_SHORT).show();
            } else if (library.takeUnmatched()) {
                Toast.makeText(this, R.string.file_not_found, Toast.LENGTH_LONG).show();
            }
            SpineFileInfo selected = library.takePreview();
            if (selected != null) onFileClick(selected);
        });
        if (state != null) {
            String uri = state.getString(SELECTED_FILE);
            if (uri != null) selectedFile = Uri.parse(uri);
        } else if (getIntent().getData() != null) {
            openSingleFile(getIntent().getData());
        }
    }

    @Override protected void onSaveInstanceState(@NonNull Bundle state) {
        if (selectedFile != null) state.putString(SELECTED_FILE, selectedFile.toString());
        super.onSaveInstanceState(state);
    }

    private void hideKeyboard() {
        ui.search.clearFocus();
        WindowCompat.getInsetsController(getWindow(), ui.search).hide(WindowInsetsCompat.Type.ime());
    }

    @Override public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_main, menu);
        this.menu = menu;
        updateViews();
        return true;
    }

    @Override public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.action_help) {
            new MaterialAlertDialogBuilder(this).setTitle(R.string.help)
                    .setMessage(R.string.help_message).setPositiveButton(R.string.got_it, null).show();
        } else if (id == R.id.action_open_file) {
            filePicker.launch(new String[]{"*/*"});
        } else if (id == R.id.action_demo) {
            openDemo();
        } else if (id == R.id.action_clear) {
            new MaterialAlertDialogBuilder(this).setTitle(R.string.clear_title)
                    .setMessage(R.string.clear_message).setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.clear, (d, w) -> {
                        hideKeyboard();
                        ui.search.setText("");
                        library.clearLibrary();
                    }).show();
        } else {
            return super.onOptionsItemSelected(item);
        }
        return true;
    }

    private void updateViews() {
        boolean hasFiles = !library.files.isEmpty();
        boolean scanning = library.status.getValue() == LibraryViewModel.Status.SCANNING;
        boolean emptyScan = library.status.getValue() == LibraryViewModel.Status.EMPTY;
        ui.loadingView.setVisibility(scanning ? View.VISIBLE : View.GONE);
        ui.emptyView.setVisibility(!scanning && !hasFiles ? View.VISIBLE : View.GONE);
        ui.emptyTitle.setText(emptyScan ? R.string.no_files : R.string.welcome_title);
        ui.emptyBody.setText(emptyScan ? R.string.no_files_body : R.string.welcome_body);
        ui.libraryView.setVisibility(hasFiles ? View.VISIBLE : View.GONE);
        updateResults();
        if (menu != null) {
            menu.findItem(R.id.action_clear).setVisible(hasFiles);
            menu.findItem(R.id.action_demo).setVisible(hasFiles);
            menu.findItem(R.id.action_open_file).setEnabled(!scanning);
        }
    }

    private void updateResults() {
        boolean noMatches = adapter.getItemCount() == 0;
        boolean scanning = library.status.getValue() == LibraryViewModel.Status.SCANNING;
        ui.fabOpen.setVisibility(!noMatches && !scanning ? View.VISIBLE : View.GONE);
        ui.recyclerView.setVisibility(noMatches ? View.GONE : View.VISIBLE);
        ui.noResults.setVisibility(noMatches ? View.VISIBLE : View.GONE);
        ui.clearSearch.setVisibility(ui.search.length() > 0 ? View.VISIBLE : View.GONE);
        ui.count.setText(getString(R.string.result_count, adapter.getItemCount()));
    }

    private void chooseFolder(Uri file) {
        selectedFile = file;
        folderPicker.launch(file);
    }

    private void openSingleFile(Uri uri) {
        SpineFileInfo known = LibraryViewModel.find(uri, library.files.values());
        if (known != null) {
            onFileClick(known);
            return;
        }
        // A single document grant does not permit opening sibling textures.
        new MaterialAlertDialogBuilder(this).setTitle(R.string.select_folder)
                .setMessage(R.string.single_file_help)
                .setPositiveButton(R.string.select_folder, (d, w) ->
                        chooseFolder("content".equals(uri.getScheme()) ? uri : null))
                .setNegativeButton(R.string.cancel, null).show();
    }

    private void openDemo() {
        startActivity(SpinePreviewActivity.demoIntent(this));
    }

    @Override public void onFileClick(SpineFileInfo info) {
        hideKeyboard();
        if (!info.hasAtlas()) {
            new MaterialAlertDialogBuilder(this).setTitle(R.string.missing_title)
                    .setMessage(getString(R.string.missing_help, info.name))
                    .setPositiveButton(R.string.select_folder, (d, w) -> chooseFolder(info.skeletonUri))
                    .setNegativeButton(R.string.cancel, null).show();
            return;
        }
        startActivity(SpinePreviewActivity.intentFor(this, info));
    }

    @Override public void onVersionChangeClick(SpineFileInfo info) {
        SpineVersion automatic = info.detectedVersion != null ? info.detectedVersion : SpineVersion.latest();
        ViewerUi.chooseRuntime(this, info.getSelectedVersion(), automatic, version -> {
            SpineFileInfo current = library.files.get(info.skeletonUri);
            if (current == null) return;
            current.selectVersion(version);
            adapter.versionChanged(current);
            updateViews();
        });
    }
}
