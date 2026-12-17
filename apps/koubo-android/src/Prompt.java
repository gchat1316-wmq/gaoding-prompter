package studio.koubo.prompt;

import android.content.*;
import android.graphics.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.FrameLayout;

final class Prompt extends View {
  static final int MINT = 0xff72f1c6;
  final float d = getResources().getDisplayMetrics().density;
  final TextPaint type = new TextPaint(Paint.ANTI_ALIAS_FLAG);
  final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
  final SharedPreferences prefs;
  final Studio owner;
  StaticLayout flow;
  String text;
  Tracker tracker;
  float y, goal, font, speed;
  int opacity;
  boolean floating, run, voice;
  long tick;
  int offset;
  String last = "";

  Prompt(Studio o, boolean external) {
    super(o);
    owner = o;
    floating = external;
    prefs = o.getSharedPreferences("take", 0);
    font = prefs.getInt("font", 24);
    speed = prefs.getInt("speed", 18);
    opacity = prefs.getInt("alpha", 64);
    type.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    type.setShadowLayer(3 * d, 0, d, 0xdd000000);
    setContentDescription("拖顶部移动，拖右下角缩放，滑动正文定位");
    setScript(prefs.getString("script", Studio.SAMPLE));
  }

  int dp(float v) {
    return Math.round(v * d);
  }

  void setScript(String t) {
    text = t;
    tracker = new Tracker(t);
    offset = 0;
    last = "";
    layoutText();
  }

  void layoutText() {
    if (getWidth() < dp(80)) return;
    type.setTextSize(font * d);
    flow =
        StaticLayout.Builder.obtain(text, 0, text.length(), type, getWidth() - dp(40))
            .setIncludePad(false)
            .setLineSpacing(dp(6), 1)
            .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
            .build();
    y = goal = lineY(flow.getLineForOffset(Math.max(0, offset - 1)));
    invalidate();
  }

  float lineY(int i) {
    return (flow.getLineTop(i) + flow.getLineBottom(i)) / 2f;
  }

  float clamp(float v) {
    return Math.max(lineY(0), Math.min(lineY(flow.getLineCount() - 1), v));
  }

  @Override
  protected void onSizeChanged(int w, int h, int oldW, int oldH) {
    layoutText();
  }

  final Runnable rested =
      () -> {
        if (voice && run) {
          tracker.pending = -1;
          last = "停顿中";
          invalidate();
        }
      };

  void listen(String s, boolean complete) {
    if (!voice || !run || gesture == 3) return;
    removeCallbacks(rested);
    postDelayed(rested, complete ? 350 : 1250);
    last = s.replace(" ", "");
    if (last.length() > 13) last = last.substring(last.length() - 13);
    int pos = tracker.hear(s, SystemClock.uptimeMillis(), complete);
    if (pos >= 0 && flow != null) {
      if (pos < offset) last = "回读中";
      offset = pos;
      goal = lineY(flow.getLineForOffset(pos - 1));
    }
    invalidate();
  }

  void play(boolean active, boolean follow) {
    removeCallbacks(rested);
    tracker.boundary();
    last = "";
    run = active;
    voice = follow;
    tick = SystemClock.uptimeMillis();
    if (active && flow != null && !follow && y >= lineY(flow.getLineCount() - 1)) jump(0);
    if (!active) goal = y;
    invalidate();
  }

  void jump(int line) {
    if (flow == null) return;
    line = Math.max(0, Math.min(line, flow.getLineCount() - 1));
    y = goal = lineY(line);
    anchor();
    invalidate();
  }

  void anchor() {
    offset = flow.getLineStart(flow.getLineForVertical((int) y));
    removeCallbacks(rested);
    tracker.seek(offset);
    last = "";
    if (voice && owner.audio != null) owner.audio.reset();
  }

  void caption(Canvas c, String s, float x, float h, int color, float sp, Paint.Align align) {
    paint.setColor(color);
    paint.setTextSize(dp(sp));
    paint.setTextAlign(align);
    paint.setShadowLayer(dp(2), 0, 1, 0xaa000000);
    c.drawText(s, x, h, paint);
    paint.clearShadowLayer();
  }

  @Override
  protected void onDraw(Canvas c) {
    if (flow == null) return;
    int w = getWidth(), h = getHeight();
    long now = SystemClock.uptimeMillis();
    float dt = Math.min(0.08f, (now - tick) / 1000f);
    tick = now;
    if (run && gesture != 3) {
      if (voice) {
        y += (goal - y) * (1f - (float) Math.exp(-dt * (goal < y ? 15 : 11)));
        if (Math.abs(goal - y) < .3f) y = goal;
      } else {
        y = goal = clamp(y + speed * d * dt);
        offset = flow.getLineStart(flow.getLineForVertical((int) y));
      }
    }
    if (!floating && owner.hidden) {
      if (run && !voice && y < lineY(flow.getLineCount() - 1)) postInvalidateOnAnimation();
      return;
    }
    paint.setColor(Color.argb(opacity * 255 / 100, 9, 16, 21));
    c.drawRoundRect(0, 0, w, h, dp(18), dp(18), paint);
    float cue = dp(36) + (h - dp(70)) * .31f;
    paint.setColor(MINT);
    c.drawRoundRect(dp(6), cue - dp(10), dp(9), cue + dp(10), dp(2), dp(2), paint);
    caption(
        c,
        "≡   " + (floating ? "跨应用" : voice ? "语音跟读" : "匀速提词"),
        dp(14),
        dp(23),
        MINT,
        13,
        Paint.Align.LEFT);
    caption(
        c,
        floating ? "关闭" : opacity + "%   ◐",
        w - dp(14),
        dp(23),
        Color.WHITE,
        13,
        Paint.Align.RIGHT);
    c.save();
    c.clipRect(0, dp(34), w, h - dp(36));
    c.translate(dp(20), cue - y);
    int active = flow.getLineForVertical((int) y);
    for (int i = Math.max(0, flow.getLineForVertical((int) (y - cue)));
        i < flow.getLineCount() && flow.getLineTop(i) <= y + h;
        i++) {
      float top = flow.getLineTop(i) + cue - y;
      float bottom = flow.getLineBottom(i) + cue - y;
      float border = Math.min(top - dp(34), h - dp(36) - bottom);
      float fade = i == active ? 1f : Math.min(1f, 1f + border / ((bottom - top) * .45f));
      if (fade <= 0) continue;
      type.setColor(i == active ? Color.WHITE : i < active ? 0x99ffffff : 0xd5ffffff);
      type.setAlpha(Math.round(type.getAlpha() * fade));
      int begin = flow.getLineStart(i), end = flow.getLineEnd(i);
      while (end > begin && text.charAt(end - 1) == '\n') end--;
      c.drawText(text, begin, end, 0, flow.getLineBaseline(i), type);
      if (voice && i == active && offset > begin) {
        type.setColor(MINT);
        c.drawText(text, begin, Math.min(end, offset), 0, flow.getLineBaseline(i), type);
      }
    }
    c.restore();
    caption(
        c,
        floating ? (run ? "暂停" : "播放") : "回到开头",
        dp(14),
        h - dp(13),
        Color.WHITE,
        13,
        Paint.Align.LEFT);
    String small =
        floating
            ? ("背景 " + opacity + "%")
            : voice ? (!run && owner.busy ? "已暂停" : last.isEmpty() ? "等待口播" : last) : "滑动文字定位";
    if (w < dp(300) && small.length() > 6) small = small.substring(small.length() - 6);
    caption(c, small, w * .54f, h - dp(13), 0xffc7dad7, 12, Paint.Align.CENTER);
    paint.setColor(0xffd3e8e5);
    paint.setStrokeWidth(dp(2));
    for (int i = 0; i < 2; i++)
      c.drawLine(w - dp(20 - i * 6), h - dp(8), w - dp(8), h - dp(20 - i * 6), paint);
    if (run && (voice ? Math.abs(goal - y) > .25 : y < lineY(flow.getLineCount() - 1)))
      postInvalidateOnAnimation();
  }

  int gesture;
  float downX, downY, x0, y0, scroll0;
  int w0, h0;

  void opacityStep() {
    opacity = opacity == 0 ? 84 : opacity <= 25 ? 0 : opacity - 20;
    prefs.edit().putInt("alpha", opacity).apply();
    invalidate();
  }

  @Override
  public boolean onTouchEvent(MotionEvent e) {
    if (!floating && owner.hidden) return false;
    float x = e.getX(), v = e.getY();
    switch (e.getActionMasked()) {
      case MotionEvent.ACTION_DOWN:
        downX = e.getRawX();
        downY = e.getRawY();
        w0 = getWidth();
        h0 = getHeight();
        scroll0 = y;
        if (floating) {
          WindowManager.LayoutParams p = (WindowManager.LayoutParams) getLayoutParams();
          x0 = p.x;
          y0 = p.y;
        } else {
          x0 = getX();
          y0 = getY();
        }
        if (v < dp(38) && x > w0 - dp(75)) gesture = 4;
        else if (v > h0 - dp(42) && x > w0 - dp(45)) gesture = 2;
        else if (v > h0 - dp(38) && x < dp(94)) gesture = 5;
        else if (floating && v > h0 - dp(38)) gesture = 6;
        else gesture = v < dp(38) ? 1 : 3;
        return true;
      case MotionEvent.ACTION_MOVE:
        float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
        if (gesture == 3) {
          y = goal = clamp(scroll0 - dy);
          invalidate();
        }
        if (gesture == 1 || gesture == 2) {
          int mw =
              floating
                  ? getResources().getDisplayMetrics().widthPixels
                  : ((View) getParent()).getWidth();
          int mh =
              floating
                  ? getResources().getDisplayMetrics().heightPixels - dp(70)
                  : ((View) getParent()).getHeight();
          int left = (int) Math.max(0, Math.min(x0 + (gesture == 1 ? dx : 0), mw - w0));
          int top = (int) Math.max(0, Math.min(y0 + (gesture == 1 ? dy : 0), mh - h0));
          ViewGroup.LayoutParams p = getLayoutParams();
          p.width = Math.min(mw - left, Math.max(dp(225), w0 + (gesture == 2 ? (int) dx : 0)));
          p.height = Math.min(mh - top, Math.max(dp(156), h0 + (gesture == 2 ? (int) dy : 0)));
          if (floating) {
            WindowManager.LayoutParams wp = (WindowManager.LayoutParams) p;
            wp.x = left;
            wp.y = top;
            owner.getWindowManager().updateViewLayout(this, wp);
          } else {
            FrameLayout.LayoutParams fp = (FrameLayout.LayoutParams) p;
            fp.leftMargin = left;
            fp.topMargin = top;
            setLayoutParams(fp);
          }
        }
        return true;
      case MotionEvent.ACTION_UP:
        if (gesture == 4 && floating) {
          owner.dismissFloat();
          return true;
        }
        if (gesture == 4 || gesture == 6) opacityStep();
        if (gesture == 5) {
          if (floating) play(!run, false);
          else jump(0);
        }
        if (gesture == 3) anchor();
        if (!floating && (gesture == 1 || gesture == 2)) {
          FrameLayout.LayoutParams fp = (FrameLayout.LayoutParams) getLayoutParams();
          prefs
              .edit()
              .putInt("x", fp.leftMargin)
              .putInt("y", fp.topMargin)
              .putInt("w", fp.width)
              .putInt("h", fp.height)
              .apply();
        }
      case MotionEvent.ACTION_CANCEL:
        gesture = 0;
        invalidate();
        return true;
    }
    return true;
  }
}
