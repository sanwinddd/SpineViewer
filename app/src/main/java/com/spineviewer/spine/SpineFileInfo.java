package com.spineviewer.spine;

import android.net.Uri;

import java.util.Locale;

/** Metadata for one skeleton. The children URI is shared by all entries in a folder. */
public class SpineFileInfo {
    public final Uri skeletonUri;
    public final Uri atlasUri;
    public final Uri childrenUri;
    public final String name;
    public final boolean isBinary;
    public final SpineVersion detectedVersion;
    public final String rawVersionString;
    public final long fileSizeBytes;
    private final String searchName;
    private SpineVersion selectedVersion;
    private String versionLabel;
    private String searchVersion;

    public SpineFileInfo(Uri skeletonUri, Uri atlasUri, Uri childrenUri, String name, boolean isBinary,
                         long size, SpineFileDetector.DetectionResult detection) {
        this.skeletonUri = skeletonUri;
        this.atlasUri = atlasUri;
        this.childrenUri = childrenUri;
        this.name = name;
        this.isBinary = isBinary;
        fileSizeBytes = size;
        detectedVersion = detection.detectedVersion;
        rawVersionString = detection.rawVersionString;
        searchName = name.toLowerCase(Locale.ROOT);
        selectVersion(null);
    }

    public SpineVersion getEffectiveVersion() {
        return selectedVersion != null ? selectedVersion :
               detectedVersion != null ? detectedVersion :
               SpineVersion.latest();
    }

    public SpineVersion getSelectedVersion() {
        return selectedVersion;
    }

    public void selectVersion(SpineVersion version) {
        selectedVersion = version;
        if (rawVersionString != null && !rawVersionString.isEmpty()) {
            versionLabel = "Spine " + rawVersionString + " (runtime " + getEffectiveVersion().getDisplayName() + ")";
        } else if (detectedVersion != null) {
            versionLabel = "Spine " + detectedVersion.getDisplayName();
        } else {
            versionLabel = "Unknown version";
        }
        searchVersion = versionLabel.toLowerCase(Locale.ROOT);
    }

    public boolean matches(String normalizedQuery) {
        return searchName.contains(normalizedQuery) || searchVersion.contains(normalizedQuery)
                || (rawVersionString == null && getEffectiveVersion().getDisplayName().contains(normalizedQuery));
    }

    public boolean hasAtlas() { return atlasUri != null; }
    public String getVersionLabel() { return versionLabel; }
}
