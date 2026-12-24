package com.dlna.FileManager;
final class BatchRename {
  static final int REPLACE = 0;
  static final int FIND_REPLACE = 1;
  static final int PREFIX = 2;
  static final int SUFFIX = 3;
  static final int EXTENSION = 4;
  private BatchRename() {}
  static String name(int mode, String old, String a, String b, int total, int seq,
      boolean deleteSymbols, int deleteCount) {
    if (old == null) {
      return null;
    }
    String first = a == null ? "" : a;
    String second = b == null ? "" : b;
    Parts parts = split(old);
    if (mode == REPLACE) {
      if (total <= 1) {
        return first;
      }
      return first + "-" + (seq + 1) + parts.extension;
    }
    if (mode == FIND_REPLACE) {
      return first.length() == 0 ? old : old.replace(first, second);
    }
    if (mode == PREFIX) {
      if (deleteSymbols) {
        return deleteCount > 0 && deleteCount <= parts.stem.codePointCount(0, parts.stem.length())
          ? parts.stem.substring(parts.stem.offsetByCodePoints(0, deleteCount)) + parts.extension : null;
      }
      return first + old;
    }
    if (mode == SUFFIX) {
      if (deleteSymbols) {
        return deleteCount > 0 && deleteCount <= parts.stem.codePointCount(0, parts.stem.length())
          ? parts.stem.substring(0, parts.stem.offsetByCodePoints(parts.stem.length(), -deleteCount))
            + parts.extension : null;
      }
      return parts.stem + first + parts.extension;
    }
    if (mode == EXTENSION) {
      String ext = first;
      while (ext.startsWith(".")) {
        ext = ext.substring(1);
      }
      return parts.stem + (ext.length() == 0 ? "" : "." + ext);
    }
    return null;
  }
  static boolean validName(String name) {
    if (name == null || name.length() == 0 || ".".equals(name) || "..".equals(name)
        || name.indexOf('/') >= 0 || name.indexOf('\0') >= 0) {
      return false;
    }
    try {
      return name.getBytes("UTF-8").length <= 255;
    } catch (Exception e) {
      return false;
    }
  }
  static int stemLength(String name) {
    String stem = split(name).stem;
    return stem.codePointCount(0, stem.length());
  }
  private static Parts split(String name) {
    int dot = name.lastIndexOf('.');
    if (dot > 0) {
      return new Parts(name.substring(0, dot), name.substring(dot));
    }
    return new Parts(name, "");
  }
  private static final class Parts {
    final String stem;
    final String extension;
    Parts(String stem, String extension) {
      this.stem = stem;
      this.extension = extension;
    }
  }
}
