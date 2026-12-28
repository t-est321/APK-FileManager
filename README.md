# File Manager

Lightweight Android file manager. Java 7, no XML layouts, no AppCompat.

**Package:** `com.dlna.FileManager`  
**Version:** 5.0.1 (versionCode 73)  
**SDK:** min 19 / target 29

---

## Downloads (APK)

| File | What it is |
|---|---|
| `fileManager_016app.apk` | **Signed** APK — install on a device |
| `fileManager_016app-unsigned.apk` | **Unsigned** APK — sign yourself before install |

---

## Screenshot

![Screenshot](screenshot_1.png)

![Screenshot2](screenshot_2.png)

![Screenshot3](screenshot_3.png)

---

## Features

- Browse storage, tabs, bookmarks, and search (`*` glob); single tap selects and double tap opens
- Copy / move / rename (batch: replace, find/replace, prefix/suffix add or delete symbols, replace extension) / delete (trash); batch renames validate name limits
- ZIP, TAR, TAR.GZ — pack, browse in-place, extract; ZIP edits are rebuilt and validated in a bounded RAM buffer before the original is overwritten (no disk `.tmp`)
- HashMap `.dat` — pack, browse (`file.dat#/…`), edit entries, unpack; the file is an `ObjectOutputStream`-serialized tree of `HashMap` objects, with names as keys and nested maps or `byte[]` values
- Eligible small text/image files opened from other apps (`content://` or `file://`) and archive entries can use RAM; size limits are configurable for **ZipOpen**, **OpenAs**, and **Incoming**
- `OpenAs` and Share use a RAM-backed content URI for eligible small files; oversized files and audio/video use file-backed storage for compatibility
- Editor Save on a RAM buffer writes Incoming and toasts Saved; status size uses the buffer length
- Text editor, markdown viewer, HTML viewer
- **Open as text** is available for any file, including images and binary data. Content is decoded as UTF-8 and, when saved, written as UTF-8; ZIP/TAR/HashMap entries can be saved back to their archive
- Files with an unknown extension, or with a disabled file-type group in Settings, open in the text editor instead of a type-specific viewer or archive browser; the configured Open Size limit still applies
- Double-tap opens only when both taps land on the same row; quick taps on different rows still select the second item. Selection updates redraw visible rows only and cache the selected-byte total for faster multi-select
- Images (zoom, GIF, next/prev), video/audio; SVG previews preserve `viewBox` aspect ratio and support inline CSS, named/RGBA colors, grouped styles, common path curves/arcs, and multi-stop linear gradients with bounded source/render sizes
- **Reduce image preview RAM** decodes static previews at a lower resolution; opaque JPEGs also use RGB_565. The source file is not changed; GIF animation is unaffected
- APK install from the row menu (user action only)
- Built-in shell (cd, ls, cat, cp, mv, rm, mkdir, …); `rm` moves items to Trash by default, while `rm -n` permanently deletes. Terminal output is kept in a bounded 65,536-character RAM buffer (~128 KiB of UTF-16 text) and can be cleared in Optimization
- Dark / light theme, EN / RU
- Settings search; local Markdown images can be decoded at half-size in RGB_565, independently of SVG options
- Optional embedded music artwork in audio-file rows
- Main-screen built-in action buttons use custom checkboxes to show or hide each action. Disabled actions stay in the list and can be re-enabled; visible actions can be reordered, removed, or added back, and invalid/duplicate saved names are reported
- Configurable `tabs.txt` save interval (1–300 seconds)
- Archive error checks report entry/CRC or TAR/GZIP validation results in a copyable, dismissible report
- Custom dark / light chrome colors
- Settings saved on Back; **Back without save** discards changes. Edited/imported `settings.json` is validated; errors show the source line
- Independent switches for operations, error, and crash logs
- Backup export/import under `APP_DATA/com.dlna.FileManager/`
- USB / MicroSD volume discovery uses `StorageManager`, app external directories, and mounted `/storage` paths; Android 13 `/mnt/media_rw/<UUID>` results are mapped to `/storage/<UUID>`. If a detected removable volume cannot be listed on Android 11+, the app offers the system **All files access** setting and refreshes the folder after access is granted
- Info shows file/folder sizes with exact byte counts; Stats reports process RAM and file-cache RAM usage alongside App Data and Public Export sizes
- Confirm before closing a tab or removing a bookmark (can be disabled in Safety)
- Long-running file operations can continue after dismissing their progress dialog, with completion reported by toast
- Disable system probes skips `/data` and `/sys`

RAM limits have presets from 64 KB through 8 MB, plus a custom value (up to 16 MB). Defaults preserve the previous ZipOpen/Incoming limit of 1.5 MB. The optional **Disable RAM size limit** switch removes those fixed per-file limits for OpenAs, Incoming, and ZipOpen; the allowed buffer is still bounded by available heap, so use this only on devices with a large amount of RAM. ZIP editing has its own stricter heap check and refuses an edit if the in-memory result cannot fit safely. This switch does not change the independent thumbnail-cache limit. Eligible incoming files within the active limit use RAM-aware viewers or a RAM content URI; oversized, unreadable, and unsupported files use the Incoming cache on disk. Optimization offers thumbnail-cache presets plus a custom count whose maximum adapts to available RAM (256, 512, or 1024 entries).

---

## Memory safeguards

The text editor reads at least `MAX_LOAD = 2,097,152` bytes, even when the configured open-size limit is smaller; larger files may be opened partially and are marked read-only when truncated. When the loaded/edited text exceeds `HUGE_CHARS = 200,000`, line-number gutter rendering and Undo/Redo are automatically disabled, and the history snapshots are released to reduce heap use.

ZIP add, delete, rename, and replace operations build the new archive in a bounded RAM buffer, validate its entries and CRCs, and only then overwrite the original archive. No disk `<archive>.tmp` is created. If the source/result and validation buffers cannot fit within a safe amount of available heap, the edit is refused before the original is modified.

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
| `READ/WRITE_EXTERNAL_STORAGE` | Legacy shared-storage access (`requestLegacyExternalStorage`) |
| `MANAGE_EXTERNAL_STORAGE` | Android 11+ special **All files access**, requested on demand when a detected USB/SD volume cannot be listed |
| `REQUEST_INSTALL_PACKAGES` | Install APK from the **Install** menu |
| `INTERNET` | HTML downloads (confirm dialog) |

All files access is a user-controlled Android setting, not a runtime permission dialog. The app asks only when you open a detected removable volume that the current file APIs cannot list; granting it returns to the same folder and refreshes the list. Android's protected app-data directories remain subject to system restrictions. Google Play reviews this permission under its file-manager policy.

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

- **Tap** — select immediately
- **Double-tap** — open
- **⋮** — commands for one item or the selection; choose **Open as text** to bypass preview/type handling
- **Item menu → Share** — share a file with another app
- **Delete** — the confirmation dialog uses an unchecked, custom-themed **Delete permanently** checkbox. Leave it off to move selected items to Trash; turn it on to permanently remove them.
- Path bar — type a path; long-press — Settings
- On Android 11+, if a mounted USB/SD volume shows an access message, tap it, confirm, and enable **Allow access to manage all files** in Android Settings; returning to File Manager refreshes that volume. You can cancel and tap the message later.
- Pull down at the top of the list — refresh (centered chip, not full width)
- In Settings, type in the search field to filter options; clear it to restore all sections
- Settings → Optimization controls local Markdown image compression, terminal-output clearing, RAM-limit behavior, and the independent thumbnail cache
- For reduced image RAM, close and reopen the preview. The option reduces decoded preview memory; it does not recompress or replace the original file

Settings, tabs, bookmarks and notes live in the app files dir. Public export:

`/storage/emulated/0/APP_DATA/com.dlna.FileManager/`

---

## Language

Settings → **Language: EN / RU**. Identifiers in source are English.

---

## License

You can modify java files, but you can't publish this app.
