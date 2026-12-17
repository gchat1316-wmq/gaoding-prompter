package studio.koubo.prompt;

import android.app.*;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;

final class Membership {
  static final String[] TITLES = {"周会员", "年会员", "终身买断"};
  static final String[] PRICES = {"¥38 / 周", "¥188 / 年", "¥398 一次性"};
  final Studio s;

  Membership(Studio studio) {
    s = studio;
  }

  boolean limited() {
    return s.prefs.getBoolean("previewLimits", false);
  }

  void profile(Library l) {
    Switch toggle = new Switch(s);
    toggle.setText("收费预览");
    toggle.setTextSize(16);
    toggle.setTextColor(l.ink);
    toggle.setChecked(limited());
    toggle.setOnCheckedChangeListener(
        (v, on) -> {
          s.prefs.edit().putBoolean("previewLimits", on).apply();
          l.show(4);
        });
    LinearLayout box = l.card(l.body, Color.WHITE);
    box.addView(toggle, -1, l.dp(42));
    box.addView(l.title(limited() ? "已模拟免费限制，不会扣款" : "关闭时不限时长和稿件数", 13, l.dim));
    if (limited()) {
      l.item(l.body, "稿定会员   ›", "免费版每次录制 3 分钟，最多保存 5 篇", () -> show("稿定会员"));
    }
  }

  void show(String heading) {
    Library l = s.library;
    Dialog dialog = new Dialog(s, android.R.style.Theme_Material_Light_Dialog_NoActionBar);
    LinearLayout c = l.column();
    c.setPadding(l.dp(20), l.dp(18), l.dp(20), l.dp(18));
    c.setBackground(s.shape(0xfff4f8ff, 24));
    TextView close = l.title("关闭", 15, l.teal);
    close.setOnClickListener(v -> dialog.dismiss());
    c.addView(close, -1, l.dp(42));
    c.addView(l.title(heading, 23, l.ink), -1, l.dp(46));
    c.addView(l.title("会员不限单次时长和台词数量", 15, l.dim), -1, l.dp(44));
    int[] picked = {1};
    TextView[] rows = new TextView[3];
    for (int i = 0; i < 3; i++) {
      TextView option = rows[i] = l.title("", 16, l.ink);
      option.setPadding(l.dp(15), 0, l.dp(15), 0);
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, l.dp(60));
      lp.bottomMargin = l.dp(10);
      c.addView(option, lp);
    }
    TextView detail = l.title("", 13, l.dim);
    c.addView(detail);
    LinearLayout bottom = s.row();
    c.addView(bottom, -1, l.dp(76));
    TextView buy = l.chip(bottom, "完成预览", dialog::dismiss);
    buy.setBackground(s.shape(l.teal, 26));
    buy.setTextColor(Color.WHITE);
    Runnable redraw =
        () -> {
          for (int i = 0; i < 3; i++) {
            boolean selected = i == picked[0];

            rows[i].setText((selected ? "◉   " : "○   ") + TITLES[i] + "     " + PRICES[i]);
            GradientDrawable bg = s.shape(Color.WHITE, 14);
            bg.setStroke(l.dp(selected ? 2 : 1), selected ? l.teal : 0xffdce3ed);
            rows[i].setBackground(bg);
            rows[i].setTextColor(selected ? l.teal : l.ink);
          }
          detail.setText(
              (picked[0] == 2
                      ? "一次性购买，不自动续费。"
                      : "按" + (picked[0] == 0 ? "周" : "年") + "自动续费，可在商店取消。")
                  + "\n仅预览，不会扣费或开通会员。");
        };
    for (int i = 0; i < rows.length; i++) {
      int j = i;
      rows[i].setOnClickListener(
          v -> {
            picked[0] = j;
            redraw.run();
          });
    }
    redraw.run();
    dialog.setContentView(s.workshop.scroll(c));
    Window w = dialog.getWindow();
    w.setBackgroundDrawableResource(android.R.color.transparent);
    w.setGravity(Gravity.BOTTOM);
    dialog.show();
    w.setLayout(-1, -2);
  }
}
