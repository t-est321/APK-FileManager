package com.dlna.FileManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
final class SvgDraw {
  static final long MAX_SOURCE_BYTES = 2097152L;
  private static final class Grad {
    float x1;
    float y1;
    float x2 = 1f;
    float y2;
    boolean objectBoundingBox = true;
    final ArrayList<Integer> colors = new ArrayList<Integer>();
    final ArrayList<Float> positions = new ArrayList<Float>();
  }
  private static final class Style {
    String fill = "#000000";
    String stroke;
    float opacity = 1f;
    float fillOpacity = 1f;
    float strokeOpacity = 1f;
    float strokeWidth = 1f;
    Style() {}
    Style(Style src) {
      fill = src.fill;
      stroke = src.stroke;
      opacity = src.opacity;
      fillOpacity = src.fillOpacity;
      strokeOpacity = src.strokeOpacity;
      strokeWidth = src.strokeWidth;
    }
  }
  private SvgDraw() {}
  static String readSource(File file) throws IOException {
    if (file == null || !file.isFile() || file.length() > MAX_SOURCE_BYTES) {
      return null;
    }
    String source = FileOps.readStringLimit(file, MAX_SOURCE_BYTES + 1L);
    if (source.getBytes("UTF-8").length > MAX_SOURCE_BYTES || file.length() > MAX_SOURCE_BYTES) {
      return null;
    }
    return source;
  }
  static Bitmap render(String svg, int size) {
    return renderBox(svg, size, size, 0);
  }
  static Bitmap renderFit(String svg, int maxDim) {
    if (svg == null || svg.length() == 0 || svg.length() > MAX_SOURCE_BYTES || maxDim <= 0) {
      return null;
    }
    int cap = 1280;
    int bg = 0xFFFFFFFF;
    try {
      AppSettings st = AppSettings.get();
      cap = st.svgRes();
      bg = st.svgBg();
    } catch (Exception ignored) {}
    if (cap < 64) {
      cap = 64;
    }
    maxDim = Math.min(maxDim, cap);
    float[] vb = viewBox(svg);
    float aw = vb[2] > 0f ? vb[2] : 24f;
    float ah = vb[3] > 0f ? vb[3] : 24f;
    int w;
    int h;
    if (aw >= ah) {
      w = maxDim;
      h = Math.max(1, Math.round(maxDim * ah / aw));
    } else {
      h = maxDim;
      w = Math.max(1, Math.round(maxDim * aw / ah));
    }
    return renderBox(svg, w, h, bg);
  }
  private static Bitmap renderBox(String svg, int w, int h, int bg) {
    if (svg == null || svg.length() == 0 || svg.length() > MAX_SOURCE_BYTES
        || w <= 0 || h <= 0 || w > 2048 || h > 2048 || (long) w * h > 4194304L) {
      return null;
    }
    Bitmap b = null;
    boolean keep = false;
    try {
      float[] vb = viewBox(svg);
      if (vb[2] <= 0f || vb[3] <= 0f) {
        return null;
      }
      boolean gradsOn = true;
      boolean rgb565 = false;
      try {
        AppSettings st = AppSettings.get();
        gradsOn = st.svgGrads;
        rgb565 = st.svgRgb565 && Color.alpha(bg) == 255;
      } catch (Exception ignored) {}
      HashMap<String, Grad> grads = gradsOn ? parseGrads(svg, vb) : new HashMap<String, Grad>();
      b = Bitmap.createBitmap(w, h, rgb565 ? Bitmap.Config.RGB_565 : Bitmap.Config.ARGB_8888);
      Canvas c = new Canvas(b);
      if (bg != 0) {
        c.drawColor(bg);
      }
      float sx = w / vb[2];
      float sy = h / vb[3];
      String aspect = attr(svgHead(svg), "preserveAspectRatio");
      String[] aspectParts = aspect == null ? new String[0]
        : aspect.trim().toLowerCase(Locale.US).split("\\s+");
      int alignAt = aspectParts.length > 0 && "defer".equals(aspectParts[0]) ? 1 : 0;
      String align = alignAt < aspectParts.length ? aspectParts[alignAt] : "xmidymid";
      if ("none".equals(align)) {
        c.translate(-vb[0] * sx, -vb[1] * sy);
        c.scale(sx, sy);
      } else {
        boolean slice = alignAt + 1 < aspectParts.length
          && "slice".equals(aspectParts[alignAt + 1]);
        float scale = slice ? Math.max(sx, sy) : Math.min(sx, sy);
        float extraX = w - vb[2] * scale;
        float extraY = h - vb[3] * scale;
        float ax = align.indexOf("xmin") >= 0 ? 0f : (align.indexOf("xmax") >= 0 ? 1f : 0.5f);
        float ay = align.indexOf("ymin") >= 0 ? 0f : (align.indexOf("ymax") >= 0 ? 1f : 0.5f);
        c.translate(extraX * ax - vb[0] * scale, extraY * ay - vb[1] * scale);
        c.scale(scale, scale);
      }
      if (!paintTree(c, svg, grads)) {
        return null;
      }
      keep = true;
      return b;
    } catch (Throwable t) {
      return null;
    } finally {
      if (!keep && b != null && !b.isRecycled()) {
        try {
          b.recycle();
        } catch (Throwable ignored) {}
      }
    }
  }
  private static String svgHead(String svg) {
    int from = 0;
    while (true) {
      int svgAt = indexOfFromIgnore(svg, "<svg", from);
      if (svgAt < 0) {
        return null;
      }
      int nameEnd = svgAt + 4;
      if (nameEnd < svg.length()) {
        char next = svg.charAt(nameEnd);
        if (next > ' ' && next != '/' && next != '>') {
          from = nameEnd;
          continue;
        }
      }
      if (svg.lastIndexOf("<!--", svgAt) > svg.lastIndexOf("--" + ">", svgAt)) {
        from = nameEnd;
        continue;
      }
      int end = tagEnd(svg, svgAt);
      return end <= svgAt ? null : svg.substring(svgAt, end);
    }
  }
  private static int tagEnd(String source, int start) {
    char quote = 0;
    for (int i = start + 1; i < source.length(); i++) {
      char ch = source.charAt(i);
      if (quote != 0) {
        if (ch == quote) {
          quote = 0;
        }
      } else if (ch == '\'' || ch == '"') {
        quote = ch;
      } else if (ch == '>') {
        return i;
      }
    }
    return -1;
  }
  private static float[] viewBox(String svg) {
    float[] vb = {0f, 0f, 24f, 24f};
    String head = svgHead(svg);
    if (head == null) {
      return vb;
    }
    String value = quotedAttr(head, "viewBox");
    if (value != null) {
      float[] n = readNums(value, 4);
      if (finite(n[0]) && finite(n[1]) && finite(n[2]) && finite(n[3])
          && n[2] > 0f && n[3] > 0f) {
        return n;
      }
    }
    float tw = attrFloat(head, "width", 0f);
    float th = attrFloat(head, "height", 0f);
    if (finite(tw) && finite(th) && tw > 0f && th > 0f) {
      vb[2] = tw;
      vb[3] = th;
    }
    return vb;
  }
  private static boolean finite(float value) {
    return !Float.isNaN(value) && !Float.isInfinite(value);
  }
  private static boolean finite(double value) {
    return !Double.isNaN(value) && !Double.isInfinite(value);
  }
  private static boolean paintTree(Canvas c, String svg, HashMap<String, Grad> grads) {
    boolean drew = false;
    int i = 0;
    int n = svg.length();
    ArrayList<String> saveNames = new ArrayList<String>();
    ArrayList<Style> styles = new ArrayList<Style>();
    styles.add(new Style());
    while (i < n) {
      int lt = svg.indexOf('<', i);
      if (lt < 0) {
        break;
      }
      if (lt + 3 < n && svg.charAt(lt + 1) == '!' && svg.charAt(lt + 2) == '-'
          && svg.charAt(lt + 3) == '-') {
        int endc = svg.indexOf("--" + ">", lt + 4);
        i = endc < 0 ? n : endc + 3;
        continue;
      }
      int gt = tagEnd(svg, lt);
      if (gt < 0) {
        break;
      }
      String tag = svg.substring(lt, gt);
      String name = tagName(tag);
      i = gt + 1;
      if (name.length() == 0) {
        continue;
      }
      if (name.charAt(0) == '/') {
        String close = name.substring(1);
        for (int at = saveNames.size() - 1; at >= 0; at--) {
          if (close.equals(saveNames.get(at))) {
            while (saveNames.size() > at) {
              c.restore();
              saveNames.remove(saveNames.size() - 1);
              styles.remove(styles.size() - 1);
            }
            break;
          }
        }
        continue;
      }
      if (name.charAt(0) == '?' || name.charAt(0) == '!') {
        continue;
      }
      if ("defs".equals(name) || "clippath".equals(name) || "mask".equals(name)
          || "symbol".equals(name) || "style".equals(name) || "title".equals(name)
          || "desc".equals(name) || "lineargradient".equals(name) || "radialgradient".equals(name)
          || "metadata".equals(name)) {
        if (selfClosing(tag)) {
          continue;
        }
        String close = "</" + name;
        int cl = indexOfFromIgnore(svg, close, i);
        int closeEnd = cl < 0 ? -1 : tagEnd(svg, cl);
        int ni = closeEnd < 0 ? n : closeEnd + 1;
        i = ni <= i ? n : ni;
        continue;
      }
      boolean group = "g".equals(name) || "svg".equals(name);
      boolean self = selfClosing(tag);
      String tr = attr(tag, "transform");
      if (group || (tr != null && tr.length() > 0)) {
        c.save();
        if (tr != null && tr.length() > 0) {
          applyTransform(c, tr);
        }
        if (group) {
          Style parent = styles.get(styles.size() - 1);
          Style next = styleFor(parent, tag);
          if (self) {
            c.restore();
          } else {
            saveNames.add(name);
            styles.add(next);
          }
          continue;
        }
      }
      Path path = shapePath(name, tag);
      if (path != null) {
        String rule = attr(tag, "fill-rule");
        if ("evenodd".equalsIgnoreCase(rule)) {
          path.setFillType(Path.FillType.EVEN_ODD);
        }
        Style current = styleFor(styles.get(styles.size() - 1), tag);
        if (paintPath(c, path, grads, current)) {
          drew = true;
        }
      }
      if (!group && tr != null && tr.length() > 0) {
        c.restore();
      }
    }
    while (!saveNames.isEmpty()) {
      c.restore();
      saveNames.remove(saveNames.size() - 1);
      styles.remove(styles.size() - 1);
    }
    return drew;
  }
  private static boolean selfClosing(String tag) {
    int i = tag.length() - 1;
    while (i >= 0 && tag.charAt(i) <= ' ') {
      i--;
    }
    return i >= 0 && tag.charAt(i) == '/';
  }
  private static Style styleFor(Style parent, String tag) {
    Style s = new Style(parent);
    String v = attr(tag, "fill");
    if (v != null && !"inherit".equalsIgnoreCase(v)) {
      s.fill = v;
    }
    v = attr(tag, "stroke");
    if (v != null && !"inherit".equalsIgnoreCase(v)) {
      s.stroke = v;
    }
    s.opacity *= clamp01(attrFloat(tag, "opacity", 1f));
    v = attr(tag, "fill-opacity");
    if (v != null && !"inherit".equalsIgnoreCase(v)) {
      s.fillOpacity = clamp01(attrFloat(tag, "fill-opacity", 1f));
    }
    v = attr(tag, "stroke-opacity");
    if (v != null && !"inherit".equalsIgnoreCase(v)) {
      s.strokeOpacity = clamp01(attrFloat(tag, "stroke-opacity", 1f));
    }
    float width = attrFloat(tag, "stroke-width", s.strokeWidth);
    if (width >= 0f && finite(width)) {
      s.strokeWidth = width;
    }
    return s;
  }
  private static float clamp01(float value) {
    if (!finite(value) || value <= 0f) {
      return 0f;
    }
    return value >= 1f ? 1f : value;
  }
  private static Path shapePath(String name, String tag) {
    if ("path".equals(name)) {
      String d = attr(tag, "d");
      return d == null ? null : parsePath(d);
    }
    if ("rect".equals(name)) {
      float x = attrFloat(tag, "x", 0f);
      float y = attrFloat(tag, "y", 0f);
      float w = attrFloat(tag, "width", 0f);
      float h = attrFloat(tag, "height", 0f);
      if (w <= 0f || h <= 0f) {
        return null;
      }
      float rx = attrFloat(tag, "rx", -1f);
      float ry = attrFloat(tag, "ry", -1f);
      if (rx < 0f && ry < 0f) {
        rx = 0f;
        ry = 0f;
      } else if (rx < 0f) {
        rx = ry;
      } else if (ry < 0f) {
        ry = rx;
      }
      if (!finite(rx) || rx < 0f) {
        rx = 0f;
      }
      if (!finite(ry) || ry < 0f) {
        ry = 0f;
      }
      rx = Math.min(rx, w / 2f);
      ry = Math.min(ry, h / 2f);
      Path p = new Path();
      if (rx > 0f || ry > 0f) {
        if (android.os.Build.VERSION.SDK_INT >= 21) {
          p.addRoundRect(new RectF(x, y, x + w, y + h), rx, ry, Path.Direction.CW);
        } else {
          p.addRect(x, y, x + w, y + h, Path.Direction.CW);
        }
      } else {
        p.addRect(x, y, x + w, y + h, Path.Direction.CW);
      }
      return p;
    }
    if ("circle".equals(name)) {
      float cx = attrFloat(tag, "cx", 0f);
      float cy = attrFloat(tag, "cy", 0f);
      float r = attrFloat(tag, "r", 0f);
      if (r <= 0f) {
        return null;
      }
      Path p = new Path();
      p.addCircle(cx, cy, r, Path.Direction.CW);
      return p;
    }
    if ("ellipse".equals(name)) {
      float cx = attrFloat(tag, "cx", 0f);
      float cy = attrFloat(tag, "cy", 0f);
      float rx = attrFloat(tag, "rx", 0f);
      float ry = attrFloat(tag, "ry", 0f);
      if (rx <= 0f || ry <= 0f) {
        return null;
      }
      Path p = new Path();
      p.addOval(new RectF(cx - rx, cy - ry, cx + rx, cy + ry), Path.Direction.CW);
      return p;
    }
    if ("line".equals(name)) {
      Path p = new Path();
      p.moveTo(attrFloat(tag, "x1", 0f), attrFloat(tag, "y1", 0f));
      p.lineTo(attrFloat(tag, "x2", 0f), attrFloat(tag, "y2", 0f));
      return p;
    }
    if ("polyline".equals(name) || "polygon".equals(name)) {
      String pts = attr(tag, "points");
      if (pts == null || pts.length() == 0) {
        return null;
      }
      Path p = new Path();
      boolean first = true;
      int k = 0;
      while (k < pts.length()) {
        float[] a = readOne(pts, k);
        if (!numberReady(a, k)) {
          break;
        }
        float[] b = readOne(pts, (int) a[1]);
        if (!numberReady(b, (int) a[1])) {
          break;
        }
        if (first) {
          p.moveTo(a[0], b[0]);
          first = false;
        } else {
          p.lineTo(a[0], b[0]);
        }
        k = (int) b[1];
      }
      if (first) {
        return null;
      }
      if ("polygon".equals(name)) {
        p.close();
      }
      return p;
    }
    return null;
  }
  private static boolean paintPath(Canvas c, Path path, HashMap<String, Grad> grads, Style style) {
    boolean drew = false;
    float fillOp = clamp01(style.opacity * style.fillOpacity);
    String fillV = style.fill;
    if (fillV == null || fillV.length() == 0) {
      fillV = "#000000";
    }
    Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    fill.setStyle(Paint.Style.FILL);
    if (!"none".equalsIgnoreCase(fillV)) {
      Grad g = urlGrad(fillV, grads);
      if (g != null) {
        fill.setShader(gradientShader(g, path, fillOp));
        fill.setColor(0xFFFFFFFF);
      } else {
        fill.setColor(withAlpha(colorOf(fillV, 0xFF000000), fillOp));
      }
      c.drawPath(path, fill);
      drew = true;
    }
    String strokeV = style.stroke;
    if (strokeV != null && !"none".equalsIgnoreCase(strokeV) && style.strokeWidth > 0f) {
      Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
      stroke.setStyle(Paint.Style.STROKE);
      stroke.setStrokeCap(Paint.Cap.ROUND);
      stroke.setStrokeJoin(Paint.Join.ROUND);
      stroke.setStrokeWidth(style.strokeWidth);
      float strokeOp = clamp01(style.opacity * style.strokeOpacity);
      stroke.setColor(withAlpha(colorOf(strokeV, 0xFF000000), strokeOp));
      c.drawPath(path, stroke);
      drew = true;
    }
    return drew;
  }
  private static LinearGradient gradientShader(Grad grad, Path path, float opacity) {
    ArrayList<Integer> colors = new ArrayList<Integer>();
    ArrayList<Float> positions = new ArrayList<Float>();
    if (grad.colors.size() == 0) {
      colors.add(Integer.valueOf(0));
      colors.add(Integer.valueOf(0));
      positions.add(Float.valueOf(0f));
      positions.add(Float.valueOf(1f));
    } else if (grad.colors.size() == 1) {
      int color = withAlpha(grad.colors.get(0).intValue(), opacity);
      colors.add(Integer.valueOf(color));
      colors.add(Integer.valueOf(color));
      positions.add(Float.valueOf(0f));
      positions.add(Float.valueOf(1f));
    } else {
      int firstColor = withAlpha(grad.colors.get(0).intValue(), opacity);
      float firstPosition = grad.positions.get(0).floatValue();
      if (firstPosition > 0f) {
        colors.add(Integer.valueOf(firstColor));
        positions.add(Float.valueOf(0f));
      }
      for (int i = 0; i < grad.colors.size(); i++) {
        colors.add(Integer.valueOf(withAlpha(grad.colors.get(i).intValue(), opacity)));
        positions.add(grad.positions.get(i));
      }
      int last = grad.colors.size() - 1;
      if (grad.positions.get(last).floatValue() < 1f) {
        colors.add(Integer.valueOf(withAlpha(grad.colors.get(last).intValue(), opacity)));
        positions.add(Float.valueOf(1f));
      }
    }
    int[] colorArray = new int[colors.size()];
    float[] positionArray = new float[positions.size()];
    for (int i = 0; i < colors.size(); i++) {
      colorArray[i] = colors.get(i).intValue();
      positionArray[i] = positions.get(i).floatValue();
    }
    float x1 = grad.x1;
    float y1 = grad.y1;
    float x2 = grad.x2;
    float y2 = grad.y2;
    if (grad.objectBoundingBox) {
      RectF bounds = new RectF(0f, 0f, 0f, 0f);
      path.computeBounds(bounds, true);
      float width = bounds.right - bounds.left;
      float height = bounds.bottom - bounds.top;
      x1 = bounds.left + x1 * width;
      y1 = bounds.top + y1 * height;
      x2 = bounds.left + x2 * width;
      y2 = bounds.top + y2 * height;
    }
    return new LinearGradient(x1, y1, x2, y2, colorArray, positionArray, Shader.TileMode.CLAMP);
  }
  private static void applyTransform(Canvas c, String tr) {
    int i = 0;
    int n = tr.length();
    while (i < n) {
      while (i < n) {
        char ch = tr.charAt(i);
        if (ch == ' ' || ch == ',' || ch == '\n' || ch == '\t') {
          i++;
        } else {
          break;
        }
      }
      int p = tr.indexOf('(', i);
      if (p < 0) {
        break;
      }
      String fn = tr.substring(i, p).trim().toLowerCase(Locale.US);
      int q = tr.indexOf(')', p);
      if (q < 0) {
        break;
      }
      float[] v = readNums(tr.substring(p + 1, q), 6);
      if ("translate".equals(fn)) {
        c.translate(v[0], v[1]);
      } else if ("scale".equals(fn)) {
        int cn = countNums(tr.substring(p + 1, q));
        c.scale(v[0], cn < 2 ? v[0] : v[1]);
      } else if ("rotate".equals(fn)) {
        if (countNums(tr.substring(p + 1, q)) >= 3) {
          c.rotate(v[0], v[1], v[2]);
        } else {
          c.rotate(v[0]);
        }
      } else if ("skewx".equals(fn)) {
        c.skew((float) Math.tan(Math.toRadians(v[0])), 0f);
      } else if ("skewy".equals(fn)) {
        c.skew(0f, (float) Math.tan(Math.toRadians(v[0])));
      } else if ("matrix".equals(fn)) {
        Matrix m = new Matrix();
        m.setValues(new float[]{v[0], v[2], v[4], v[1], v[3], v[5], 0f, 0f, 1f});
        c.concat(m);
      }
      i = q + 1;
    }
  }
  private static int countNums(String s) {
    int k = 0;
    int i = 0;
    while (i < s.length()) {
      float[] n = readOne(s, i);
      if (!numberReady(n, i)) {
        break;
      }
      k++;
      i = (int) n[1];
    }
    return k;
  }
  private static String tagName(String tag) {
    int i = tag != null && tag.startsWith("<") ? 1 : 0;
    int n = tag == null ? 0 : tag.length();
    while (i < n && tag.charAt(i) <= ' ') {
      i++;
    }
    boolean closing = i < n && tag.charAt(i) == '/';
    if (closing) {
      i++;
    }
    while (i < n && tag.charAt(i) <= ' ') {
      i++;
    }
    int a = i;
    while (i < n) {
      char ch = tag.charAt(i);
      if (ch <= ' ' || ch == '/' || ch == '>') {
        break;
      }
      i++;
    }
    if (i <= a) {
      return "";
    }
    return (closing ? "/" : "") + tag.substring(a, i).toLowerCase(Locale.US);
  }
  private static HashMap<String, Grad> parseGrads(String svg, float[] vb) {
    HashMap<String, Grad> out = new HashMap<String, Grad>();
    int from = 0;
    while (true) {
      int p = indexOfFromIgnore(svg, "<lineargradient", from);
      if (p < 0) {
        break;
      }
      int endTag = tagEnd(svg, p);
      if (endTag < 0) {
        break;
      }
      int close = indexOfFromIgnore(svg, "</lineargradient", endTag);
      if (close < 0) {
        close = endTag;
      }
      String head = svg.substring(p, endTag);
      String body = svg.substring(endTag + 1, close);
      Grad g = new Grad();
      String id = attr(head, "id");
      g.objectBoundingBox = !"userspaceonuse".equalsIgnoreCase(attr(head, "gradientUnits"));
      g.x1 = gradientCoord(head, "x1", 0f, true, g.objectBoundingBox, vb);
      g.y1 = gradientCoord(head, "y1", 0f, false, g.objectBoundingBox, vb);
      g.x2 = gradientCoord(head, "x2", 1f, true, g.objectBoundingBox, vb);
      g.y2 = gradientCoord(head, "y2", 0f, false, g.objectBoundingBox, vb);
      int stops = 0;
      float previous = 0f;
      int sp = 0;
      while (true) {
        int st = indexOfFromIgnore(body, "<stop", sp);
        if (st < 0) {
          break;
        }
        int se = tagEnd(body, st);
        if (se < 0) {
          break;
        }
        String stop = body.substring(st, se);
        String col = attr(stop, "stop-color");
        float op = clamp01(attrFloat(stop, "stop-opacity", 1f));
        float offset = clamp01(attrFloat(stop, "offset", 0f));
        if (stops > 0 && offset < previous) {
          offset = previous;
        }
        int argb = withAlpha(colorOf(col == null ? "#000000" : col, 0xFF000000), op);
        g.colors.add(Integer.valueOf(argb));
        g.positions.add(Float.valueOf(offset));
        previous = offset;
        stops++;
        sp = se + 1;
      }
      if (id != null && id.length() > 0) {
        out.put(id, g);
      }
      from = close + 1;
    }
    return out;
  }
  private static float gradientCoord(String tag, String key, float defaultFraction,
      boolean horizontal, boolean objectBoundingBox, float[] vb) {
    float origin = vb[horizontal ? 0 : 1];
    float span = vb[horizontal ? 2 : 3];
    String value = attr(tag, key);
    if (value == null) {
      return objectBoundingBox ? defaultFraction : origin + defaultFraction * span;
    }
    float number = attrFloat(tag, key, Float.NaN);
    if (!finite(number)) {
      return objectBoundingBox ? defaultFraction : origin + defaultFraction * span;
    }
    if (objectBoundingBox || !value.trim().endsWith("%")) {
      return number;
    }
    return origin + number * span;
  }
  private static Grad urlGrad(String fill, HashMap<String, Grad> grads) {
    if (fill == null) {
      return null;
    }
    String v = fill.trim();
    int a = indexOfFromIgnore(v, "url(#", 0);
    if (a < 0) {
      return null;
    }
    int b = v.indexOf(')', a);
    if (b < 0) {
      return null;
    }
    return grads.get(v.substring(a + 5, b).trim());
  }
  private static String quotedAttr(String tag, String key) {
    if (tag == null || key == null) {
      return null;
    }
    int n = tag.length();
    int i = tag.startsWith("<") ? 1 : 0;
    while (i < n && tag.charAt(i) <= ' ') {
      i++;
    }
    if (i < n && tag.charAt(i) == '/') {
      i++;
    }
    while (i < n && tag.charAt(i) > ' ' && tag.charAt(i) != '/' && tag.charAt(i) != '>') {
      i++;
    }
    while (i < n) {
      while (i < n && tag.charAt(i) <= ' ') {
        i++;
      }
      if (i >= n || tag.charAt(i) == '/' || tag.charAt(i) == '>') {
        break;
      }
      int start = i;
      while (i < n && tag.charAt(i) > ' ' && tag.charAt(i) != '='
          && tag.charAt(i) != '/' && tag.charAt(i) != '>') {
        i++;
      }
      if (i == start) {
        i++;
        continue;
      }
      String name = tag.substring(start, i);
      while (i < n && tag.charAt(i) <= ' ') {
        i++;
      }
      if (i >= n || tag.charAt(i) != '=') {
        continue;
      }
      i++;
      while (i < n && tag.charAt(i) <= ' ') {
        i++;
      }
      if (i >= n) {
        return null;
      }
      char quote = tag.charAt(i);
      String value;
      if (quote == '\'' || quote == '"') {
        int valueStart = ++i;
        while (i < n && tag.charAt(i) != quote) {
          i++;
        }
        if (i >= n) {
          return null;
        }
        value = tag.substring(valueStart, i);
        i++;
      } else {
        int valueStart = i;
        while (i < n && tag.charAt(i) > ' ' && tag.charAt(i) != '>') {
          i++;
        }
        value = tag.substring(valueStart, i);
      }
      if (name.equalsIgnoreCase(key)) {
        return value.trim();
      }
    }
    return null;
  }
  private static String attr(String tag, String key) {
    String direct = quotedAttr(tag, key);
    if ("style".equalsIgnoreCase(key)) {
      return direct;
    }
    String st = quotedAttr(tag, "style");
    String styled = styleValue(st, key);
    return styled == null ? direct : styled;
  }
  private static String styleValue(String style, String key) {
    if (style == null || style.length() == 0) {
      return null;
    }
    String value = null;
    boolean importantValue = false;
    String[] parts = style.split(";");
    for (int i = 0; i < parts.length; i++) {
      String part = parts[i].trim();
      int colon = part.indexOf(':');
      if (colon <= 0 || !part.substring(0, colon).trim().equalsIgnoreCase(key)) {
        continue;
      }
      String candidate = part.substring(colon + 1).trim();
      String lower = candidate.toLowerCase(Locale.US);
      int at = lower.lastIndexOf("!important");
      boolean important = at >= 0 && lower.substring(at + 10).trim().length() == 0;
      if (important) {
        candidate = candidate.substring(0, at).trim();
      }
      if (important || !importantValue) {
        value = candidate;
        importantValue = important;
      }
    }
    return value;
  }
  private static float attrFloat(String tag, String key, float def) {
    String v = attr(tag, key);
    if (v == null || v.length() == 0) {
      return def;
    }
    if (v.endsWith("px") || v.endsWith("PX")) {
      v = v.substring(0, v.length() - 2).trim();
    }
    if (v.endsWith("%")) {
      try {
        return Float.parseFloat(v.substring(0, v.length() - 1)) / 100f;
      } catch (Exception e) {
        return def;
      }
    }
    try {
      return Float.parseFloat(v);
    } catch (Exception e) {
      return def;
    }
  }
  private static int withAlpha(int color, float opac) {
    if (opac >= 0.999f) {
      return color;
    }
    if (opac <= 0f) {
      return color & 0x00FFFFFF;
    }
    int a = Color.alpha(color);
    int na = Math.max(0, Math.min(255, Math.round(a * opac)));
    return (na << 24) | (color & 0x00FFFFFF);
  }
  private static int colorOf(String v, int def) {
    if (v == null) {
      return def;
    }
    String s = v.trim();
    if ("none".equalsIgnoreCase(s) || "transparent".equalsIgnoreCase(s)) {
      return 0;
    }
    if (s.startsWith("#")) {
      try {
        String h = s.substring(1);
        if (h.length() == 3 || h.length() == 4) {
          int r = Integer.parseInt(h.substring(0, 1), 16) * 17;
          int g = Integer.parseInt(h.substring(1, 2), 16) * 17;
          int b = Integer.parseInt(h.substring(2, 3), 16) * 17;
          int a = h.length() == 4 ? Integer.parseInt(h.substring(3, 4), 16) * 17 : 255;
          return (a << 24) | (r << 16) | (g << 8) | b;
        }
        if (h.length() == 6) {
          return 0xFF000000 | Integer.parseInt(h, 16);
        }
        if (h.length() == 8) {
          long rgba = Long.parseLong(h, 16);
          int r = (int) (rgba >>> 24) & 255;
          int g = (int) (rgba >>> 16) & 255;
          int b = (int) (rgba >>> 8) & 255;
          int a = (int) rgba & 255;
          return (a << 24) | (r << 16) | (g << 8) | b;
        }
      } catch (Exception ignored) {}
      return def;
    }
    String low = s.toLowerCase(Locale.US);
    if (low.startsWith("rgb(") || low.startsWith("rgba(")) {
      return parseRgb(low, def);
    }
    if ("black".equals(low)) { return 0xFF000000; }
    if ("white".equals(low)) { return 0xFFFFFFFF; }
    if ("red".equals(low)) { return 0xFFFF0000; }
    if ("green".equals(low)) { return 0xFF008000; }
    if ("blue".equals(low)) { return 0xFF0000FF; }
    if ("yellow".equals(low)) { return 0xFFFFFF00; }
    if ("gray".equals(low) || "grey".equals(low)) { return 0xFF808080; }
    if ("orange".equals(low)) { return 0xFFFFA500; }
    if ("purple".equals(low)) { return 0xFF800080; }
    if ("navy".equals(low)) { return 0xFF000080; }
    if ("teal".equals(low)) { return 0xFF008080; }
    if ("aqua".equals(low) || "cyan".equals(low)) { return 0xFF00FFFF; }
    if ("lime".equals(low)) { return 0xFF00FF00; }
    if ("maroon".equals(low)) { return 0xFF800000; }
    if ("silver".equals(low)) { return 0xFFC0C0C0; }
    if ("fuchsia".equals(low) || "magenta".equals(low)) { return 0xFFFF00FF; }
    if ("olive".equals(low)) { return 0xFF808000; }
    if ("brown".equals(low)) { return 0xFFA52A2A; }
    if ("pink".equals(low)) { return 0xFFFFC0CB; }
    if ("hotpink".equals(low)) { return 0xFFFF69B4; }
    if ("darkred".equals(low)) { return 0xFF8B0000; }
    if ("darkgreen".equals(low)) { return 0xFF006400; }
    if ("darkblue".equals(low)) { return 0xFF00008B; }
    if ("lightgreen".equals(low)) { return 0xFF90EE90; }
    if ("lightblue".equals(low)) { return 0xFFADD8E6; }
    if ("coral".equals(low)) { return 0xFFFF7F50; }
    if ("tomato".equals(low)) { return 0xFFFF6347; }
    if ("salmon".equals(low)) { return 0xFFFA8072; }
    if ("gold".equals(low)) { return 0xFFFFD700; }
    if ("khaki".equals(low)) { return 0xFFF0E68C; }
    if ("indigo".equals(low)) { return 0xFF4B0082; }
    if ("violet".equals(low)) { return 0xFFEE82EE; }
    if ("plum".equals(low)) { return 0xFFDDA0DD; }
    if ("turquoise".equals(low)) { return 0xFF40E0D0; }
    if ("beige".equals(low)) { return 0xFFF5F5DC; }
    if ("steelblue".equals(low)) { return 0xFF4682B4; }
    if ("skyblue".equals(low)) { return 0xFF87CEEB; }
    if ("rebeccapurple".equals(low)) { return 0xFF663399; }
    try {
      return Color.parseColor(low);
    } catch (Exception ignored) {}
    return def;
  }
  private static int parseRgb(String value, int def) {
    int open = value.indexOf('(');
    int close = value.lastIndexOf(')');
    if (open < 0 || close <= open) {
      return def;
    }
    String[] parts = value.substring(open + 1, close).replace(',', ' ')
      .replace("/", " ").trim().split("\\s+");
    String[] components = new String[4];
    int count = 0;
    for (int i = 0; i < parts.length && count < components.length; i++) {
      if (parts[i].length() > 0) {
        components[count++] = parts[i];
      }
    }
    if (count < 3) {
      return def;
    }
    int r = cssChannel(components[0]);
    int g = cssChannel(components[1]);
    int b = cssChannel(components[2]);
    if (r < 0 || g < 0 || b < 0) {
      return def;
    }
    int a = count > 3 ? cssAlpha(components[3]) : 255;
    if (a < 0) {
      return def;
    }
    return (a << 24) | (r << 16) | (g << 8) | b;
  }
  private static int cssChannel(String value) {
    try {
      if (value.endsWith("%")) {
        float percent = Float.parseFloat(value.substring(0, value.length() - 1));
        return finite(percent) ? clamp255(percent * 2.55f) : -1;
      }
      float channel = Float.parseFloat(value);
      return finite(channel) ? clamp255(channel) : -1;
    } catch (Exception e) {
      return -1;
    }
  }
  private static int cssAlpha(String value) {
    try {
      if (value.endsWith("%")) {
        float percent = Float.parseFloat(value.substring(0, value.length() - 1));
        return finite(percent) ? clamp255(percent * 2.55f) : -1;
      }
      float alpha = Float.parseFloat(value);
      return finite(alpha) ? clamp255(alpha <= 1f ? alpha * 255f : alpha) : -1;
    } catch (Exception e) {
      return -1;
    }
  }
  private static int clamp255(float v) {
    int n = Math.round(v);
    if (n < 0) {
      return 0;
    }
    if (n > 255) {
      return 255;
    }
    return n;
  }
  private static Path parsePath(String d) {
    if (d == null || d.length() == 0) {
      return null;
    }
    Path path = new Path();
    int i = 0;
    int n = d.length();
    char cmd = 0;
    float cx = 0f;
    float cy = 0f;
    float sx = 0f;
    float sy = 0f;
    float c2x = 0f;
    float c2y = 0f;
    float qx = 0f;
    float qy = 0f;
    boolean has = false;
    boolean cubicPrev = false;
    boolean quadPrev = false;
    while (i < n) {
      char ch = d.charAt(i);
      if (ch == ',' || ch == ' ' || ch == '\n' || ch == '\r' || ch == '\t') {
        i++;
        continue;
      }
      if (isCmd(ch)) {
        cmd = ch;
        i++;
        if (cmd == 'Z' || cmd == 'z') {
          if (has) {
            path.close();
            cx = sx;
            cy = sy;
          }
          cmd = 0;
          cubicPrev = false;
          quadPrev = false;
        }
        continue;
      }
      if (cmd == 0) {
        i++;
        continue;
      }
      int at = i;
      boolean rel = cmd >= 'a' && cmd <= 'z';
      char op = rel ? (char) (cmd - 32) : cmd;
      if (op == 'M' || op == 'L') {
        float[] xy = readPair(d, i);
        if (!pairReady(xy, i)) {
          i = at + 1;
          cubicPrev = false;
          quadPrev = false;
          continue;
        }
        i = (int) xy[2];
        float x = rel ? cx + xy[0] : xy[0];
        float y = rel ? cy + xy[1] : xy[1];
        if (op == 'M') {
          path.moveTo(x, y);
          sx = x;
          sy = y;
          cmd = rel ? 'l' : 'L';
        } else {
          path.lineTo(x, y);
        }
        cx = x;
        cy = y;
        has = true;
        cubicPrev = false;
        quadPrev = false;
      } else if (op == 'H' || op == 'V') {
        float[] v = readOne(d, i);
        if (!numberReady(v, i)) {
          i = at + 1;
          cubicPrev = false;
          quadPrev = false;
          continue;
        }
        i = (int) v[1];
        if (op == 'H') {
          cx = rel ? cx + v[0] : v[0];
        } else {
          cy = rel ? cy + v[0] : v[0];
        }
        path.lineTo(cx, cy);
        has = true;
        cubicPrev = false;
        quadPrev = false;
      } else if (op == 'C') {
        int pos = i;
        float[] a = readPair(d, pos);
        if (!pairReady(a, pos)) {
          i = at + 1;
          cubicPrev = false;
          quadPrev = false;
          continue;
        }
        pos = (int) a[2];
        float[] b = readPair(d, pos);
        if (!pairReady(b, pos)) {
          i = at + 1;
          cubicPrev = false;
          quadPrev = false;
          continue;
        }
        pos = (int) b[2];
        float[] e = readPair(d, pos);
        if (!pairReady(e, pos)) {
          i = at + 1;
          cubicPrev = false;
          quadPrev = false;
          continue;
        }
        i = (int) e[2];
        float x1 = rel ? cx + a[0] : a[0];
        float y1 = rel ? cy + a[1] : a[1];
        float x2 = rel ? cx + b[0] : b[0];
        float y2 = rel ? cy + b[1] : b[1];
        float x = rel ? cx + e[0] : e[0];
        float y = rel ? cy + e[1] : e[1];
        path.cubicTo(x1, y1, x2, y2, x, y);
        c2x = x2;
        c2y = y2;
        cx = x;
        cy = y;
        has = true;
        cubicPrev = true;
        quadPrev = false;
      } else if (op == 'S') {
        int pos = i;
        float[] b = readPair(d, pos);
        if (!pairReady(b, pos)) {
          i = at + 1;
          cubicPrev = false;
          quadPrev = false;
          continue;
        }
        pos = (int) b[2];
        float[] e = readPair(d, pos);
        if (!pairReady(e, pos)) {
          i = at + 1;
          cubicPrev = false;
          quadPrev = false;
          continue;
        }
        i = (int) e[2];
        float x1 = cubicPrev ? 2f * cx - c2x : cx;
        float y1 = cubicPrev ? 2f * cy - c2y : cy;
        float x2 = rel ? cx + b[0] : b[0];
        float y2 = rel ? cy + b[1] : b[1];
        float x = rel ? cx + e[0] : e[0];
        float y = rel ? cy + e[1] : e[1];
        path.cubicTo(x1, y1, x2, y2, x, y);
        c2x = x2;
        c2y = y2;
        cx = x;
        cy = y;
        has = true;
        cubicPrev = true;
        quadPrev = false;
      } else if (op == 'Q') {
        int pos = i;
        float[] a = readPair(d, pos);
        if (!pairReady(a, pos)) {
          i = at + 1;
          cubicPrev = false;
          quadPrev = false;
          continue;
        }
        pos = (int) a[2];
        float[] e = readPair(d, pos);
        if (!pairReady(e, pos)) {
          i = at + 1;
          cubicPrev = false;
          quadPrev = false;
          continue;
        }
        i = (int) e[2];
        qx = rel ? cx + a[0] : a[0];
        qy = rel ? cy + a[1] : a[1];
        float x = rel ? cx + e[0] : e[0];
        float y = rel ? cy + e[1] : e[1];
        path.quadTo(qx, qy, x, y);
        cx = x;
        cy = y;
        has = true;
        cubicPrev = false;
        quadPrev = true;
      } else if (op == 'T') {
        float[] e = readPair(d, i);
        if (!pairReady(e, i)) {
          i = at + 1;
          cubicPrev = false;
          quadPrev = false;
          continue;
        }
        i = (int) e[2];
        float x1 = quadPrev ? 2f * cx - qx : cx;
        float y1 = quadPrev ? 2f * cy - qy : cy;
        float x = rel ? cx + e[0] : e[0];
        float y = rel ? cy + e[1] : e[1];
        path.quadTo(x1, y1, x, y);
        qx = x1;
        qy = y1;
        cx = x;
        cy = y;
        has = true;
        cubicPrev = false;
        quadPrev = true;
      } else if (op == 'A') {
        int pos = i;
        float[] rx = readOne(d, pos);
        if (!numberReady(rx, pos)) {
          i = at + 1;
          cubicPrev = false;
          quadPrev = false;
          continue;
        }
        pos = (int) rx[1];
        float[] ry = readOne(d, pos);
        if (!numberReady(ry, pos)) {
          i = at + 1;
          cubicPrev = false;
          quadPrev = false;
          continue;
        }
        pos = (int) ry[1];
        float[] rot = readOne(d, pos);
        if (!numberReady(rot, pos)) {
          i = at + 1;
          cubicPrev = false;
          quadPrev = false;
          continue;
        }
        pos = (int) rot[1];
        float[] laf = readFlag(d, pos);
        if (!numberReady(laf, pos)) {
          i = at + 1;
          cubicPrev = false;
          quadPrev = false;
          continue;
        }
        pos = (int) laf[1];
        float[] swf = readFlag(d, pos);
        if (!numberReady(swf, pos)) {
          i = at + 1;
          cubicPrev = false;
          quadPrev = false;
          continue;
        }
        pos = (int) swf[1];
        float[] e = readPair(d, pos);
        if (!pairReady(e, pos)) {
          i = at + 1;
          cubicPrev = false;
          quadPrev = false;
          continue;
        }
        i = (int) e[2];
        float x = rel ? cx + e[0] : e[0];
        float y = rel ? cy + e[1] : e[1];
        arcTo(path, cx, cy, rx[0], ry[0], rot[0], laf[0] >= 0.5f, swf[0] >= 0.5f, x, y);
        cx = x;
        cy = y;
        has = true;
        cubicPrev = false;
        quadPrev = false;
      } else {
        i = at + 1;
        cubicPrev = false;
        quadPrev = false;
      }
      if (i <= at) {
        i = at + 1;
      }
    }
    return has ? path : null;
  }
  private static void arcTo(Path path, float x1, float y1, float radiusX, float radiusY,
      float angle, boolean largeArc, boolean sweep, float x2, float y2) {
    double rx = Math.abs((double) radiusX);
    double ry = Math.abs((double) radiusY);
    if (rx == 0d || ry == 0d || (x1 == x2 && y1 == y2)) {
      path.lineTo(x2, y2);
      return;
    }
    double phi = Math.toRadians(angle % 360f);
    double cos = Math.cos(phi);
    double sin = Math.sin(phi);
    double dx = ((double) x1 - x2) / 2d;
    double dy = ((double) y1 - y2) / 2d;
    double xp = cos * dx + sin * dy;
    double yp = -sin * dx + cos * dy;
    double rx2 = rx * rx;
    double ry2 = ry * ry;
    double xp2 = xp * xp;
    double yp2 = yp * yp;
    double scale = xp2 / rx2 + yp2 / ry2;
    if (scale > 1d) {
      double root = Math.sqrt(scale);
      rx *= root;
      ry *= root;
      rx2 = rx * rx;
      ry2 = ry * ry;
    }
    double den = rx2 * yp2 + ry2 * xp2;
    double num = Math.max(0d, rx2 * ry2 - rx2 * yp2 - ry2 * xp2);
    double sign = largeArc == sweep ? -1d : 1d;
    double factor = den == 0d ? 0d : sign * Math.sqrt(num / den);
    double cxp = factor * rx * yp / ry;
    double cyp = factor * -ry * xp / rx;
    double cx = cos * cxp - sin * cyp + ((double) x1 + x2) / 2d;
    double cy = sin * cxp + cos * cyp + ((double) y1 + y2) / 2d;
    double ux = (xp - cxp) / rx;
    double uy = (yp - cyp) / ry;
    double vx = (-xp - cxp) / rx;
    double vy = (-yp - cyp) / ry;
    double start = Math.atan2(uy, ux);
    double delta = Math.atan2(ux * vy - uy * vx, ux * vx + uy * vy);
    if (!sweep && delta > 0d) {
      delta -= Math.PI * 2d;
    } else if (sweep && delta < 0d) {
      delta += Math.PI * 2d;
    }
    if (!finite(cx) || !finite(cy) || !finite(delta)) {
      path.lineTo(x2, y2);
      return;
    }
    int pieces = (int) Math.ceil(Math.abs(delta) / (Math.PI / 2d));
    if (pieces < 1) {
      path.lineTo(x2, y2);
      return;
    }
    double step = delta / pieces;
    for (int i = 0; i < pieces; i++) {
      double t1 = start + i * step;
      double t2 = t1 + step;
      double alpha = 4d / 3d * Math.tan((t2 - t1) / 4d);
      double cos1 = Math.cos(t1);
      double sin1 = Math.sin(t1);
      double cos2 = Math.cos(t2);
      double sin2 = Math.sin(t2);
      double px1 = cx + cos * rx * cos1 - sin * ry * sin1;
      double py1 = cy + sin * rx * cos1 + cos * ry * sin1;
      double px2 = cx + cos * rx * cos2 - sin * ry * sin2;
      double py2 = cy + sin * rx * cos2 + cos * ry * sin2;
      double dx1 = -cos * rx * sin1 - sin * ry * cos1;
      double dy1 = -sin * rx * sin1 + cos * ry * cos1;
      double dx2 = -cos * rx * sin2 - sin * ry * cos2;
      double dy2 = -sin * rx * sin2 + cos * ry * cos2;
      if (i == pieces - 1) {
        px2 = x2;
        py2 = y2;
      }
      path.cubicTo((float) (px1 + alpha * dx1), (float) (py1 + alpha * dy1),
        (float) (px2 - alpha * dx2), (float) (py2 - alpha * dy2), (float) px2, (float) py2);
    }
  }
  private static boolean isCmd(char c) {
    return "MmLlHhVvCcQqSsTtAaZz".indexOf(c) >= 0;
  }
  private static float[] readPair(String s, int i) {
    float[] a = readOne(s, i);
    float[] b = readOne(s, (int) a[1]);
    return new float[]{a[0], b[0], b[1], a[1], a[2], b[2]};
  }
  private static boolean numberReady(float[] value, int from) {
    return value != null && value.length >= 3 && value[1] > value[2]
      && value[2] >= from && finite(value[0]);
  }
  private static boolean pairReady(float[] value, int from) {
    return value != null && value.length >= 6 && value[4] >= from
      && value[3] > value[4] && value[5] >= value[3] && value[2] > value[5]
      && finite(value[0]) && finite(value[1]);
  }
  private static float[] readFlag(String s, int from) {
    int i = from;
    while (i < s.length() && (s.charAt(i) == ',' || s.charAt(i) == ' '
        || s.charAt(i) == '\n' || s.charAt(i) == '\r' || s.charAt(i) == '\t')) {
      i++;
    }
    if (i < s.length() && (s.charAt(i) == '0' || s.charAt(i) == '1')) {
      return new float[]{s.charAt(i) - '0', i + 1, i};
    }
    return readOne(s, from);
  }
  private static float[] readOne(String s, int i) {
    int n = s.length();
    while (i < n) {
      char c = s.charAt(i);
      if (c == ',' || c == ' ' || c == '\n' || c == '\r' || c == '\t') {
        i++;
        continue;
      }
      break;
    }
    int start = i;
    if (i < n && (s.charAt(i) == '-' || s.charAt(i) == '+')) {
      i++;
    }
    boolean dot = false;
    boolean exp = false;
    while (i < n) {
      char c = s.charAt(i);
      if (c >= '0' && c <= '9') {
        i++;
      } else if (c == '.' && !dot) {
        dot = true;
        i++;
      } else if ((c == 'e' || c == 'E') && !exp) {
        exp = true;
        i++;
        if (i < n && (s.charAt(i) == '-' || s.charAt(i) == '+')) {
          i++;
        }
      } else {
        break;
      }
    }
    float v = Float.NaN;
    if (i > start) {
      try {
        v = Float.parseFloat(s.substring(start, i));
      } catch (Exception ignored) {}
    }
    return new float[]{v, i, start};
  }
  private static float[] readNums(String s, int max) {
    float[] out = new float[max];
    int i = 0;
    int k = 0;
    while (k < max && i < s.length()) {
      float[] n = readOne(s, i);
      if (!numberReady(n, i)) {
        break;
      }
      out[k++] = n[0];
      i = (int) n[1];
    }
    return out;
  }
  private static int indexOf(String s, String k) {
    return indexOfFromIgnore(s, k, 0);
  }
  private static int indexOfFromIgnore(String s, String k, int from) {
    if (s == null || k == null || k.length() == 0) {
      return -1;
    }
    int start = Math.max(0, from);
    int last = s.length() - k.length();
    for (int i = start; i <= last; i++) {
      if (s.regionMatches(true, i, k, 0, k.length())) {
        return i;
      }
    }
    return -1;
  }
}
