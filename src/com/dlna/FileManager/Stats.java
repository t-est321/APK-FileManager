package com.dlna.FileManager;
import android.content.Context;
import android.os.Debug;
import android.os.StatFs;
import java.io.File;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
final class Stats {
  private static final int CACHE_MAX = 48;
  private static final long CACHE_TTL_MS = 15000L;
  private static final LinkedHashMap<String, CacheEntry> SCAN_CACHE =
    new LinkedHashMap<String, CacheEntry>(CACHE_MAX, 0.75f, true);
  static final class FolderScan {
    int files;
    int dirs;
    long size;
    long ms;
    boolean cached;
    boolean complete = true;
  }
  private static final class CacheEntry {
    final FolderScan scan;
    final long created;
    final long modified;
    final long length;
    CacheEntry(FolderScan scan, long created, long modified, long length) {
      this.scan = scan;
      this.created = created;
      this.modified = modified;
      this.length = length;
    }
  }
  private Stats() {}
  static String heapLine() {
    Runtime rt = Runtime.getRuntime();
    long free = rt.freeMemory();
    long used = rt.totalMemory() - free;
    return "Used: " + FileOps.humanSize(used) + "\nFree: " + FileOps.humanSize(free);
  }
  static String ramLine() {
    Debug.MemoryInfo mi = new Debug.MemoryInfo();
    Debug.getMemoryInfo(mi);
    return "Used: " + FileOps.humanSize((long) mi.getTotalPss() * 1024L);
  }
  static String build(Context c) {
    StringBuilder sb = new StringBuilder(256);
    AppSettings settings = AppSettings.get();
    if (!settings.optNoHeap) {
      sb.append("[ Heap ]\n");
      sb.append(heapLine());
      sb.append("\n\n[ RAM ]\n");
      sb.append(ramLine());
      ZipBrowse.RamUsage cache = ZipBrowse.ramUsage();
      sb.append("\nFile cache: ").append(FileOps.humanSize(cache.bytes)).append(" / ")
        .append(FileOps.humanSize(cache.limit)).append(" (")
        .append(cache.entries).append(" entries)");
      sb.append("\n\n");
    }
    sb.append("[ Storage ]\n");
    sb.append(storageLine("Internal", c.getFilesDir()));
    File appDir = c.getFilesDir().getParentFile();
    File settingsFile = AppSettings.file(c);
    FolderScan app = scan(appDir);
    sb.append("\n[ App Data ]\n");
    sb.append("Path: ").append(appDir.getAbsolutePath()).append('\n');
    sb.append("Total (depth ").append(settings.folderScanDepth()).append("): ")
      .append(FileOps.humanSize(app.size));
    appendScanStatus(sb, app);
    sb.append("Settings: ").append(FileOps.humanSize(settingsFile.exists() ? settingsFile.length() : 0));
    sb.append("\n\n[ Public Export ]\n");
    File pub = AppSettings.publicDir();
    File publicSettings = AppSettings.publicSettings();
    FolderScan exported = scan(pub);
    sb.append("Path: ").append(pub.getAbsolutePath()).append('\n');
    sb.append("Total (depth ").append(settings.folderScanDepth()).append("): ")
      .append(FileOps.humanSize(exported.size));
    appendScanStatus(sb, exported);
    sb.append("Settings: ").append(publicSettings.exists()
      ? FileOps.humanSize(publicSettings.length()) : "not exported yet");
    return sb.toString();
  }
  static FolderScan scan(File dir) {
    return scan(dir, AppSettings.get().folderScanDepth());
  }
  static FolderScan scan(File dir, int maxDepth) {
    FolderScan result = new FolderScan();
    if (dir == null) {
      result.complete = false;
      return result;
    }
    int depth = Math.max(0, Math.min(16, maxDepth));
    AppSettings settings = AppSettings.get();
    boolean useCache = settings.optCacheFolderScans;
    String key = cacheKey(dir, depth);
    File stamp = ZipBrowse.isZipPath(dir.getAbsolutePath())
      ? ZipBrowse.zipOf(dir.getAbsolutePath()) : dir;
    long modified = stamp.lastModified();
    long length = stamp.isFile() ? stamp.length() : 0L;
    long now = System.currentTimeMillis();
    if (useCache) {
      synchronized (SCAN_CACHE) {
        CacheEntry entry = SCAN_CACHE.get(key);
        if (entry != null && now >= entry.created && now - entry.created <= CACHE_TTL_MS
            && entry.modified == modified && entry.length == length) {
          result = copy(entry.scan);
          result.ms = 0L;
          result.cached = true;
          return result;
        }
        if (entry != null) {
          SCAN_CACHE.remove(key);
        }
      }
    }
    long start = System.currentTimeMillis();
    HashSet<String> visited = new HashSet<String>();
    if (ZipBrowse.isZipPath(dir.getAbsolutePath())) {
      String path = dir.getAbsolutePath();
      ZipBrowse.Node node = ZipBrowse.meta(path);
      if (node != null && !node.dir) {
        result.files++;
        if (node.size < 0L) {
          result.complete = false;
        } else {
          result.size = node.size;
        }
      } else if (ZipBrowse.innerOf(path).length() == 0 || ZipBrowse.isDir(dir)) {
        walkZip(dir, result, 0, depth, visited);
      } else {
        result.complete = false;
      }
    } else if (dir.isDirectory()) {
      walk(dir, result, 0, depth, visited);
    } else if (dir.isFile()) {
      result.files++;
      result.size = dir.length();
    } else {
      result.complete = false;
    }
    result.ms = System.currentTimeMillis() - start;
    if (useCache && result.complete && !Thread.currentThread().isInterrupted()) {
      synchronized (SCAN_CACHE) {
        SCAN_CACHE.put(key, new CacheEntry(copy(result), System.currentTimeMillis(), modified, length));
        while (SCAN_CACHE.size() > CACHE_MAX) {
          String oldest = SCAN_CACHE.keySet().iterator().next();
          SCAN_CACHE.remove(oldest);
        }
      }
    }
    return result;
  }
  static FolderScan scanMany(File[] roots) {
    FolderScan total = new FolderScan();
    if (roots == null) {
      return total;
    }
    long start = System.currentTimeMillis();
    int depth = AppSettings.get().folderScanDepth();
    File[] list = roots;
    total.cached = list.length > 0;
    for (int i = 0; i < list.length; i++) {
      if (Thread.currentThread().isInterrupted()) {
        total.complete = false;
        break;
      }
      File f = list[i];
      if (f == null) {
        total.complete = false;
        continue;
      }
      if (ZipBrowse.isZipPath(f.getAbsolutePath()) || f.isDirectory()) {
        if (f.isDirectory() || ZipBrowse.isDir(f)) {
          total.dirs++;
        }
        add(total, scan(f, depth));
      } else if (f.isFile()) {
        total.files++;
        total.cached = false;
        total.size = addSize(total.size, f.length());
      } else {
        total.complete = false;
      }
    }
    total.ms = System.currentTimeMillis() - start;
    return total;
  }
  static void invalidateAll() {
    synchronized (SCAN_CACHE) {
      SCAN_CACHE.clear();
    }
  }
  private static void walk(File dir, FolderScan scan, int depth, int maxDepth,
      HashSet<String> visited) {
    if (dir == null || Thread.currentThread().isInterrupted()) {
      scan.complete = false;
      return;
    }
    if (!visited.add(canonical(dir))) {
      return;
    }
    File[] kids = dir.listFiles();
    if (kids == null) {
      scan.complete = false;
      return;
    }
    for (int i = 0; i < kids.length; i++) {
      if (Thread.currentThread().isInterrupted()) {
        scan.complete = false;
        return;
      }
      File f = kids[i];
      if (f.isDirectory()) {
        scan.dirs++;
        if (depth < maxDepth) {
          walk(f, scan, depth + 1, maxDepth, visited);
        }
      } else {
        scan.files++;
        scan.size = addSize(scan.size, f.length());
      }
    }
  }
  private static void walkZip(File path, FolderScan scan, int depth, int maxDepth,
      HashSet<String> visited) {
    if (path == null || Thread.currentThread().isInterrupted()) {
      scan.complete = false;
      return;
    }
    if (!visited.add(path.getAbsolutePath())) {
      return;
    }
    File zip = ZipBrowse.zipOf(path.getAbsolutePath());
    String inner = ZipBrowse.innerOf(path.getAbsolutePath());
    List<ZipBrowse.Node> nodes;
    try {
      nodes = ZipBrowse.list(zip, inner, true);
    } catch (Exception e) {
      scan.complete = false;
      return;
    }
    for (int i = 0; i < nodes.size(); i++) {
      if (Thread.currentThread().isInterrupted()) {
        scan.complete = false;
        return;
      }
      ZipBrowse.Node node = nodes.get(i);
      if (node.dir) {
        scan.dirs++;
        if (depth < maxDepth) {
          walkZip(ZipBrowse.child(zip, node.inner), scan, depth + 1, maxDepth, visited);
        }
      } else {
        scan.files++;
        if (node.size < 0L) {
          scan.complete = false;
        } else {
          scan.size = addSize(scan.size, node.size);
        }
      }
    }
  }
  private static void add(FolderScan target, FolderScan source) {
    target.files += source.files;
    target.dirs += source.dirs;
    target.size = addSize(target.size, source.size);
    target.complete = target.complete && source.complete;
    target.cached = target.cached && source.cached;
  }
  private static long addSize(long current, long add) {
    if (add <= 0L) {
      return current;
    }
    return Long.MAX_VALUE - current < add ? Long.MAX_VALUE : current + add;
  }
  private static FolderScan copy(FolderScan source) {
    FolderScan out = new FolderScan();
    out.files = source.files;
    out.dirs = source.dirs;
    out.size = source.size;
    out.ms = source.ms;
    out.cached = source.cached;
    out.complete = source.complete;
    return out;
  }
  private static String cacheKey(File dir, int depth) {
    return canonical(dir) + "#" + depth;
  }
  private static String canonical(File path) {
    try {
      return path.getCanonicalPath();
    } catch (Exception e) {
      return path.getAbsolutePath();
    }
  }
  private static void appendScanStatus(StringBuilder sb, FolderScan scan) {
    if (!scan.complete) {
      sb.append(" (incomplete)");
    } else if (scan.cached) {
      sb.append(" (cached)");
    }
    sb.append('\n');
  }
  private static String storageLine(String label, File path) {
    try {
      StatFs fs = new StatFs(path.getAbsolutePath());
      long total = (long) fs.getBlockSize() * fs.getBlockCount();
      long free = (long) fs.getBlockSize() * fs.getAvailableBlocks();
      return label + ": " + FileOps.humanSize(total - free) + " used / "
        + FileOps.humanSize(total) + " total\n";
    } catch (Exception e) {
      return label + ": n/a\n";
    }
  }
}
