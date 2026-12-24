# File Manager

Lightweight Android file manager. Java 7, no XML layouts, no AppCompat.

**Package:** `com.dlna.FileManager`  
**Version:** 5.0.0 (versionCode 72)  
**SDK:** min 19 / target 29

---

## Downloads (APK)

| File | What it is |
|---|---|
| `fileManager_016app.apk` | **Signed** APK — install on a device |
| `fileManager_016app-unsigned.apk` | **Unsigned** APK — sign yourself before install |

---

## Features

- Browse storage, tabs, bookmarks, and search (`*` glob); single tap selects and double tap opens
- Copy / move / rename (batch: replace, find/replace, prefix/suffix add or delete symbols, replace extension) / delete (trash); batch renames validate name limits
- ZIP, TAR, TAR.GZ — pack, browse in-place, extract
- HashMap `.dat` — pack, browse (`file.dat#/…`), edit entries, unpack
- Eligible small text/image files opened from other apps (`content://` or `file://`) and archive entries can use RAM; size limits are configurable for **ZipOpen**, **OpenAs**, and **Incoming**
- `OpenAs` and Share use a RAM-backed content URI for eligible small files; oversized files and audio/video use file-backed storage for compatibility
- Editor Save on a RAM buffer writes Incoming and toasts Saved; status size uses the buffer length
- Text editor, markdown viewer, HTML viewer
- **Open as text** is available for any file, including images and binary data. Content is decoded as UTF-8 and, when saved, written as UTF-8; ZIP/TAR/HashMap entries can be saved back to their archive
- Images (zoom, GIF, next/prev), video/audio; SVG previews preserve `viewBox` aspect ratio and support inline CSS, named/RGBA colors, grouped styles, common path curves/arcs, and multi-stop linear gradients with bounded source/render sizes
- **Reduce image preview RAM** decodes static previews at a lower resolution; opaque JPEGs also use RGB_565. The source file is not changed; GIF animation is unaffected
- APK install from the row menu (user action only)
- Built-in shell (cd, ls, cat, cp, mv, rm, mkdir, …)
- Dark / light theme, EN / RU
- Settings search
- Custom dark / light chrome colors
- Settings saved on Back; **Back without save** discards changes. Edited/imported `settings.json` is validated; errors show the source line
- Independent switches for operations, error, and crash logs
- Backup export/import under `APP_DATA/com.dlna.FileManager/`
- USB / MicroSD via `StorageManager.getStorageVolumes()` and `getExternalFilesDirs` (it's a demo function)
- Info shows file/folder sizes with exact byte counts; Stats reports process RAM and file-cache RAM usage alongside App Data and Public Export sizes
- Confirm before closing a tab or removing a bookmark (can be disabled in Safety)
- Long-running file operations can continue after dismissing their progress dialog, with completion reported by toast
- Disable system probes skips `/data` and `/sys`

RAM limits have presets from 64 KB through 8 MB, plus a custom value (up to 16 MB). Defaults preserve the previous ZipOpen/Incoming limit of 1.5 MB. Eligible incoming files within the configured limit use RAM-aware viewers or a RAM content URI; oversized, unreadable, and unsupported files use the Incoming cache on disk. Optimization offers thumbnail-cache presets plus a custom count whose maximum adapts to available RAM (256, 512, or 1024 entries).

---

## Layout

```
AndroidManifest.xml
src/com/dlna/FileManager/   Java sources
res/                        App icon
README.md
CHANGE-LOG.md
```

UI is built in code (`MainActivity`, `Ui`, …). There are no `res/layout` XML files.

---

## Permissions

| Permission | Use |
|---|---|
| `READ/WRITE_EXTERNAL_STORAGE` | File access (`requestLegacyExternalStorage`) |
| `REQUEST_INSTALL_PACKAGES` | Install APK from the **Install** menu |
| `INTERNET` | HTML downloads (confirm dialog) |

---

## Build

Sources compile with `javac` against **Maven Android API stubs** (API 19–29). No Android SDK or Gradle project is included.

1. Fetch the API 29 stubs JAR (`org.robolectric:android-all:10-robolectric-5803371`) from Maven and put all `*.java` on the classpath with it.
2. Package compiled DEX classes + `AndroidManifest.xml` + `res/` into an APK.
3. Sign → in the `bin/` folder `fileManager_016app.apk`. Leave a copy unsigned → `fileManager_016app-unsigned.apk`.

Alternatively, you can build the application directly via **Code Studio** (available on Google Play).

`minSdkVersion` 19, `targetSdkVersion` 29.

---

## Usage

- **Tap** — select (75 ms delay)
- **Double-tap** — open
- **⋮** — commands for one item or the selection; choose **Open as text** to bypass preview/type handling
- **Item menu → Share** — share a file with another app
- Path bar — type a path; long-press — Settings
- Pull down at the top of the list — refresh (centered chip, not full width)
- In Settings, type in the search field to filter options; clear it to restore all sections
- For reduced image RAM, close and reopen the preview. The option reduces decoded preview memory; it does not recompress or replace the original file

Settings, tabs, bookmarks and notes live in the app files dir. Public export:

`/storage/emulated/0/APP_DATA/com.dlna.FileManager/`

---

## Language

Settings → **Language: EN / RU**. Identifiers in source are English.

---

## License

You can modify java files, but you can't publish this app.
