package com.dlna.FileManager;
import android.app.ActivityManager;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.Drawable;
import android.media.MediaMetadataRetriever;
import android.os.Handler;
import android.os.Looper;
import android.widget.ImageView;
import java.lang.ref.WeakReference;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
final class Thumbs {
  static long availableMemoryBytes(Context c) {
    long now = System.currentTimeMillis();
    synchronized (Thumbs.class) {
      if (ramSampleBytes > 0L && now >= ramSampleAt && now - ramSampleAt < 5000L) {
        return ramSampleBytes;
      }
    }
    long available = 0L;
    try {
      ActivityManager am = c == null ? null
        : (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
      if (am != null) {
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(info);
        available = info.availMem;
      }
    } catch (Exception ignored) {}
    if (available <= 0L) {
      Runtime rt = Runtime.getRuntime();
      long heap = rt.maxMemory() - rt.totalMemory();
      if (heap < 0L) {
        heap = 0L;
      }
      available = rt.freeMemory() + heap;
    }
    synchronized (Thumbs.class) {
      ramSampleAt = now;
      ramSampleBytes = available;
    }
    return available;
  }
  private static int target() {
    int n = 192;
    try {
      n = AppSettings.get().thumbPx();
    } catch (Exception ignored) {}
    if (n < 48) {
      n = 48;
    }
    return n;
  }
  private static final SoftBmp CACHE = new SoftBmp(24, true);
  private static Handler handler;
  private static ThreadPoolExecutor exec;
  private static long generation;
  private static long ramSampleAt;
  private static long ramSampleBytes;
  private static volatile boolean scrolling;
  private Thumbs() {}
  private static synchronized void ensureInit() {
    if (handler == null) {
      handler = new Handler(Looper.getMainLooper());
    }
    if (exec == null || exec.isShutdown()) {
      exec = new ThreadPoolExecutor(1, 1, 20L, TimeUnit.SECONDS,
        new LinkedBlockingQueue<Runnable>(8), new ThreadPoolExecutor.DiscardOldestPolicy());
      exec.allowCoreThreadTimeOut(true);
    }
  }
  static synchronized void clear() {
    generation++;
    scrolling = false;
    CACHE.clear();
    if (exec != null) {
      exec.shutdownNow();
      exec = null;
    }
    if (handler != null) {
      handler.removeCallbacksAndMessages(null);
      handler = null;
    }
  }
  static boolean setScrolling(boolean value) {
    boolean changed = scrolling != value;
    scrolling = value;
    return changed;
  }
  static void setCacheLimit(int count) {
    CACHE.setMax(count);
  }
  private static boolean shouldDefer() {
    if (!scrolling) {
      return false;
    }
    try {
      return AppSettings.get().optDeferThumbsDuringScroll;
    } catch (Exception ignored) {
      return false;
    }
  }
  static void bind(Context c, ImageView iv, String path, int kind) {
    AppSettings settings = AppSettings.get();
    if (settings.optNoThumbs) {
      return;
    }
    CACHE.setMax(settings.thumbCacheCount(availableMemoryBytes(c)));
    final String p = path;
    final int k = kind;
    Bitmap cached = CACHE.get(p);
    if (cached != null) {
      iv.setTag(p);
      iv.setImageBitmap(cached);
      return;
    }
    iv.setTag(p);
    iv.setImageBitmap(Icons.of(k, k == FileGlyph.DIR ? Icons.dirTint() : Icons.tintFor(k)));
    if (scrolling && settings.optDeferThumbsDuringScroll) {
      return;
    }
    if (k != FileGlyph.IMG && k != FileGlyph.VIDEO && k != FileGlyph.APK && k != FileGlyph.AUDIO) {
      return;
    }
    ensureInit();
    final ThreadPoolExecutor pool;
    final Handler h;
    final long gen;
    synchronized (Thumbs.class) {
      pool = exec;
      h = handler;
      gen = generation;
    }
    if (pool == null || h == null) {
      return;
    }
    final WeakReference<ImageView> ref = new WeakReference<ImageView>(iv);
    final WeakReference<Context> cref = new WeakReference<Context>(c);
    try {
      pool.execute(new Runnable() {
        @Override
        public void run() {
          Context ctx = cref.get();
          ImageView target = ref.get();
          if (ctx == null || target == null || !p.equals(target.getTag()) || shouldDefer()) {
            return;
          }
          final Bitmap d = decode(ctx, p, k);
          if (d == null) {
            return;
          }
          target = ref.get();
          if (target == null || !p.equals(target.getTag()) || shouldDefer()) {
            if (!d.isRecycled()) {
              d.recycle();
            }
            return;
          }
          synchronized (Thumbs.class) {
            if (gen != generation || exec != pool || handler != h) {
              if (!d.isRecycled()) {
                d.recycle();
              }
              return;
            }
            CACHE.put(p, d);
          }
          h.post(new Runnable() {
            @Override
            public void run() {
              synchronized (Thumbs.class) {
                if (gen != generation || exec != pool || handler != h || shouldDefer()) {
                  return;
                }
                ImageView v = ref.get();
                if (v != null && p.equals(v.getTag())) {
                  v.setImageBitmap(d);
                }
              }
            }
          });
        }
      });
    } catch (Exception ignored) {}
  }
  private static Bitmap decode(Context c, String path, int kind) {
    Bitmap raw = null;
    if (kind == FileGlyph.APK) {
      raw = apkIcon(c, path);
      if (raw == null) {
        return null;
      }
    } else if (kind == FileGlyph.IMG) {
      String low = path.toLowerCase(java.util.Locale.US);
      if (low.endsWith(".svg")) {
        try {
          String svg = SvgDraw.readSource(new java.io.File(path));
          return svg == null ? null : SvgDraw.render(svg, target());
        } catch (Exception e) {
          return null;
        }
      }
      BitmapFactory.Options bounds = new BitmapFactory.Options();
      bounds.inJustDecodeBounds = true;
      decodePath(path, bounds);
      if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
        return null;
      }
      int cap = target() * 2;
      try {
        if (AppSettings.get().imgCompress) {
          cap = Math.max(48, target());
        }
      } catch (Exception ignored) {}
      int sample = FileOps.sampleSize(bounds.outWidth, bounds.outHeight, cap);
      BitmapFactory.Options o = new BitmapFactory.Options();
      o.inSampleSize = sample;
      o.inPreferredConfig = Bitmap.Config.RGB_565;
      try {
        raw = decodePath(path, o);
      } catch (OutOfMemoryError e) {
        return null;
      }
    } else if (kind == FileGlyph.AUDIO) {
      raw = audioArtwork(path);
      if (raw == null) {
        return null;
      }
    } else {
      MediaMetadataRetriever mmr = new MediaMetadataRetriever();
      java.io.FileInputStream fis = null;
      try {
        fis = new java.io.FileInputStream(path);
        mmr.setDataSource(fis.getFD());
        raw = mmr.getFrameAtTime(0);
      } catch (Exception e) {
        try {
          mmr.setDataSource(path);
          raw = mmr.getFrameAtTime(0);
        } catch (Exception e2) {
          return null;
        }
      } finally {
        if (fis != null) {
          try {
            fis.close();
          } catch (Exception ignored) {}
        }
        try {
          mmr.release();
        } catch (Exception ignored) {}
      }
    }
    if (raw == null) {
      return null;
    }
    int w = raw.getWidth();
    int h = raw.getHeight();
    int limit = target();
    if (w > limit || h > limit) {
      float s = limit / (float) Math.max(w, h);
      Bitmap scaled = null;
      try {
        scaled = Bitmap.createScaledBitmap(raw, Math.max(1, Math.round(w * s)),
          Math.max(1, Math.round(h * s)), true);
        return scaled;
      } catch (OutOfMemoryError e) {
        return null;
      } catch (Exception e) {
        return null;
      } finally {
        if (scaled != raw && !raw.isRecycled()) {
          raw.recycle();
        }
      }
    }
    return raw;
  }
  private static Bitmap audioArtwork(String path) {
    MediaMetadataRetriever mmr = new MediaMetadataRetriever();
    java.io.FileInputStream fis = null;
    byte[] art = null;
    try {
      fis = new java.io.FileInputStream(path);
      mmr.setDataSource(fis.getFD());
      art = mmr.getEmbeddedPicture();
    } catch (Exception e) {
      try {
        mmr.setDataSource(path);
        art = mmr.getEmbeddedPicture();
      } catch (Exception ignored) {
        return null;
      }
    } finally {
      if (fis != null) {
        try {
          fis.close();
        } catch (Exception ignored) {}
      }
      try {
        mmr.release();
      } catch (Exception ignored) {}
    }
    if (art == null || art.length == 0 || art.length > 8388608) {
      return null;
    }
    BitmapFactory.Options bounds = new BitmapFactory.Options();
    bounds.inJustDecodeBounds = true;
    BitmapFactory.decodeByteArray(art, 0, art.length, bounds);
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
      return null;
    }
    BitmapFactory.Options options = new BitmapFactory.Options();
    options.inSampleSize = FileOps.sampleSize(bounds.outWidth, bounds.outHeight, target() * 2);
    options.inPreferredConfig = Bitmap.Config.RGB_565;
    try {
      return BitmapFactory.decodeByteArray(art, 0, art.length, options);
    } catch (OutOfMemoryError e) {
      return null;
    }
  }
  private static Bitmap decodePath(String path, BitmapFactory.Options o) {
    java.io.FileInputStream in = null;
    try {
      in = new java.io.FileInputStream(path);
      return BitmapFactory.decodeStream(in, null, o);
    } catch (Exception e) {
      return BitmapFactory.decodeFile(path, o);
    } finally {
      if (in != null) {
        try {
          in.close();
        } catch (Exception ignored) {}
      }
    }
  }
  private static Bitmap apkIcon(Context c, String path) {
    try {
      PackageManager pm = c.getPackageManager();
      PackageInfo pi = pm.getPackageArchiveInfo(path, 0);
      if (pi == null || pi.applicationInfo == null) {
        return null;
      }
      pi.applicationInfo.sourceDir = path;
      pi.applicationInfo.publicSourceDir = path;
      Drawable d = pi.applicationInfo.loadIcon(pm);
      return PkgIcons.toBitmap(d, target());
    } catch (Throwable t) {
      return null;
    }
  }
}
