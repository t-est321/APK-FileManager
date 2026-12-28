package com.dlna.FileManager;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
final class ZipBrowse {
  static final String SEP = "!/";
  static final class Node {
    String name;
    String inner;
    boolean dir;
    long size;
    long time;
  }
  static final class RamUsage {
    final int entries;
    final long bytes;
    final long limit;
    RamUsage(int entries, long bytes, long limit) {
      this.entries = entries;
      this.bytes = bytes;
      this.limit = limit;
    }
  }
  static final class RamClearResult {
    final int removedEntries;
    final long removedBytes;
    final int retainedEntries;
    final long retainedBytes;
    RamClearResult(int removedEntries, long removedBytes, int retainedEntries, long retainedBytes) {
      this.removedEntries = removedEntries;
      this.removedBytes = removedBytes;
      this.retainedEntries = retainedEntries;
      this.retainedBytes = retainedBytes;
    }
  }
  private static final HashMap<String, Node> META = new HashMap<String, Node>();
  private static final LinkedHashMap<String, byte[]> RAM =
    new LinkedHashMap<String, byte[]>(16, 0.75f, true);
  private static final HashMap<String, Integer> RAM_PINS = new HashMap<String, Integer>();
  private static final HashMap<String, Long> RAM_KEEP_UNTIL = new HashMap<String, Long>();
  private static final int META_MAX = 128;
  private static final int RAM_MAX = 6;
  private static final long RAM_HOLD_MILLIS = 1800000L;
  private static long ramBytes;
  private ZipBrowse() {}
  static boolean isZipPath(String p) {
    if (p == null || p.length() == 0) {
      return false;
    }
    if (p.indexOf(SEP) >= 0) {
      return true;
    }
    return p.endsWith("!") && FileOps.isArchive(p.substring(0, p.length() - 1));
  }
  static File zipOf(String p) {
    int i = p.indexOf(SEP);
    if (i >= 0) {
      return new File(p.substring(0, i));
    }
    if (p.endsWith("!")) {
      return new File(p.substring(0, p.length() - 1));
    }
    return new File(p);
  }
  static String innerOf(String p) {
    int i = p.indexOf(SEP);
    if (i < 0) {
      return "";
    }
    String s = p.substring(i + SEP.length());
    while (s.startsWith("/")) {
      s = s.substring(1);
    }
    if (s.endsWith("/")) {
      s = s.substring(0, s.length() - 1);
    }
    if (".".equals(s)) {
      return "";
    }
    return s;
  }
  static File root(File zip) {
    return new File(zip.getAbsolutePath() + SEP + ".");
  }
  static synchronized void clear() {
    META.clear();
    RAM.clear();
    RAM_PINS.clear();
    RAM_KEEP_UNTIL.clear();
    ramBytes = 0L;
  }
  static synchronized void clearZipCache() {
    META.clear();
    long now = System.currentTimeMillis();
    pruneExpiredRamLocked(now);
    ArrayList<String> keys = new ArrayList<String>(RAM.keySet());
    for (int i = 0; i < keys.size(); i++) {
      String key = keys.get(i);
      if (!key.startsWith("hold\n") && ramPinCount(key) == 0) {
        removeRamLocked(key);
      }
    }
  }
  private static long ramMaxBytes() {
    try {
      return AppSettings.get().ramCacheLimit();
    } catch (Exception e) {
      return AppSettings.RAM_SIZE_MAX;
    }
  }
  static synchronized RamUsage ramUsage() {
    pruneExpiredRamLocked(System.currentTimeMillis());
    return new RamUsage(RAM.size(), ramBytes, ramMaxBytes());
  }
  static synchronized RamClearResult clearRamCache() {
    int removedEntries = 0;
    long removedBytes = 0L;
    int retainedEntries = 0;
    long retainedBytes = 0L;
    ArrayList<String> keys = new ArrayList<String>(RAM.keySet());
    for (int i = 0; i < keys.size(); i++) {
      String key = keys.get(i);
      byte[] data = RAM.get(key);
      if (data == null) {
        continue;
      }
      if (ramPinCount(key) > 0) {
        retainedEntries++;
        retainedBytes += data.length;
      } else {
        removedEntries++;
        removedBytes += data.length;
        removeRamLocked(key);
      }
    }
    return new RamClearResult(removedEntries, removedBytes, retainedEntries, retainedBytes);
  }
  static byte[] viewBytes(File zip, String inner) {
    if (zip == null || inner == null || inner.length() == 0) {
      return null;
    }
    String key = ramKey(zip, inner);
    byte[] hit = getRam(key);
    if (hit != null) {
      return hit;
    }
    long max = AppSettings.get().zipOpenLimit();
    byte[] b = readInner(zip, inner, max);
    if (b == null || !putRam(key, b)) {
      return null;
    }
    return getRam(key);
  }
  static String ramKey(File zip, String inner) {
    if (zip == null || inner == null) {
      return "";
    }
    return zip.getAbsolutePath() + "\n" + inner;
  }
  static synchronized byte[] getRam(String key) {
    if (key == null || key.length() == 0) {
      return null;
    }
    long now = System.currentTimeMillis();
    Long keepUntil = RAM_KEEP_UNTIL.get(key);
    if (keepUntil != null && keepUntil.longValue() <= now && ramPinCount(key) == 0) {
      removeRamLocked(key);
      return null;
    }
    byte[] bytes = RAM.get(key);
    if (bytes == null) {
      RAM_KEEP_UNTIL.remove(key);
      RAM_PINS.remove(key);
      return null;
    }
    if (keepUntil != null) {
      RAM_KEEP_UNTIL.put(key, Long.valueOf(now + RAM_HOLD_MILLIS));
    }
    return bytes;
  }
  static synchronized void removeRam(String key) {
    if (key != null && key.length() > 0) {
      removeRamLocked(key);
    }
  }
  static synchronized boolean pinRam(String key) {
    if (getRam(key) == null) {
      return false;
    }
    RAM_PINS.put(key, Integer.valueOf(ramPinCount(key) + 1));
    return true;
  }
  static synchronized void unpinRam(String key) {
    int count = ramPinCount(key);
    if (count <= 1) {
      RAM_PINS.remove(key);
    } else {
      RAM_PINS.put(key, Integer.valueOf(count - 1));
    }
    pruneExpiredRamLocked(System.currentTimeMillis());
  }
  static synchronized String holdRam(String name, byte[] b, long max) {
    if (name == null || b == null || max <= 0L || b.length > max || b.length > ramMaxBytes()) {
      return null;
    }
    String key = "hold\n" + System.nanoTime() + "\n" + name.replace('/', '_');
    if (!putRam(key, b)) {
      return null;
    }
    RAM_KEEP_UNTIL.put(key, Long.valueOf(System.currentTimeMillis() + RAM_HOLD_MILLIS));
    return key;
  }
  static synchronized boolean putRam(String key, byte[] b) {
    long maxBytes = ramMaxBytes();
    if (key == null || key.length() == 0 || b == null || b.length > maxBytes) {
      return false;
    }
    long now = System.currentTimeMillis();
    pruneExpiredRamLocked(now);
    byte[] old = RAM.get(key);
    long neededBytes = ramBytes - (old == null ? 0L : old.length) + b.length;
    int neededCount = RAM.size() + (old == null ? 1 : 0);
    ArrayList<String> drop = new ArrayList<String>();
    ArrayList<String> keys = new ArrayList<String>(RAM.keySet());
    for (int i = 0; i < keys.size() && (neededCount > RAM_MAX || neededBytes > maxBytes); i++) {
      String candidate = keys.get(i);
      if (candidate.equals(key) || ramProtected(candidate, now)) {
        continue;
      }
      byte[] value = RAM.get(candidate);
      if (value == null) {
        continue;
      }
      drop.add(candidate);
      neededCount--;
      neededBytes -= value.length;
    }
    if (neededCount > RAM_MAX || neededBytes > maxBytes) {
      return false;
    }
    for (int i = 0; i < drop.size(); i++) {
      removeRamLocked(drop.get(i));
    }
    old = RAM.put(key, b);
    if (old != null) {
      ramBytes -= old.length;
    }
    ramBytes += b.length;
    return true;
  }
  private static int ramPinCount(String key) {
    Integer count = RAM_PINS.get(key);
    return count == null ? 0 : count.intValue();
  }
  private static boolean ramProtected(String key, long now) {
    if (ramPinCount(key) > 0) {
      return true;
    }
    Long keepUntil = RAM_KEEP_UNTIL.get(key);
    return keepUntil != null && keepUntil.longValue() > now;
  }
  private static void pruneExpiredRamLocked(long now) {
    ArrayList<String> keys = new ArrayList<String>(RAM_KEEP_UNTIL.keySet());
    for (int i = 0; i < keys.size(); i++) {
      String key = keys.get(i);
      Long keepUntil = RAM_KEEP_UNTIL.get(key);
      if (keepUntil == null || keepUntil.longValue() <= now) {
        if (ramPinCount(key) == 0) {
          removeRamLocked(key);
        }
      }
    }
  }
  private static void removeRamLocked(String key) {
    byte[] removed = RAM.remove(key);
    if (removed != null) {
      ramBytes -= removed.length;
    }
    RAM_PINS.remove(key);
    RAM_KEEP_UNTIL.remove(key);
  }
  private static byte[] readInner(File zip, String inner, long max) {
    if (TarOps.tarName(zip.getName())) {
      return null;
    }
    ZipFile zf = null;
    InputStream in = null;
    try {
      zf = new ZipFile(zip);
      String want = norm(inner);
      ZipEntry e = zf.getEntry(inner);
      if (e == null) {
        Enumeration<? extends ZipEntry> en = zf.entries();
        while (en.hasMoreElements()) {
          ZipEntry x = en.nextElement();
          if (want.equals(norm(x.getName())) && !x.isDirectory()) {
            e = x;
            break;
          }
        }
      }
      if (e == null || e.isDirectory()) {
        return null;
      }
      if (e.getSize() > max && e.getSize() >= 0L) {
        return null;
      }
      in = zf.getInputStream(e);
      ByteArrayOutputStream bo = new ByteArrayOutputStream();
      byte[] buf = new byte[8192];
      int n;
      long total = 0L;
      while ((n = in.read(buf)) != -1) {
        if (n == 0) {
          continue;
        }
        total += n;
        if (total > max) {
          return null;
        }
        bo.write(buf, 0, n);
      }
      return bo.toByteArray();
    } catch (OutOfMemoryError e) {
      return null;
    } catch (Exception e) {
      return null;
    } finally {
      if (in != null) {
        try {
          in.close();
        } catch (Exception ignored) {}
      }
      if (zf != null) {
        try {
          zf.close();
        } catch (Exception ignored) {}
      }
    }
  }
  static File child(File zip, String inner) {
    if (inner == null || inner.length() == 0) {
      return root(zip);
    }
    return new File(zip.getAbsolutePath() + SEP + inner);
  }
  static File parent(File cur) {
    String p = cur.getAbsolutePath();
    if (!isZipPath(p)) {
      return cur.getParentFile();
    }
    File zip = zipOf(p);
    String inner = innerOf(p);
    if (inner.length() == 0) {
      return zip.getParentFile();
    }
    int sl = inner.lastIndexOf('/');
    if (sl < 0) {
      return root(zip);
    }
    return child(zip, inner.substring(0, sl));
  }
  static String display(File cur) {
    String p = cur.getAbsolutePath();
    if (!isZipPath(p)) {
      return p;
    }
    File zip = zipOf(p);
    String inner = innerOf(p);
    return inner.length() == 0 ? zip.getAbsolutePath() : zip.getAbsolutePath() + "/" + inner;
  }
  static Node meta(String path) {
    return META.get(path);
  }
  static boolean isDir(File f) {
    String p = f.getAbsolutePath();
    if (!isZipPath(p)) {
      return false;
    }
    if (innerOf(p).length() == 0) {
      return true;
    }
    Node n = META.get(p);
    return n != null && n.dir;
  }
  static List<Node> list(File zip, String inner, boolean showHidden) throws IOException {
    if (TarOps.tarName(zip.getName())) {
      return kidsFromNames(tarNames(zip), inner, showHidden);
    }
    String prefix = inner == null ? "" : inner;
    if (prefix.startsWith("/")) {
      prefix = prefix.substring(1);
    }
    if (prefix.length() > 0 && prefix.endsWith("/")) {
      prefix = prefix.substring(0, prefix.length() - 1);
    }
    String pre = prefix.length() == 0 ? "" : prefix + "/";
    HashMap<String, Node> kids = new HashMap<String, Node>();
    ZipFile zf = new ZipFile(zip);
    try {
      Enumeration<? extends ZipEntry> en = zf.entries();
      while (en.hasMoreElements()) {
        ZipEntry e = en.nextElement();
        String name = norm(e.getName());
        if (name.length() == 0) {
          continue;
        }
        if (pre.length() > 0 && !name.equals(prefix) && !name.startsWith(pre)) {
          continue;
        }
        String rest = pre.length() == 0 ? name : (name.equals(prefix) ? "" : name.substring(pre.length()));
        if (rest.length() == 0) {
          continue;
        }
        int sl = rest.indexOf('/');
        boolean dir;
        String child;
        if (sl >= 0) {
          child = rest.substring(0, sl);
          dir = true;
        } else {
          child = rest;
          dir = e.isDirectory();
        }
        if (child.length() == 0) {
          continue;
        }
        if (!showHidden && child.charAt(0) == '.') {
          continue;
        }
        Node n = kids.get(child);
        if (n == null) {
          n = new Node();
          n.name = child;
          n.inner = pre + child;
          n.dir = dir;
          n.size = dir ? 0L : e.getSize();
          n.time = e.getTime();
          kids.put(child, n);
        } else if (dir) {
          n.dir = true;
        }
      }
    } finally {
      zf.close();
    }
    List<Node> out = new ArrayList<Node>(kids.values());
    Collections.sort(out, nodeCmp());
    return out;
  }
  static List<Node> search(File zip, String inner, String query, boolean glob, boolean hidden, int max)
      throws IOException {
    ArrayList<Node> out = new ArrayList<Node>();
    searchWalk(zip, inner, query, glob, hidden, max, out);
    return out;
  }
  private static void searchWalk(File zip, String inner, String query, boolean glob, boolean hidden,
      int max, List<Node> out) throws IOException {
    if (out.size() >= max) {
      return;
    }
    List<Node> kids = list(zip, inner, hidden);
    for (int i = 0; i < kids.size(); i++) {
      if (out.size() >= max) {
        return;
      }
      Node n = kids.get(i);
      if (FileOps.matches(n.name, query, glob) || FileOps.matches(n.inner, query, glob)) {
        out.add(n);
      }
      if (n.dir) {
        searchWalk(zip, n.inner, query, glob, hidden, max, out);
      }
    }
  }
  static void remember(File zip, List<Node> nodes) {
    ArrayList<String> drop = new ArrayList<String>();
    String head = zip.getAbsolutePath() + SEP;
    for (String k : META.keySet()) {
      if (k.startsWith(head)) {
        drop.add(k);
      }
    }
    for (int i = 0; i < drop.size(); i++) {
      META.remove(drop.get(i));
    }
    Node root = new Node();
    root.name = zip.getName();
    root.inner = "";
    root.dir = true;
    META.put(root(zip).getAbsolutePath(), root);
    for (int i = 0; i < nodes.size(); i++) {
      Node n = nodes.get(i);
      META.put(child(zip, n.inner).getAbsolutePath(), n);
    }
    if (META.size() > META_MAX) {
      ArrayList<String> keys = new ArrayList<String>(META.keySet());
      int i;
      for (i = 0; i < keys.size() && META.size() > META_MAX / 2; i++) {
        String k = keys.get(i);
        if (!k.startsWith(head) && !k.equals(root(zip).getAbsolutePath())) {
          META.remove(k);
        }
      }
    }
  }
  static int extract(File zip, String[] inners, File dest) throws IOException {
    if (TarOps.tarName(zip.getName())) {
      return TarOps.extract(zip, inners, dest);
    }
    dest.mkdirs();
    String root = dest.getCanonicalPath();
    ZipFile zf = new ZipFile(zip);
    int count = 0;
    try {
      for (int i = 0; i < inners.length; i++) {
        count += extractInner(zf, inners[i], dest, root);
      }
    } finally {
      zf.close();
    }
    return count;
  }
  private static int extractInner(ZipFile zf, String inner, File dest, String root) throws IOException {
    String want = norm(inner);
    int count = 0;
    Enumeration<? extends ZipEntry> en = zf.entries();
    while (en.hasMoreElements()) {
      ZipEntry e = en.nextElement();
      String name = norm(e.getName());
      boolean hit;
      if (want.length() == 0) {
        hit = true;
      } else if (name.equals(want)) {
        hit = true;
      } else {
        hit = name.startsWith(want + "/");
      }
      if (!hit) {
        continue;
      }
      File out = new File(dest, name);
      String canon = out.getCanonicalPath();
      if (!canon.equals(root) && !canon.startsWith(root + File.separator)) {
        continue;
      }
      if (e.isDirectory() || name.endsWith("/")) {
        out.mkdirs();
        continue;
      }
      File parent = out.getParentFile();
      if (parent != null && !parent.exists()) {
        parent.mkdirs();
      }
      InputStream in = zf.getInputStream(e);
      try {
        FileOutputStream os = new FileOutputStream(out);
        try {
          byte[] buf = new byte[8192];
          int n;
          while ((n = in.read(buf)) > 0) {
            os.write(buf, 0, n);
          }
        } finally {
          os.close();
        }
      } finally {
        in.close();
      }
      count++;
    }
    return count;
  }
  static String checkArchive(File archive) {
    StringBuilder report = new StringBuilder();
    report.append("File: ").append(archive == null ? "(null)" : archive.getAbsolutePath()).append('\n');
    if (archive == null || !archive.isFile() || !archive.canRead()) {
      report.append("Result: ERROR - archive is missing or unreadable");
      return report.toString();
    }
    report.append("Size: ").append(FileOps.sizeWithBytes(archive.length())).append('\n');
    if (TarOps.tarName(archive.getName())) {
      try {
        TarCheckResult result = checkTarArchive(archive);
        boolean gz = TarOps.gzipName(archive.getName());
        report.append("Format: TAR").append(gz ? "+GZIP" : "").append('\n');
        report.append("Entries checked: ").append(result.entries).append('\n');
        report.append("Expanded bytes read: ").append(result.bytes).append('\n');
        if (gz) {
          report.append("GZIP stream and CRC: PASS\n");
        }
        report.append("Result: PASS - TAR checksums and record lengths match");
      } catch (OutOfMemoryError e) {
        report.append("Result: ERROR - insufficient free RAM during archive check");
      } catch (Exception e) {
        report.append("Result: ERROR - ").append(shortError(e));
      }
      return report.toString();
    }
    ZipFile zf = null;
    int entries = 0;
    int errors = 0;
    long expanded = 0L;
    try {
      zf = new ZipFile(archive);
      Enumeration<? extends ZipEntry> en = zf.entries();
      byte[] buf = new byte[8192];
      while (en.hasMoreElements()) {
        ZipEntry entry = en.nextElement();
        entries++;
        if (entry.isDirectory()) {
          continue;
        }
        InputStream in = null;
        CRC32 crc = new CRC32();
        long actual = 0L;
        try {
          in = zf.getInputStream(entry);
          int n;
          while ((n = in.read(buf)) != -1) {
            if (n > 0) {
              crc.update(buf, 0, n);
              actual += n;
            }
          }
          if (entry.getSize() >= 0L && actual != entry.getSize()) {
            errors++;
            appendArchiveProblem(report, errors, entry.getName() + ": size mismatch ("
              + actual + " / " + entry.getSize() + ")");
          }
          if (entry.getCrc() >= 0L && crc.getValue() != entry.getCrc()) {
            errors++;
            appendArchiveProblem(report, errors, entry.getName() + ": CRC mismatch");
          }
          expanded += actual;
        } catch (Exception e) {
          errors++;
          appendArchiveProblem(report, errors, entry.getName() + ": " + shortError(e));
        } finally {
          closeQuiet(in);
        }
      }
      report.append("Format: ZIP-compatible\n");
      report.append("Entries checked: ").append(entries).append('\n');
      report.append("Expanded bytes read: ").append(expanded).append('\n');
      report.append("Result: ").append(errors == 0 ? "PASS" : "ERRORS: " + errors);
      if (errors == 0) {
        report.append(" - entry data and CRC values match");
      }
    } catch (OutOfMemoryError e) {
      report.append("Result: ERROR - insufficient free RAM during archive check");
    } catch (Exception e) {
      report.append("Result: ERROR - ").append(shortError(e));
    } finally {
      if (zf != null) {
        try {
          zf.close();
        } catch (Exception ignored) {}
      }
    }
    return report.toString();
  }
  private static final class TarCheckResult {
    final int entries;
    final long bytes;
    TarCheckResult(int entries, long bytes) {
      this.entries = entries;
      this.bytes = bytes;
    }
  }
  private static TarCheckResult checkTarArchive(File archive) throws IOException {
    InputStream raw = new FileInputStream(archive);
    InputStream in = null;
    try {
      in = TarOps.gzipName(archive.getName())
        ? (InputStream) new java.util.zip.GZIPInputStream(raw)
        : (InputStream) raw;
      raw = null;
      byte[] header = new byte[512];
      byte[] buf = new byte[8192];
      int entries = 0;
      long bytes = 0L;
      int zeroBlocks = 0;
      while (true) {
        int got = readTarBlock(in, header);
        if (got == 0) {
          throw new IOException("TAR is missing its end records");
        }
        if (zeroTarBlock(header)) {
          zeroBlocks++;
          if (zeroBlocks >= 2) {
            break;
          }
          continue;
        }
        if (zeroBlocks > 0) {
          throw new IOException("Unexpected data after a TAR end block");
        }
        checkTarChecksum(header);
        long size = tarNumber(header, 124, 12);
        if (size < 0L || size > Long.MAX_VALUE - 511L) {
          throw new IOException("Invalid TAR entry size");
        }
        long padded = (size + 511L) & ~511L;
        skipTarBytes(in, padded, buf);
        if (entries < Integer.MAX_VALUE) {
          entries++;
        }
        if (Long.MAX_VALUE - bytes < size) {
          bytes = Long.MAX_VALUE;
        } else {
          bytes += size;
        }
      }
      drainTarTail(in, buf);
      return new TarCheckResult(entries, bytes);
    } finally {
      closeQuiet(in);
      if (in == null) {
        closeQuiet(raw);
      }
    }
  }
  private static int readTarBlock(InputStream in, byte[] block) throws IOException {
    int off = 0;
    while (off < block.length) {
      int n = in.read(block, off, block.length - off);
      if (n < 0) {
        if (off == 0) {
          return 0;
        }
        throw new IOException("Truncated TAR header");
      }
      if (n > 0) {
        off += n;
      }
    }
    return 1;
  }
  private static boolean zeroTarBlock(byte[] block) {
    for (int i = 0; i < block.length; i++) {
      if (block[i] != 0) {
        return false;
      }
    }
    return true;
  }
  private static void checkTarChecksum(byte[] header) throws IOException {
    long stored = tarNumber(header, 148, 8);
    long unsigned = 0L;
    long signed = 0L;
    for (int i = 0; i < header.length; i++) {
      int value = (i >= 148 && i < 156) ? 32 : header[i] & 255;
      unsigned += value;
      signed += (i >= 148 && i < 156) ? 32 : header[i];
    }
    if (stored != unsigned && stored != signed) {
      throw new IOException("TAR header checksum mismatch");
    }
  }
  private static long tarNumber(byte[] data, int off, int len) throws IOException {
    if (len <= 0 || off < 0 || off + len > data.length) {
      throw new IOException("Invalid TAR number field");
    }
    int first = data[off] & 255;
    if ((first & 128) != 0) {
      if ((first & 64) != 0) {
        throw new IOException("Negative TAR number");
      }
      long value = first & 63;
      for (int i = 1; i < len; i++) {
        int next = data[off + i] & 255;
        if (value > (Long.MAX_VALUE - next) / 256L) {
          throw new IOException("TAR number is too large");
        }
        value = value * 256L + next;
      }
      return value;
    }
    long value = 0L;
    boolean seen = false;
    for (int i = 0; i < len; i++) {
      int ch = data[off + i] & 255;
      if (ch == 0 || ch == 32) {
        if (seen) {
          break;
        }
        continue;
      }
      if (ch < '0' || ch > '7') {
        throw new IOException("Invalid TAR octal number");
      }
      int digit = ch - '0';
      if (value > (Long.MAX_VALUE - digit) / 8L) {
        throw new IOException("TAR number is too large");
      }
      value = value * 8L + digit;
      seen = true;
    }
    return value;
  }
  private static void skipTarBytes(InputStream in, long count, byte[] buf) throws IOException {
    long left = count;
    while (left > 0L) {
      int n = in.read(buf, 0, (int) Math.min(buf.length, left));
      if (n < 0) {
        throw new IOException("Truncated TAR entry data");
      }
      if (n > 0) {
        left -= n;
      }
    }
  }
  private static void drainTarTail(InputStream in, byte[] buf) throws IOException {
    int n;
    while ((n = in.read(buf)) != -1) {
      for (int i = 0; i < n; i++) {
        if (buf[i] != 0) {
          throw new IOException("Unexpected non-zero data after TAR end records");
        }
      }
    }
  }
  private static void appendArchiveProblem(StringBuilder report, int number, String problem) {
    if (number <= 100) {
      report.append("ERROR ").append(number).append(": ").append(problem).append('\n');
    } else if (number == 101) {
      report.append("Further errors omitted\n");
    }
  }
  private static String shortError(Exception e) {
    String text = e.getMessage();
    if (text == null || text.length() == 0) {
      text = e.getClass().getSimpleName();
    }
    return text.length() > 300 ? text.substring(0, 300) : text;
  }
  interface ArchiveOutputFactory {
    FileOutputStream open(File file) throws IOException;
  }
  private static final ArchiveOutputFactory FILE_ARCHIVE_OUTPUT = new ArchiveOutputFactory() {
    @Override
    public FileOutputStream open(File file) throws IOException {
      return new FileOutputStream(file, false);
    }
  };
  private static final class BoundedBuffer extends OutputStream {
    final ByteArrayOutputStream bytes;
    final long max;
    BoundedBuffer(long max) {
      this.max = max;
      this.bytes = new ByteArrayOutputStream((int) Math.min(8192L, max));
    }
    @Override
    public void write(int value) throws IOException {
      check(1);
      bytes.write(value);
    }
    @Override
    public void write(byte[] data, int off, int len) throws IOException {
      check(len);
      bytes.write(data, off, len);
    }
    private void check(int len) throws IOException {
      if (len < 0 || (long) bytes.size() + (long) len > max) {
        throw new IOException("ZIP edit refused: result exceeds the safe RAM buffer");
      }
    }
    byte[] copy() {
      return bytes.toByteArray();
    }
  }
  static int deleteEntries(File zip, String[] inners) throws IOException {
    return deleteEntries(zip, inners, FILE_ARCHIVE_OUTPUT);
  }
  static int deleteEntries(File zip, String[] inners, ArchiveOutputFactory outputFactory) throws IOException {
    if (TarOps.tarName(zip.getName())) {
      return TarOps.deleteEntries(zip, inners);
    }
    return rewriteZip(zip, inners, null, null, null, null, null, null, outputFactory);
  }
  static int renameEntry(File zip, String from, String to) throws IOException {
    if (TarOps.tarName(zip.getName())) {
      return TarOps.renameEntry(zip, from, to);
    }
    String source = norm(from);
    String target = norm(to);
    if (source.length() == 0 || target.length() == 0) {
      throw new IOException("Invalid ZIP entry name");
    }
    return rewriteZip(zip, null, source, target, null, null, null, null, FILE_ARCHIVE_OUTPUT);
  }
  static int replaceEntry(File zip, String inner, File src) throws IOException {
    if (src == null || !src.isFile()) {
      throw new IOException("Replacement source is missing");
    }
    if (TarOps.tarName(zip.getName())) {
      return TarOps.replaceEntry(zip, inner, src);
    }
    String want = norm(inner);
    if (want.length() == 0) {
      throw new IOException("Invalid ZIP entry name");
    }
    return rewriteZip(zip, null, null, null, null, null, want, src, FILE_ARCHIVE_OUTPUT);
  }
  static int addFiles(File zip, File[] srcs, String prefix) throws IOException {
    if (TarOps.tarName(zip.getName())) {
      return TarOps.addFiles(zip, srcs, prefix);
    }
    return rewriteZip(zip, null, null, null, srcs, prefix, null, null, FILE_ARCHIVE_OUTPUT);
  }
  private static int rewriteZip(File zip, String[] drop, String from, String to,
      File[] add, String prefix, String replaceInner, File replaceSrc,
      ArchiveOutputFactory outputFactory) throws IOException {
    long outputLimit = zipEditBufferLimit(zip);
    byte[] original = readArchive(zip);
    BoundedBuffer buffer = new BoundedBuffer(outputLimit);
    ZipInputStream in = null;
    ZipOutputStream out = null;
    int kept = 0;
    boolean replaced = false;
    byte[] buf = new byte[8192];
    try {
      in = new ZipInputStream(new ByteArrayInputStream(original));
      out = new ZipOutputStream(buffer);
      ZipEntry entry;
      while ((entry = in.getNextEntry()) != null) {
        String name = norm(entry.getName());
        if (name.length() == 0 || dropped(name, drop)) {
          drainEntry(in, buf);
          continue;
        }
        if (replaceSrc != null && !entry.isDirectory() && name.equals(replaceInner)) {
          drainEntry(in, buf);
          kept += putFile(out, replaceSrc, entry.getName());
          replaced = true;
          continue;
        }
        String outName = name;
        if (from != null && to != null && (name.equals(from) || name.startsWith(from + "/"))) {
          outName = to + name.substring(from.length());
        }
        if ((entry.isDirectory() || entry.getName().endsWith("/")) && !outName.endsWith("/")) {
          outName += "/";
        }
        ZipEntry next = new ZipEntry(outName);
        if (entry.getTime() >= 0L) {
          next.setTime(entry.getTime());
        }
        out.putNextEntry(next);
        if (entry.isDirectory() || entry.getName().endsWith("/")) {
          drainEntry(in, buf);
        } else {
          int n;
          while ((n = in.read(buf)) != -1) {
            if (n > 0) {
              out.write(buf, 0, n);
            }
          }
          in.closeEntry();
        }
        out.closeEntry();
        kept++;
      }
      if (replaceSrc != null && !replaced) {
        kept += putFile(out, replaceSrc, replaceInner);
      }
      String pre = prefix == null ? "" : norm(prefix);
      if (pre.length() > 0 && !pre.endsWith("/")) {
        pre += "/";
      }
      if (add != null) {
        for (int i = 0; i < add.length; i++) {
          if (add[i] != null && add[i].exists()) {
            kept += putFile(out, add[i], pre + add[i].getName());
          }
        }
      }
      out.close();
      out = null;
    } catch (OutOfMemoryError e) {
      throw new IOException("ZIP edit refused: insufficient free RAM", e);
    } finally {
      closeQuiet(in);
      closeQuiet(out);
    }
    byte[] updated;
    try {
      updated = buffer.copy();
    } catch (OutOfMemoryError e) {
      throw new IOException("ZIP edit refused: insufficient free RAM for validation", e);
    }
    validateZipBytes(updated);
    replaceZipContents(zip, original, updated, outputFactory);
    return kept;
  }
  private static long zipEditBufferLimit(File zip) throws IOException {
    if (zip == null || !zip.isFile() || !zip.canRead() || !zip.canWrite()) {
      throw new IOException("ZIP edit refused: archive is missing or not writable");
    }
    long sourceSize = zip.length();
    if (sourceSize <= 0L || sourceSize > 2147483639L) {
      throw new IOException("ZIP edit refused: archive is too large for a RAM buffer");
    }
    ZipFile check = null;
    try {
      check = new ZipFile(zip);
      check.size();
    } catch (OutOfMemoryError e) {
      throw new IOException("ZIP edit refused: insufficient free RAM to inspect archive", e);
    } finally {
      closeQuiet(check);
    }
    long available = AppSettings.availableHeapBytes();
    long reserve = 8388608L;
    if (available <= sourceSize || available - sourceSize <= reserve + 4096L) {
      throw new IOException("ZIP edit refused: insufficient free RAM for a safe archive buffer");
    }
    long limit = (available - sourceSize - reserve) / 3L;
    if (limit < 4096L) {
      throw new IOException("ZIP edit refused: insufficient free RAM for a safe archive buffer");
    }
    return Math.min(limit, 2147483639L);
  }
  private static byte[] readArchive(File zip) throws IOException {
    long length = zip.length();
    if (length <= 0L || length > 2147483639L) {
      throw new IOException("ZIP edit refused: archive is too large for a RAM buffer");
    }
    byte[] data;
    try {
      data = new byte[(int) length];
    } catch (OutOfMemoryError e) {
      throw new IOException("ZIP edit refused: insufficient free RAM to read archive", e);
    }
    FileInputStream in = new FileInputStream(zip);
    try {
      int off = 0;
      while (off < data.length) {
        int n = in.read(data, off, data.length - off);
        if (n < 0) {
          throw new IOException("Archive changed while it was being read");
        }
        if (n > 0) {
          off += n;
        }
      }
      if (in.read() != -1) {
        throw new IOException("Archive changed while it was being read");
      }
    } finally {
      in.close();
    }
    return data;
  }
  private static void drainEntry(ZipInputStream in, byte[] buf) throws IOException {
    int n;
    while ((n = in.read(buf)) != -1) {
      if (n == 0) {
        continue;
      }
    }
    in.closeEntry();
  }
  private static void validateZipBytes(byte[] data) throws IOException {
    if (data == null || !hasZipEndRecord(data)) {
      throw new IOException("ZIP validation failed: missing end record");
    }
    ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(data));
    try {
      ZipEntry entry;
      byte[] buf = new byte[8192];
      while ((entry = in.getNextEntry()) != null) {
        CRC32 crc = new CRC32();
        long size = 0L;
        int n;
        while ((n = in.read(buf)) != -1) {
          if (n > 0) {
            crc.update(buf, 0, n);
            size += n;
          }
        }
        in.closeEntry();
        if (entry.getSize() >= 0L && size != entry.getSize()) {
          throw new IOException("ZIP validation failed: size mismatch in " + entry.getName());
        }
        if (entry.getCrc() >= 0L && crc.getValue() != entry.getCrc()) {
          throw new IOException("ZIP validation failed: CRC mismatch in " + entry.getName());
        }
      }
    } catch (OutOfMemoryError e) {
      throw new IOException("ZIP validation refused: insufficient free RAM", e);
    } finally {
      closeQuiet(in);
    }
  }
  private static boolean hasZipEndRecord(byte[] data) {
    if (data == null || data.length < 22) {
      return false;
    }
    int start = Math.max(0, data.length - 22 - 65535);
    int i;
    for (i = data.length - 22; i >= start; i--) {
      if ((data[i] & 255) == 0x50 && (data[i + 1] & 255) == 0x4B
          && (data[i + 2] & 255) == 0x05 && (data[i + 3] & 255) == 0x06) {
        int comment = (data[i + 20] & 255) | ((data[i + 21] & 255) << 8);
        if (i + 22 + comment == data.length) {
          return true;
        }
      }
    }
    return false;
  }
  private static void replaceZipContents(File zip, byte[] original, byte[] updated,
      ArchiveOutputFactory outputFactory) throws IOException {
    if (outputFactory == null) {
      throw new IOException("ZIP write refused: output factory is missing");
    }
    FileOutputStream out = null;
    boolean touched = false;
    IOException failure = null;
    try {
      out = outputFactory.open(zip);
      touched = true;
      out.write(updated);
      out.flush();
      out.getFD().sync();
      out.close();
      out = null;
    } catch (IOException e) {
      failure = e;
    } finally {
      closeQuiet(out);
    }
    if (failure != null) {
      if (touched) {
        try {
          restoreArchive(zip, original, outputFactory);
        } catch (IOException restore) {
          throw new IOException("ZIP write failed and original archive could not be restored", restore);
        }
      }
      throw new IOException("ZIP write failed; the original archive was restored", failure);
    }
  }
  private static void restoreArchive(File zip, byte[] original, ArchiveOutputFactory outputFactory)
      throws IOException {
    FileOutputStream out = outputFactory.open(zip);
    try {
      out.write(original);
      out.flush();
      out.getFD().sync();
    } finally {
      out.close();
    }
  }
  private static void closeQuiet(java.io.Closeable closeable) {
    if (closeable == null) {
      return;
    }
    try {
      closeable.close();
    } catch (Exception ignored) {}
  }
  private static int putFile(ZipOutputStream out, File f, String name) throws IOException {
    if (f.isDirectory()) {
      String n = name.endsWith("/") ? name : name + "/";
      out.putNextEntry(new ZipEntry(n));
      out.closeEntry();
      int count = 1;
      File[] kids = f.listFiles();
      if (kids == null) {
        throw new IOException("Cannot list source folder: " + f.getAbsolutePath());
      }
      for (int i = 0; i < kids.length; i++) {
        count += putFile(out, kids[i], n + kids[i].getName());
      }
      return count;
    }
    if (!f.isFile()) {
      return 0;
    }
    out.putNextEntry(new ZipEntry(name));
    FileInputStream in = new FileInputStream(f);
    try {
      byte[] buf = new byte[8192];
      int n;
      while ((n = in.read(buf)) != -1) {
        if (n > 0) {
          out.write(buf, 0, n);
        }
      }
    } finally {
      in.close();
    }
    out.closeEntry();
    return 1;
  }
  private static boolean dropped(String name, String[] drop) {
    if (drop == null) {
      return false;
    }
    for (int i = 0; i < drop.length; i++) {
      String w = norm(drop[i]);
      if (w.length() == 0) {
        continue;
      }
      if (name.equals(w) || name.startsWith(w + "/")) {
        return true;
      }
    }
    return false;
  }
  private static List<Node> tarNames(File tar) throws IOException {
    List<TarOps.Entry> all = TarOps.list(tar);
    List<Node> nodes = new ArrayList<Node>();
    for (int i = 0; i < all.size(); i++) {
      TarOps.Entry e = all.get(i);
      Node n = new Node();
      n.name = e.name;
      n.inner = e.name.endsWith("/") ? e.name.substring(0, e.name.length() - 1) : e.name;
      n.dir = e.dir;
      n.size = e.size;
      n.time = e.time;
      nodes.add(n);
    }
    return nodes;
  }
  private static List<Node> kidsFromNames(List<Node> all, String inner, boolean showHidden) {
    String prefix = inner == null ? "" : inner;
    if (prefix.endsWith("/")) {
      prefix = prefix.substring(0, prefix.length() - 1);
    }
    String pre = prefix.length() == 0 ? "" : prefix + "/";
    HashMap<String, Node> kids = new HashMap<String, Node>();
    for (int i = 0; i < all.size(); i++) {
      String name = all.get(i).inner;
      if (pre.length() > 0 && !name.equals(prefix) && !name.startsWith(pre)) {
        continue;
      }
      String rest = pre.length() == 0 ? name : (name.equals(prefix) ? "" : name.substring(pre.length()));
      if (rest.length() == 0) {
        continue;
      }
      int sl = rest.indexOf('/');
      boolean dir = sl >= 0 || all.get(i).dir;
      String child = sl >= 0 ? rest.substring(0, sl) : rest;
      if (child.length() == 0) {
        continue;
      }
      if (!showHidden && child.charAt(0) == '.') {
        continue;
      }
      Node n = kids.get(child);
      if (n == null) {
        n = new Node();
        n.name = child;
        n.inner = pre + child;
        n.dir = dir;
        n.size = dir ? 0L : all.get(i).size;
        n.time = all.get(i).time;
        kids.put(child, n);
      } else if (dir) {
        n.dir = true;
      }
    }
    List<Node> out = new ArrayList<Node>(kids.values());
    Collections.sort(out, nodeCmp());
    return out;
  }
  private static Comparator<Node> nodeCmp() {
    return new Comparator<Node>() {
      @Override
      public int compare(Node a, Node b) {
        AppSettings s = AppSettings.get();
        return FileOps.cmp(a.name, b.name, a.time, b.time, a.size, b.size, a.dir, b.dir,
          s.sortMode, s.foldersFirst);
      }
    };
  }
  private static String norm(String name) {
    if (name == null) {
      return "";
    }
    String s = name.replace('\\', '/');
    while (s.startsWith("/")) {
      s = s.substring(1);
    }
    if (s.endsWith("/")) {
      s = s.substring(0, s.length() - 1);
    }
    return s;
  }
}
