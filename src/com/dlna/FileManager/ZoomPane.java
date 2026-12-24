package com.dlna.FileManager;
import android.content.Context;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
final class ZoomPane extends FrameLayout {
  private final ScaleGestureDetector detector;
  private final GestureDetector tapDetector;
  private float scale = 1f;
  private float tx;
  private float ty;
  private float lastX;
  private float lastY;
  private boolean pan;
  ZoomPane(Context c) {
    super(c);
    setClipChildren(true);
    setClickable(true);
    detector = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
      @Override
      public boolean onScaleBegin(ScaleGestureDetector d) {
        if (getParent() != null) {
          getParent().requestDisallowInterceptTouchEvent(true);
        }
        pan = false;
        return true;
      }
      @Override
      public boolean onScale(ScaleGestureDetector d) {
        float oldScale = scale;
        float next = Math.max(1f, Math.min(8f, oldScale * d.getScaleFactor()));
        if (next != oldScale) {
          float ratio = next / oldScale;
          float cx = getWidth() / 2f;
          float cy = getHeight() / 2f;
          tx += (1f - ratio) * (d.getFocusX() - cx - tx);
          ty += (1f - ratio) * (d.getFocusY() - cy - ty);
          scale = next;
        }
        if (scale <= 1.01f) {
          scale = 1f;
          tx = 0f;
          ty = 0f;
        }
        clamp();
        apply();
        return true;
      }
    });
    tapDetector = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
      @Override
      public boolean onDown(MotionEvent e) {
        return true;
      }
      @Override
      public boolean onSingleTapConfirmed(MotionEvent e) {
        performClick();
        return true;
      }
      @Override
      public boolean onDoubleTap(MotionEvent e) {
        toggleZoom(e.getX(), e.getY());
        return true;
      }
    });
  }
  private void apply() {
    View child = getChildCount() > 0 ? getChildAt(0) : null;
    if (child == null) {
      return;
    }
    child.setScaleX(scale);
    child.setScaleY(scale);
    child.setTranslationX(tx);
    child.setTranslationY(ty);
  }
  private void clamp() {
    View child = getChildCount() > 0 ? getChildAt(0) : null;
    if (child == null) {
      return;
    }
    float extraX = Math.max(0f, (child.getWidth() * scale - getWidth()) / 2f);
    float extraY = Math.max(0f, (child.getHeight() * scale - getHeight()) / 2f);
    tx = Math.max(-extraX, Math.min(extraX, tx));
    ty = Math.max(-extraY, Math.min(extraY, ty));
  }
  private void toggleZoom(float x, float y) {
    if (scale > 1.01f) {
      scale = 1f;
      tx = 0f;
      ty = 0f;
    } else {
      scale = 2f;
      tx = (x - getWidth() / 2f) * (1f - scale);
      ty = (y - getHeight() / 2f) * (1f - scale);
    }
    clamp();
    apply();
  }
  @Override
  public boolean onInterceptTouchEvent(MotionEvent e) {
    if ((e.getPointerCount() > 1 || e.getActionMasked() == MotionEvent.ACTION_POINTER_DOWN)
        && getParent() != null) {
      getParent().requestDisallowInterceptTouchEvent(true);
    }
    return true;
  }
  @Override
  public boolean onTouchEvent(MotionEvent e) {
    if (getParent() != null && (e.getPointerCount() > 1 || scale > 1.01f)) {
      getParent().requestDisallowInterceptTouchEvent(true);
    }
    tapDetector.onTouchEvent(e);
    detector.onTouchEvent(e);
    int act = e.getActionMasked();
    if (act == MotionEvent.ACTION_DOWN) {
      lastX = e.getX();
      lastY = e.getY();
      pan = scale > 1.01f;
      return true;
    }
    if (act == MotionEvent.ACTION_POINTER_DOWN) {
      pan = false;
      return true;
    }
    if (act == MotionEvent.ACTION_MOVE) {
      if (pan && e.getPointerCount() == 1 && !detector.isInProgress() && scale > 1.01f) {
        tx += e.getX() - lastX;
        ty += e.getY() - lastY;
        clamp();
        apply();
      }
      lastX = e.getX();
      lastY = e.getY();
      return true;
    }
    if (act == MotionEvent.ACTION_POINTER_UP) {
      int lifted = e.getActionIndex();
      int survivor = lifted == 0 ? 1 : 0;
      if (survivor < e.getPointerCount()) {
        lastX = e.getX(survivor);
        lastY = e.getY(survivor);
      }
      pan = scale > 1.01f;
      return true;
    }
    if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
      pan = false;
    }
    return true;
  }
  @Override
  public boolean performClick() {
    return super.performClick();
  }
}
