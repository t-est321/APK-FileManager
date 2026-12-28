## 5.0.1 (73)

- Android 11+ removable USB/SD browsing now requests the special `MANAGE_EXTERNAL_STORAGE` access only when a detected mounted volume cannot be listed. The empty state explains the requirement, opens the app-specific Settings page with a fallback, and refreshes the folder on return if access was granted; version name/code and target SDK are unchanged.
- Improved USB/MicroSD discovery with removable-volume filtering, `/storage` and app-external-directory fallbacks, and Android 13 mapping from `/mnt/media_rw/<UUID>` to the public `/storage/<UUID>` path.
- Files with extensions not assigned to a Settings file-type group, and files whose mapped type group is turned off, now open in the text editor; the Open Size limit still applies.
- Hardened double-tap routing so both taps must target the same row; a quick tap on a different row still selects that item. Single-row selection redraws only the affected visible row and uses a cached byte total for faster multi-selection.
- Terminal `rm` moves files and folders to Trash by default; `rm -n` permanently deletes. Terminal output is retained in a bounded 65,536-character RAM buffer (about 128 KiB of UTF-16 text) and can be cleared from Optimization.
- File-delete confirmation uses a neutral delete prompt and an unchecked-by-default themed custom **Delete permanently** checkbox; leaving it off moves selected items to Trash.
- Added list-row music artwork, independent local Markdown image compression, an explicitly warned RAM-limit bypass for OpenAs/Incoming/ZipOpen, and a configurable `tabs.txt` save interval.
- Settings → Action buttons now uses themed custom checkboxes to enable or disable each configured action. Disabled actions stay listed and can be re-enabled; the options menu still reorders or removes them, and Add/Restore remain available.
- Improved `..` navigation and immediate item selection while retaining double-tap open for files and folders.
- Added copyable ZIP/TAR archive-check reports that validate entry data, CRCs, TAR checksums, and GZIP streams.
- ZIP add/delete/rename/replace now build and validate the replacement in bounded RAM, refuse unsafe heap requirements, and avoid creating a disk `.tmp` file.
- Large editor text now clears/disables Undo/Redo and hides line numbers above `HUGE_CHARS = 200000`; the editor keeps a minimum `MAX_LOAD` of 2 MiB.
- Documented the `.dat` serialized HashMap tree, editor safeguards, RAM-only ZIP rewrite path, and new settings in README.

## 5.0.0 (72)

- Settings can be searched by option and section title; search results keep their section headings.
- Added independent switches for error logs and crash logs, separate from `ops.log` logging. Removed duplicate crash-log writes.
- Added separate RAM file-size limits for ZipOpen, OpenAs, and Incoming, including custom values up to 16 MB.
- OpenAs and Share can provide eligible files from the RAM cache through the content provider; large files and audio/video remain file-backed for those flows.
- Incoming intents also resolve URIs from `ClipData`; eligible text, HTML/Markdown, image, and audio/video files use RAM-aware viewers, while other types are offered to compatible apps through the RAM content provider. Oversized, unreadable, unsupported, or cache-capacity-limited inputs fall back to disk; legacy `file://` paths still fall back in place.
- RAM-backed ZIP/Incoming text is handed to the editor's bounded loader instead of being rejected by the general Open Size gate; HTML/Markdown and media viewers read from RAM, and held Incoming/OpenAs entries survive ZIP-cache clears and MainActivity teardown.
- Active RAM entries are leased while Editor/Viewer uses them; shared entries have renewable 30-minute retention. Cache pressure no longer evicts active data; new entries fall back instead of breaking existing readers.
- Stats reports depth-limited App Data and Public Export folder sizes, with optional short-lived scan-result caching; scans run in the background without a progress dialog.
- Folder Info and multi-select Info use the configurable scan-depth limit, including ZIP/TAR archive folders, and label cached or incomplete results.
- Optimization adds a 1-8 level folder-scan depth, a folder-scan cache toggle, thumbnail RAM-cache presets and a custom count capped at 256, 512, or 1024 according to available system RAM, deferral of decoding while scrolling, and a clear action for cached file data.
- Stats reports the file-data RAM cache payload size, entry count, and capacity; clearing the file cache preserves entries pinned by active viewers.
- Batch Rename Prefix/Suffix now offer Add symbols and Delete symbols with over-delete and 255-byte filename checks; Extension reliably replaces the final extension while preserving earlier dots.
- Long-running copy, move, clear, extraction, and delete progress dialogs can be dismissed with **Run in background**; the task continues and its result toast remains available.
- Info size lines include the exact byte count alongside the human-readable size.
- Thumbnail entries use a bounded least-recently-used cache; decoding resumes when scrolling stops, and obsolete bitmap references are released without recycling bitmaps still displayed by views.
- Activity-owned background work is interrupted on teardown; worker threads do not retain dismissed progress dialogs or bars, and image decoding discards canceled results using weak UI references.
- File and folder activation uses a confirmed double tap; single taps select items. Image zoom handles pinch input once, supports double-tap zoom, and clamps panning to the image bounds.
- Added the Modern visual style for both dark and light modes while retaining Classic and existing accent/custom color settings.
- Clarified image preview memory reduction: static previews are downsampled and opaque JPEGs use RGB_565; original files are unchanged. GIF animation is unaffected.
- SVG rendering honors `viewBox` aspect ratio, CSS-style precedence, RGBA colors, inherited group styles, smooth curves/arcs, and linear-gradient units and stops.
- Settings JSON is checked for wrong types and out-of-range/negative values at load and import; errors identify the source line.
- Bounded SVG source/render allocations and release failed, stale, and superseded image bitmaps; cache clears no longer recycle bitmaps still owned by views.
- Removed the gesture hint from image/GIF toasts.
- Added **Open as text** for any file; ZIP/TAR/HashMap entries can be edited and saved back, with saved text encoded as UTF-8.
- Fixed HashMap entry materialization for Open As/Share paths and hid text-open commands on virtual folders.
- Removed unused `SettingsActivity.changed` state and an unused import; eliminated duplicate crash handling.
- Removed unused FileOps helpers and consolidated duplicate HashMap entry filename logic.

## 4.2.2 (71)

- Notes button on the New File / New Folder action panel; Hide Notes in settings.
- Files from other apps open in RAM (disk Incoming only if too large).
- Archive view uses the RAM cache and no longer writes a zip-open file.
- Stats: `[ RAM ] Used` is process PSS; `[ Package ]` removed.
- Heap still shows Used / Free.
- Stats Storage no longer lists External.
- Hide Info also hides Info on multi-select (including zip).
- Multi-select Info no longer shows heap / RAM.
- Confirm before closing a tab or removing a bookmark; Disable tab / bookmark delete warning (off by default).
- Pull-to-refresh is a centered chip, not a full-width bar.
- Dead `hintRow` field and always-true `vis(...)` calls removed.
- Close-tab confirm skipped on the last tab; closing a tab left of the current one keeps the same folder.
- Incoming video/audio skip RAM; `file://` opens the path in place.
- RAM cache keys are unique; eviction is LRU (`LinkedHashMap`), not `HashMap` iteration order.
- RAM open falls back to disk for html/md, video/audio, binary (unless Open binary), and images when media preview is off.
- Editor status uses RAM byte length; Save on a RAM-only buffer writes Incoming and toasts Saved.
- Open dialogs are dismissed only for the destroying activity.
- `FileOps.progCb` is cleared only by the job that set it.
- Stats PSS is gathered off the UI thread.
- Pull-to-refresh ignores a few pixels of list overscroll.

## 4.2.1 (70)

- Batch rename: replace whole name, find/replace, prefix, suffix, extension.
- Disable system probes also skips `/sys` and does not run `Probe.forPath` on those trees.
- Hide Info on the file menu.
- Heap Used / Free and a single RAM figure in Info and Stats; hide from Optimization (`optNoHeap`).
- Archive file view cached in RAM (bounded).
- Dead `lowRam` flag removed.
- Zip open no longer re-extracts when the RAM cache hits.

## 4.2.0 (69)

- Custom chrome colors off by default (`useCustomChrome = false`).
- HTML zoom off by default (`htmlZoom = false`).
- Hide Log button on by default (`hideLog = true`).
- **Disable verified** removed (`optNoVerified` / `/sys` probe skip).
- Clear Incoming / ZipOpen / OpenAs on exit removed.
- Dead Lang keys removed (`Show details`, `Show folder counts`, `Dark`, `Light`).
- Dead compact ternary `4 : 4` removed.
- Duplicate chrome color rows collapsed; accent/folder pickers merged.
- Custom chrome colors stored as dark/light arrays (`chromeD` / `chromeL`).
- Open dialogs dismissed on activity destroy (Settings, Terminal, Trash, and other screens).

## 4.1.28 (68)

- App uploaded
