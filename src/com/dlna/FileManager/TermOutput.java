package com.dlna.FileManager;
final class TermOutput {
  static final int LIMIT = 65536;
  private static final StringBuilder OUTPUT = new StringBuilder();
  private TermOutput() {}
  static synchronized String text() {
    return OUTPUT.toString();
  }
  static synchronized int length() {
    return OUTPUT.length();
  }
  static synchronized void clear() {
    OUTPUT.setLength(0);
    OUTPUT.trimToSize();
  }
  static synchronized void append(String text) {
    if (text == null || text.length() == 0) {
      return;
    }
    if (text.length() >= LIMIT) {
      OUTPUT.setLength(0);
      OUTPUT.append(text, text.length() - LIMIT, text.length());
      OUTPUT.trimToSize();
      return;
    }
    OUTPUT.append(text);
    if (OUTPUT.length() > LIMIT) {
      int drop = OUTPUT.length() - LIMIT;
      int line = OUTPUT.indexOf("\n", drop);
      if (line >= drop && line < drop + 1024) {
        drop = line + 1;
      }
      OUTPUT.delete(0, drop);
      OUTPUT.trimToSize();
    }
  }
}
