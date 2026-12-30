package com.spineviewer.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.text.format.Formatter;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.widget.TextViewCompat;
import androidx.recyclerview.widget.AdapterListUpdateCallback;
import androidx.recyclerview.widget.BatchingListUpdateCallback;
import androidx.recyclerview.widget.RecyclerView;

import com.spineviewer.R;
import com.spineviewer.spine.SpineFileInfo;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

public class SpineFileAdapter extends RecyclerView.Adapter<SpineFileAdapter.ViewHolder> {

    public interface OnFileClickListener {
        void onFileClick(SpineFileInfo info);
        void onVersionChangeClick(SpineFileInfo info);
    }

    private List<SpineFileInfo> items = new ArrayList<>();
    private List<SpineFileInfo> spare = new ArrayList<>();
    private final BatchingListUpdateCallback updates =
            new BatchingListUpdateCallback(new AdapterListUpdateCallback(this));
    private final Collection<SpineFileInfo> allItems;
    private final OnFileClickListener listener;
    private String query = "";

    public SpineFileAdapter(Collection<SpineFileInfo> items, OnFileClickListener listener) {
        this.allItems = items;
        this.listener = listener;
        this.items.addAll(items);
    }

    public void refresh() {
        List<SpineFileInfo> previous = items;
        items = spare;
        spare = previous;
        for (SpineFileInfo info : allItems) {
            if (query.isEmpty() || info.matches(query)) items.add(info);
        }
        if (previous.isEmpty()) {
            if (!items.isEmpty()) notifyItemRangeInserted(0, items.size());
        } else if (items.isEmpty()) {
            notifyItemRangeRemoved(0, previous.size());
        } else {
            dispatchChanges(previous);
        }
        previous.clear();
    }

    // MainActivity appends or replaces entries in a LinkedHashMap, so both filtered lists
    // follow the same order. Walk that order once and batch adjacent changes.
    private void dispatchChanges(List<SpineFileInfo> previous) {
        int before = 0, after = 0;
        for (SpineFileInfo info : allItems) {
            SpineFileInfo old = before < previous.size() ? previous.get(before) : null;
            boolean wasVisible = old == info || (old != null && old.skeletonUri.equals(info.skeletonUri));
            boolean visible = after < items.size() && items.get(after) == info;
            if (visible && !wasVisible) updates.onInserted(after, 1);
            else if (!visible && wasVisible) updates.onRemoved(after, 1);
            else if (visible && old != info && !sameRow(old, info)) updates.onChanged(after, 1, null);
            if (wasVisible) before++;
            if (visible) after++;
        }
        updates.dispatchLastEvent();
    }

    private static boolean sameRow(SpineFileInfo first, SpineFileInfo second) {
        return first.name.equals(second.name) && first.isBinary == second.isBinary
                && first.fileSizeBytes == second.fileSizeBytes
                && first.hasAtlas() == second.hasAtlas() && first.detectedVersion == second.detectedVersion
                && first.getSelectedVersion() == second.getSelectedVersion()
                && first.getVersionLabel().equals(second.getVersionLabel());
    }

    public void versionChanged(SpineFileInfo info) {
        int index = items.indexOf(info);
        if (index < 0) return;
        if (!query.isEmpty() && !info.matches(query)) {
            items.remove(index);
            notifyItemRemoved(index);
        } else {
            notifyItemChanged(index);
        }
    }

    public void filter(String text) {
        String normalized = text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
        if (normalized.equals(query)) return;
        query = normalized;
        refresh();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_spine_file, parent, false);
        ViewHolder holder = new ViewHolder(v);
        v.setOnClickListener(view -> {
            int position = holder.getBindingAdapterPosition();
            if (position != RecyclerView.NO_POSITION) listener.onFileClick(items.get(position));
        });
        holder.changeVersionBtn.setOnClickListener(view -> {
            int position = holder.getBindingAdapterPosition();
            if (position != RecyclerView.NO_POSITION) listener.onVersionChangeClick(items.get(position));
        });
        return holder;
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        SpineFileInfo info = items.get(position);

        Context context = holder.itemView.getContext();
        holder.nameText.setText(info.name);
        String version = info.rawVersionString == null ? context.getString(R.string.unknown)
                : context.getString(R.string.runtime_label, info.rawVersionString);
        holder.versionText.setText(info.fileSizeBytes > 0 ? context.getString(R.string.version_size,
                version, Formatter.formatShortFileSize(context, info.fileSizeBytes)) : version);

        int formatColor = context.getColor(info.isBinary ? R.color.binary : R.color.success);
        holder.formatBadge.setText(info.isBinary ? R.string.format_binary : R.string.format_json);
        holder.formatBadge.setBackgroundResource(info.isBinary ? R.drawable.bg_skel : R.drawable.bg_json);
        holder.formatBadge.setTextColor(formatColor);
        holder.formatBadge.setCompoundDrawablesRelativeWithIntrinsicBounds(0,
                info.isBinary ? R.drawable.ic_rig : R.drawable.ic_code, 0, 0);
        TextViewCompat.setCompoundDrawableTintList(holder.formatBadge, ColorStateList.valueOf(formatColor));

        holder.atlasStatus.setText(info.hasAtlas() ? R.string.atlas_ready : R.string.missing_atlas);
        holder.atlasStatus.setTextColor(context.getColor(info.hasAtlas() ? R.color.success : R.color.warning));
        String runtime = info.getEffectiveVersion().getDisplayName();
        holder.changeVersionBtn.setText(context.getString(R.string.version_badge, runtime));
        holder.changeVersionBtn.setContentDescription(context.getString(R.string.runtime_for, info.name, runtime));
        holder.detectionBadge.setVisibility(info.getSelectedVersion() == null ? View.GONE : View.VISIBLE);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        TextView nameText, versionText, formatBadge, atlasStatus, detectionBadge;
        TextView changeVersionBtn;

        ViewHolder(View v) {
            super(v);
            nameText = v.findViewById(R.id.tv_name);
            versionText = v.findViewById(R.id.tv_version);
            formatBadge = v.findViewById(R.id.tv_format);
            atlasStatus = v.findViewById(R.id.tv_atlas);
            detectionBadge = v.findViewById(R.id.tv_detection);
            changeVersionBtn = v.findViewById(R.id.btn_change_version);
        }
    }
}
