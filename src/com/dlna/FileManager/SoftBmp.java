package com.dlna.FileManager;
import android.graphics.Bitmap;
import java.lang.ref.WeakReference;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
final class SoftBmp {
  private final LinkedHashMap<String, Object> map;
  private final boolean strong;
  private int max;
  SoftBmp(int capacity) {
    this(capacity, false);
  }
  SoftBmp(int capacity, boolean strong) {
    max = Math.max(1, capacity);
    this.strong = strong;
    map = new LinkedHashMap<String, Object>(max, 0.75f, true);
  }
  synchronized Bitmap get(String key) {
    Object value = map.get(key);
    if (value == null) {
      return null;
    }
    Bitmap b = strong ? (Bitmap) value : (Bitmap) ((WeakReference<?>) value).get();
    if (b == null || b.isRecycled()) {
      map.remove(key);
      return null;
    }
    return b;
  }
  synchronized void put(String key, Bitmap b) {
    if (key == null || b == null || b.isRecycled()) {
      return;
    }
    map.put(key, strong ? b : new WeakReference<Bitmap>(b));
    trim();
  }
  synchronized void setMax(int capacity) {
    max = Math.max(1, capacity);
    trim();
  }
  synchronized int size() {
    return map.size();
  }
  private void trim() {
    while (map.size() > max) {
      Iterator<Map.Entry<String, Object>> it = map.entrySet().iterator();
      if (!it.hasNext()) {
        return;
      }
      it.next();
      it.remove();
    }
  }
  synchronized void clear() {
    map.clear();
  }
}
