# SpineViewer for Android

Open a local [Spine](https://esotericsoftware.com/) project on Android, play its animations and inspect the rig. Try **Ember the fox**, the bundled offline demo, without selecting a folder.

**[Download the signed APK from GitHub Releases](https://github.com/sanwinddd/SpineViewer/releases/latest)** · Android 7.0 or later · English and Simplified Chinese

<p align="center">
  <img src="docs/home.png" width="31%" alt="SpineViewer home with the folder and demo buttons">
  <img src="docs/library.png" width="31%" alt="Searchable library showing an available atlas and a missing atlas">
  <img src="docs/preview.png" width="31%" alt="Animation preview with the bone overlay and playback controls">
</p>

## Features

- Open a folder with Android's system picker. The app scans its subfolders and pairs each skeleton with a nearby atlas. It needs no broad storage or media permissions.
- Search the session library by name or version. Each card shows the file format, size, atlas status and selected runtime. The list and active scan survive rotation.
- Choose from 14 bundled runtimes spanning Spine 1.6 to 4.3. Override the detected version from a card or switch runtimes inside the preview.
- Play, pause, step between animations and adjust speed from 0.1× to 2.0×. Select a skin or combine skins where supported.
- Fit the pose to the available canvas, pan, pinch to zoom and switch between light and dark backgrounds. Inspect the bones or hide the controls for a full-screen view.
- Pausing stops continuous rendering. Controls and gestures still request individual frames, and changing runtimes reuses the uploaded textures.

## Supported Spine Versions

| Runtime | Notes |
|---------|-------|
| 1.6     | Binary supported, no version string |
| 1.7     | Binary supported, no version string |
| 2.0     | Binary supported, version string introduced |
| 2.1     | JSON only — no `SkeletonBinary` in this runtime |
| 3.1     | JSON only — no `SkeletonBinary` in this runtime |
| 3.4     | Binary supported |
| 3.5     | Binary supported |
| 3.6     | Binary supported |
| 3.7     | Binary supported |
| 3.8     | Binary supported |
| 4.0     | Binary supported |
| 4.1     | Binary supported |
| 4.2     | Physics constraints (`Skeleton.Physics`) |
| 4.3     | Physics constraints (top-level `Physics`), renamed pose APIs (`setupPose`/`setupPoseSlots`) |

Spine 2.1 and 3.1 support JSON only. Older exports may omit the version, especially 1.6 and 1.7. Choose the matching runtime manually for these files.

## How to use

1. Tap **Try the demo** to explore the controls, or **Open folder** to choose your project directory. To open a single file from another app, grant access to its folder when prompted so SpineViewer can read the atlas and textures.
2. Tap a skeleton to start the preview. Use the version badge if you need another runtime. The **Missing atlas** prompt lets you rescan after adding the missing files.
3. Drag to pan, pinch to zoom and double-tap to fit the current pose. Tap the speed value to reset it to 1.0×. The top-right button hides and restores the controls.
4. Use **Add folder** to include another project. **Clear library** stops scanning and removes entries from the current session. Your project files stay on the device.

## File layout

Keep the skeleton, atlas and referenced texture images together. The scanner recognizes `.json`, `.skel` and `.skel.bytes`.

```
my_animation/
├── skeleton.json   (or skeleton.skel)
├── skeleton.atlas
└── skeleton.png    (texture image referenced by the atlas)
```

## Building

Use JDK 17 and Android SDK 35. Set `ANDROID_HOME` or put `sdk.dir` in `local.properties`.

```bash
# Build the debug APK from the repository root
bash gradlew assembleDebug

# JVM tests (header detection, atlas lookup and runtime compatibility)
bash gradlew testDebugUnitTest lintDebug

# With an Android 7.0+ emulator or device connected
bash gradlew connectedDebugAndroidTest
```

The project uses Gradle **8.13**, Android Gradle Plugin **8.7.3** and libGDX **1.13.0**. It targets API 35 and supports API 24 or later.

JVM tests check pose bounds and bone coordinates across all 14 runtimes, plus the animation and skin combinations in the demo. The Android tests use a synthetic 40-file document tree with opaque IDs. They check that scanning queries the directory once, opening a preview reads only the selected skeleton, atlas and two texture pages, and switching runtimes reuses the uploaded textures. They also exercise library search, scan cancellation, playback, paused controls and the demo skin picker.

## Architecture

```
app/src/main/java/com/spineviewer/
├── spine/
│   ├── SpineVersion.java          — V1_6 … V4_3 (14 versions)
│   ├── SpineFileDetector.java     — reads version from JSON/binary header
│   ├── SpineFileInfo.java         — metadata for a skeleton + atlas pair
│   ├── PreviewFiles.java          — prepares only the selected files off the GL thread
│   ├── IndexedTextureAtlas.java   — first-match region lookup by name
│   ├── SpineViewerEngine.java     — GL session, camera, playback and runtime switching
│   ├── SpineEngineFactory.java    — creates the right engine per version
│   ├── engines/
│   │   ├── BoneOverlay.java          — screen-scaled bones and joints
│   │   ├── AbstractSpineEngine.java  — runtime-specific loading, pose and drawing interface
│   │   ├── SpineEngine16.java        — Spine 1.6 runtime
│   │   ├── SpineEngine17.java        — Spine 1.7 runtime
│   │   ├── SpineEngine20.java        — Spine 2.0 runtime
│   │   ├── SpineEngine21.java        — Spine 2.1 runtime (JSON only)
│   │   ├── SpineEngine31.java        — Spine 3.1 runtime (JSON only)
│   │   ├── SpineEngine34.java        — Spine 3.4 runtime
│   │   ├── SpineEngine35.java        — Spine 3.5 runtime
│   │   ├── SpineEngine36.java        — Spine 3.6 runtime
│   │   ├── SpineEngine37.java        — Spine 3.7 runtime
│   │   ├── SpineEngine38.java        — Spine 3.8 runtime
│   │   ├── SpineEngine40.java        — Spine 4.0 runtime
│   │   ├── SpineEngine41.java        — Spine 4.1 runtime
│   │   ├── SpineEngine42.java        — Spine 4.2 runtime (Physics)
│   │   └── SpineEngine43.java        — Spine 4.3 runtime (Physics + renamed pose APIs)
│   └── runtime/
│       ├── v16/ … v43/            — verbatim spine-libgdx sources, re-packaged per version
├── ui/
│   ├── LibraryViewModel.java      — session library and cancellable scan
│   ├── ViewerUi.java              — insets and runtime selection
│   ├── MainActivity.java          — folder browser + file list
│   ├── SpineFileAdapter.java      — RecyclerView adapter
│   └── SpinePreviewActivity.java  — GL preview (extends AndroidApplication)
└── utils/
    └── FileScanner.java           — SAF tree scanner, pairs skel+atlas files
```

## License

The bundled Spine Runtimes are subject to the [Spine Runtimes License Agreement](https://esotericsoftware.com/spine-runtimes-license).
The APK includes the [third-party notices](app/src/main/assets/THIRD_PARTY_NOTICES.txt).
This viewer app code is provided as-is for personal/development use.
