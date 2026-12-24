package com.dlna.FileManager;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
public final class InstallProvider extends ContentProvider {
  static final String AUTH = "com.dlna.FileManager.file";
  static Uri uriFor(File f) {
    String path = f.getAbsolutePath();
    Uri.Builder b = new Uri.Builder();
    b.scheme("content");
    b.authority(AUTH);
    if (path.startsWith("/")) {
      path = path.substring(1);
    }
    String[] parts = path.split("/", -1);
    for (int i = 0; i < parts.length; i++) {
      b.appendPath(parts[i]);
    }
    return b.build();
  }
  static Uri ramUri(String key, String name) {
    return new Uri.Builder().scheme("content").authority(AUTH).appendPath("ram")
      .appendPath(key).appendPath(name).build();
  }
  private static boolean isRamUri(Uri uri) {
    java.util.List<String> parts = uri == null ? null : uri.getPathSegments();
    return parts != null && parts.size() >= 3 && "ram".equals(parts.get(0));
  }
  private static String ramKey(Uri uri) {
    java.util.List<String> parts = uri.getPathSegments();
    return parts.size() >= 3 ? parts.get(1) : "";
  }
  private static String ramName(Uri uri) {
    java.util.List<String> parts = uri.getPathSegments();
    return parts.size() >= 3 ? parts.get(2) : "shared-file";
  }
  @Override
  public boolean onCreate() {
    return true;
  }
  private static File fileFor(Uri uri) {
    if (uri == null) {
      return new File("");
    }
    String p = uri.getPath();
    if (p == null || p.length() == 0) {
      p = uri.getEncodedPath();
      if (p != null) {
        p = Uri.decode(p);
      }
    }
    if (p == null || p.length() == 0) {
      return new File("");
    }
    if (!p.startsWith("/")) {
      p = "/" + p;
    }
    return new File(p);
  }
  private boolean allowed(File f) {
    android.content.Context c = getContext();
    if (c == null || f == null) {
      return false;
    }
    if (FileOps.under(f, c.getCacheDir()) || FileOps.under(f, c.getFilesDir())) {
      return true;
    }
    java.io.File ext = c.getExternalCacheDir();
    return ext != null && FileOps.under(f, ext);
  }
  @Override
  public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
    if (isRamUri(uri)) {
      final byte[] bytes = ZipBrowse.getRam(ramKey(uri));
      if (bytes == null) {
        throw new FileNotFoundException("RAM entry expired");
      }
      try {
        final ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
        final ParcelFileDescriptor output = pipe[1];
        Thread writer = new Thread(new Runnable() {
          @Override
          public void run() {
            ParcelFileDescriptor.AutoCloseOutputStream out = null;
            try {
              out = new ParcelFileDescriptor.AutoCloseOutputStream(output);
              out.write(bytes);
              out.flush();
            } catch (IOException ignored) {
            } finally {
              if (out != null) {
                try {
                  out.close();
                } catch (IOException ignored) {}
              } else {
                try {
                  output.close();
                } catch (IOException ignored) {}
              }
            }
          }
        }, "fm-ram-share");
        writer.setDaemon(true);
        writer.start();
        return pipe[0];
      } catch (IOException e) {
        throw new FileNotFoundException("Cannot open RAM entry");
      }
    }
    File f = fileFor(uri);
    if (!f.isFile() || !allowed(f)) {
      throw new FileNotFoundException(f.getAbsolutePath());
    }
    return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
  }
  @Override
  public Cursor query(Uri uri, String[] proj, String sel, String[] args, String sort) {
    String[] cols = proj != null && proj.length > 0
      ? proj
      : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE, "_data"};
    MatrixCursor c = new MatrixCursor(cols);
    String name;
    String path;
    long size;
    if (isRamUri(uri)) {
      byte[] bytes = ZipBrowse.getRam(ramKey(uri));
      if (bytes == null) {
        return c;
      }
      name = ramName(uri);
      path = null;
      size = bytes.length;
    } else {
      File f = fileFor(uri);
      if (!allowed(f)) {
        return c;
      }
      name = f.getName();
      path = f.getAbsolutePath();
      size = f.length();
    }
    Object[] row = new Object[cols.length];
    for (int i = 0; i < cols.length; i++) {
      String col = cols[i];
      if (OpenableColumns.DISPLAY_NAME.equals(col)) {
        row[i] = name;
      } else if (OpenableColumns.SIZE.equals(col)) {
        row[i] = Long.valueOf(size);
      } else if ("_data".equals(col)) {
        row[i] = path;
      } else if ("mime_type".equals(col)) {
        row[i] = FileOps.mime(name);
      } else {
        row[i] = null;
      }
    }
    c.addRow(row);
    return c;
  }
  @Override
  public String getType(Uri uri) {
    return FileOps.mime(isRamUri(uri) ? ramName(uri) : fileFor(uri).getName());
  }
  @Override
  public Uri insert(Uri uri, ContentValues v) {
    return null;
  }
  @Override
  public int delete(Uri uri, String s, String[] a) {
    return 0;
  }
  @Override
  public int update(Uri uri, ContentValues v, String s, String[] a) {
    return 0;
  }
}
