package studio.koubo.prompt;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import org.json.*;

final class Library {
  final Studio s;
  final VideoShelf videos;
  Dialog screen;
  LinearLayout body;
  int tab;
  final int ink = 0xff14171d, dim = 0xff747982, teal = 0xff0677ee, paper = 0xffffffff;
  final String[] names = {"首页", "作品", "拍摄", "文案", "我的"};

  Library(Studio owner) {
    s = owner;
    videos = new VideoShelf(this);
  }

  int dp(int n) {
    return s.dp(n);
  }

  LinearLayout column() {
    LinearLayout box = new LinearLayout(s);
    box.setOrientation(LinearLayout.VERTICAL);
    return box;
  }

  TextView title(String text, int size, int color) {
    TextView label = new TextView(s);
    label.setText(text);
    label.setTextSize(size);
    label.setTextColor(color);
    label.setGravity(Gravity.CENTER_VERTICAL);
    if (size >= 17) label.setTypeface(Typeface.DEFAULT_BOLD);
    return label;
  }

  LinearLayout card(LinearLayout parent, int color) {
    LinearLayout c = column();
    c.setBackground(s.shape(color, 19));
    c.setPadding(dp(17), dp(14), dp(17), dp(14));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
    lp.bottomMargin = dp(12);
    parent.addView(c, lp);
    return c;
  }

  void item(LinearLayout parent, String heading, String note, Runnable action) {
    LinearLayout box = card(parent, Color.WHITE);
    TextView h = title(heading, 17, ink);
    box.addView(h);
    TextView desc = title(note, 14, dim);
    desc.setPadding(0, dp(5), 0, 0);
    desc.setMaxLines(3);
    box.addView(desc);
    if (action != null) box.setOnClickListener(v -> action.run());
  }

  TextView chip(LinearLayout row, String text, Runnable action) {
    TextView b = s.button(row, text, action);
    b.setTextColor(teal);
    b.setBackground(s.shape(0xffedf5ff, 14));
    return b;
  }

  void start() {
    show(0);
  }

  void enter() {
    if (screen != null) {
      screen.dismiss();
      screen = null;
    }
    s.cameraPage = true;
  }

  void choose() {
    Dialog d = new Dialog(s, android.R.style.Theme_Material_Light_Dialog_NoActionBar);
    LinearLayout c = column();
    c.setPadding(dp(18), dp(19), dp(18), dp(12));
    c.setBackground(s.shape(paper, 24));
    LinearLayout head = s.row();
    head.addView(title("选择相机", 22, ink), new LinearLayout.LayoutParams(0, dp(44), 1));
    TextView close = title("返回首页", 14, teal);
    close.setOnClickListener(v -> d.dismiss());
    head.addView(close, -2, dp(44));
    c.addView(head);
    LinearLayout toggle = s.row();
    boolean[] front = {s.prefs.getBoolean("front", true)};
    TextView a = chip(toggle, "前置", () -> {}), b = chip(toggle, "后置", () -> {});
    Runnable mark =
        () -> {
          a.setBackground(s.shape(front[0] ? teal : 0xffe4edee, 15));
          b.setBackground(s.shape(!front[0] ? teal : 0xffe4edee, 15));
          a.setTextColor(front[0] ? Color.WHITE : ink);
          b.setTextColor(front[0] ? ink : Color.WHITE);
        };
    a.setOnClickListener(
        v -> {
          front[0] = true;
          mark.run();
        });
    b.setOnClickListener(
        v -> {
          front[0] = false;
          mark.run();
        });
    mark.run();
    c.addView(toggle, -1, dp(72));
    item(
        c,
        "原生相机",
        "原色拍摄，关闭磨皮、滤镜与背景",
        () -> {
          d.dismiss();
          enter();
          s.openCamera(false, front[0]);
        });
    item(
        c,
        "美颜相机",
        "自然磨皮与提亮，强度可以调整",
        () -> {
          d.dismiss();
          enter();
          s.openCamera(true, front[0]);
        });
    item(
        c,
        "其他镜头与视频源",
        "系统可见镜头、本地视频与演示画面",
        () -> {
          d.dismiss();
          enter();
          s.chooseLens();
        });
    item(
        c,
        "使用其他相机 App",
        "开启悬浮提词后，自行打开系统或美颜相机",
        () -> {
          d.dismiss();
          s.floatMode();
        });
    d.setContentView(s.workshop.scroll(c));
    Window w = d.getWindow();
    w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
    w.setGravity(Gravity.BOTTOM);
    d.show();
    w.setLayout(-1, -2);
  }

  void show(int index) {
    videos.generation.incrementAndGet();
    s.cameraPage = false;
    s.lens.close();
    tab = index;
    if (screen == null) {
      screen = new Dialog(s, android.R.style.Theme_Material_Light_NoActionBar);
      screen.setOnCancelListener(
          d -> {
            screen = null;
            s.moveTaskToBack(true);
          });
    }
    LinearLayout root = column();
    root.setBackgroundColor(paper);
    root.setOnApplyWindowInsetsListener(
        (v, i) -> {
          if (android.os.Build.VERSION.SDK_INT >= 30)
            v.setPadding(
                i.getSystemWindowInsetLeft(),
                i.getSystemWindowInsetTop(),
                i.getSystemWindowInsetRight(),
                i.getSystemWindowInsetBottom());
          return i;
        });
    LinearLayout h = s.row();
    h.setPadding(dp(20), dp(6), dp(20), 0);
    h.addView(
        title(index == 0 ? "台词库" : index == 1 ? "视频库" : names[index], 22, ink),
        new LinearLayout.LayoutParams(0, dp(62), 1));
    TextView extra = title(index == 0 ? "导入" : index == 1 ? "导入视频" : "使用指南", 15, teal);
    extra.setOnClickListener(
        v -> {
          if (index == 0) pick(81);
          else if (index == 1) pick(84);
          else guide();
        });
    h.addView(extra, -2, dp(52));
    root.addView(h);
    body = column();
    body.setPadding(dp(16), dp(8), dp(16), dp(12));
    root.addView(s.workshop.scroll(body), new LinearLayout.LayoutParams(-1, 0, 1));
    LinearLayout nav = s.row();
    nav.setBackground(s.shape(0xfff7f8fc, 32));
    nav.setPadding(dp(6), dp(6), dp(6), dp(8));
    for (int i = 0; i < 5; i++) {
      final int key = i;
      TextView b =
          s.button(
              nav,
              names[i],
              () -> {
                if (key == 2) choose();
                else show(key);
              });
      b.setBackground(s.shape(tab == i ? 0xffe8ebf2 : Color.TRANSPARENT, 24));
      b.setTextSize(12);
      b.setTypeface(Typeface.DEFAULT);
      b.setCompoundDrawables(
          null, icon(i, tab == i ? teal : i == 2 ? 0xffff435c : ink), null, null);
      b.setCompoundDrawablePadding(dp(2));
      b.getLayoutParams().height = dp(54);
      b.setTextColor(tab == i ? teal : ink);
    }
    LinearLayout.LayoutParams navParams = new LinearLayout.LayoutParams(-1, dp(68));
    navParams.setMargins(dp(12), 0, dp(12), dp(9));
    root.addView(nav, navParams);
    screen.setContentView(root);
    Window win = screen.getWindow();
    if (android.os.Build.VERSION.SDK_INT >= 30) win.setDecorFitsSystemWindows(false);
    win.setStatusBarColor(paper);
    win.setNavigationBarColor(Color.WHITE);
    win.getDecorView()
        .setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
    screen.show();
    win.setLayout(-1, -1);
    if (tab == 0) home();
    else if (tab == 1) videos.show();
    else if (tab == 3) copy();
    else profile();
  }

  JSONArray scripts() {
    try {
      return new JSONArray(s.prefs.getString("library", "[]"));
    } catch (JSONException ex) {
      return new JSONArray();
    }
  }

  void seed() {
    if (!s.prefs.contains("library") && !s.prompt.text.equals(Studio.SAMPLE))
      save("default", s.prompt.text);
  }

  void select(String id, String text) {
    s.currentId = id;
    s.prefs.edit().putString("script", text).putString("currentId", id).apply();
    s.prompt.setScript(text);
  }

  void save(String id, String text) {
    if (id == null) id = UUID.randomUUID().toString();
    JSONArray list = scripts(), result = new JSONArray();
    try {
      result.put(
          new JSONObject().put("id", id).put("text", text).put("date", System.currentTimeMillis()));
    } catch (JSONException ex) {
      s.notice("无法保存台词");
      return;
    }
    for (int i = 0; i < list.length(); i++)
      if (!id.equals(list.optJSONObject(i).optString("id"))) result.put(list.optJSONObject(i));
    s.prefs.edit().putString("library", result.toString()).apply();
    select(id, text);
    if (screen != null) show(0);
  }

  void home() {
    LinearLayout create = card(body, 0xfff3f8ff);
    create.addView(title("＋   新建台词", 18, teal));
    create.addView(title("写一篇新的口播稿", 14, dim), -1, dp(29));
    create.setOnClickListener(v -> s.write(null, ""));
    EditText query = new EditText(s);
    query.setHint("搜索标题或正文");
    query.setTextColor(ink);
    query.setHintTextColor(dim);
    query.setSingleLine();
    query.setTextSize(15);
    query.setBackground(s.shape(0xfff3f5f9, 15));
    query.setPadding(dp(14), 0, dp(14), 0);
    body.addView(query, -1, dp(44));
    LinearLayout list = column();
    list.setPadding(0, dp(6), 0, 0);
    body.addView(list);
    query.addTextChangedListener(
        new TextWatcher() {
          public void beforeTextChanged(CharSequence a, int b, int c, int d) {}

          public void onTextChanged(CharSequence a, int b, int c, int d) {}

          public void afterTextChanged(Editable input) {
            populate(list, input.toString().trim());
          }
        });
    populate(list, "");
  }

  void populate(LinearLayout list, String q) {
    list.removeAllViews();
    JSONArray all = scripts();
    for (int i = 0; i < all.length(); i++) {
      JSONObject entry = all.optJSONObject(i);
      String text = entry.optString("text"), id = entry.optString("id");
      if (!text.contains(q)) continue;
      LinearLayout c = column();
      c.setPadding(dp(5), dp(16), dp(5), dp(8));
      list.addView(c);
      View separator = new View(s);
      separator.setBackgroundColor(0xffebedf1);
      list.addView(separator, -1, dp(1));
      int split = text.indexOf('\n');
      if (split < 0)
        split = text.offsetByCodePoints(0, Math.min(16, text.codePointCount(0, text.length())));
      TextView header = title(text.substring(0, split), 18, ink);
      header.setSingleLine();
      header.setEllipsize(TextUtils.TruncateAt.END);
      c.addView(header);
      TextView desc = title(text.substring(split).trim(), 14, dim);
      desc.setMaxLines(2);
      desc.setEllipsize(TextUtils.TruncateAt.END);
      desc.setPadding(0, dp(6), 0, dp(6));
      if (desc.length() > 0) c.addView(desc);
      LinearLayout r = s.row();
      r.addView(
          title(
              text.length()
                  + " 字   "
                  + android.text.format.DateFormat.format("MM/dd HH:mm", entry.optLong("date")),
              12,
              dim),
          new LinearLayout.LayoutParams(0, dp(42), 1.55f));
      TextView edit = chip(r, "编辑", () -> s.write(id, text));
      edit.setBackgroundColor(Color.TRANSPARENT);
      TextView go = chip(r, "开始提词", () -> use(id, text));
      go.setTextSize(14);
      c.addView(r);
      c.setOnClickListener(v -> read(id, text));
      c.setOnLongClickListener(
          v -> {
            new AlertDialog.Builder(s)
                .setTitle("删除这篇台词？")
                .setMessage(header.getText())
                .setNegativeButton("取消", null)
                .setPositiveButton(
                    "删除",
                    (d, k) -> {
                      JSONArray keep = new JSONArray();
                      for (int j = 0; j < all.length(); j++)
                        if (!id.equals(all.optJSONObject(j).optString("id")))
                          keep.put(all.optJSONObject(j));
                      s.prefs.edit().putString("library", keep.toString()).apply();
                      if (id.equals(s.currentId)) {
                        JSONObject first = keep.optJSONObject(0);
                        if (first != null) select(first.optString("id"), first.optString("text"));
                        else select("default", Studio.SAMPLE);
                      }
                      show(0);
                    })
                .show();
            return true;
          });
    }
    if (list.getChildCount() == 0) {
      if (all.length() == 0)
        item(list, "示例台词", "轻点查看全文，试试语音跟读", () -> read("default", Studio.SAMPLE));
      else list.addView(title("没有匹配的台词", 16, dim));
    }
  }

  boolean canSave(String id) {
    JSONArray all = scripts();
    boolean editing = false;
    for (int i = 0; i < all.length(); i++)
      if (all.optJSONObject(i).optString("id").equals(id)) editing = true;
    if (Limits.allow(s.membership.limited(), all.length(), editing)) return true;
    s.membership.show("已保存 5 篇台词");
    return false;
  }

  void use(String id, String text) {
    select(id, text);
    s.showPrompt(true);
    if (s.cameraPage) {
      s.refresh();
      return;
    }
    choose();
  }

  void read(String id, String text) {
    Dialog d = new Dialog(s, android.R.style.Theme_Material_Light_NoActionBar);
    LinearLayout content = column();
    content.setOnApplyWindowInsetsListener(
        (v, i) -> {
          v.setPadding(
              dp(20) + i.getSystemWindowInsetLeft(),
              dp(8) + i.getSystemWindowInsetTop(),
              dp(20) + i.getSystemWindowInsetRight(),
              dp(14) + i.getSystemWindowInsetBottom());
          return i;
        });
    content.setBackgroundColor(Color.WHITE);
    LinearLayout top = s.row();
    chip(top, "返回", d::dismiss);
    TextView count = title(text.length() + " 字", 14, dim);
    count.setGravity(Gravity.CENTER);
    top.addView(count, new LinearLayout.LayoutParams(0, dp(55), 1));
    chip(
        top,
        "编辑",
        () -> {
          d.dismiss();
          s.write(id, text);
        });
    content.addView(top);
    TextView prose = title(text, 21, ink);
    prose.setTypeface(Typeface.DEFAULT);
    prose.setLineSpacing(dp(7), 1.1f);
    prose.setTextIsSelectable(true);
    prose.setPadding(0, dp(16), 0, dp(20));
    content.addView(s.workshop.scroll(prose), new LinearLayout.LayoutParams(-1, 0, 1));
    LinearLayout bottom = s.row();
    TextView action =
        chip(
            bottom,
            "开始提词",
            () -> {
              d.dismiss();
              use(id, text);
            });
    action.setBackground(s.shape(teal, 25));
    action.setTextColor(Color.WHITE);
    content.addView(bottom);
    d.setContentView(content);
    d.getWindow()
        .getDecorView()
        .setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
    d.show();
    d.getWindow().setLayout(-1, -1);
  }

  Drawable icon(int i, int color) {
    Bitmap bm = Bitmap.createBitmap(dp(25), dp(25), Bitmap.Config.ARGB_8888);
    Canvas c = new Canvas(bm);
    c.scale(dp(25) / 24f, dp(25) / 24f);
    Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    p.setColor(color);
    p.setStrokeWidth(2);
    p.setStrokeCap(Paint.Cap.ROUND);
    p.setStrokeJoin(Paint.Join.ROUND);
    p.setStyle(Paint.Style.STROKE);
    if (i == 0) {
      Path a = new Path();
      a.moveTo(2, 11);
      a.lineTo(12, 3);
      a.lineTo(22, 11);
      a.moveTo(5, 10);
      a.lineTo(5, 21);
      a.lineTo(10, 21);
      a.lineTo(10, 15);
      a.lineTo(14, 15);
      a.lineTo(14, 21);
      a.lineTo(19, 21);
      a.lineTo(19, 10);
      c.drawPath(a, p);
    }
    if (i == 1) {
      c.drawRoundRect(2, 4, 22, 20, 3, 3, p);
      p.setStyle(Paint.Style.FILL);
      Path a = new Path();
      a.moveTo(10, 8);
      a.lineTo(16, 12);
      a.lineTo(10, 16);
      a.close();
      c.drawPath(a, p);
    }
    if (i == 2) {
      c.drawRoundRect(1, 3, 23, 21, 5, 5, p);
      c.drawLine(7, 12, 17, 12, p);
      c.drawLine(12, 7, 12, 17, p);
    }
    if (i == 3) {
      c.drawRoundRect(5, 2, 19, 22, 2, 2, p);
      for (int y : new int[] {8, 12, 16}) c.drawLine(9, y, 15, y, p);
    }
    if (i == 4) {
      c.drawCircle(12, 7, 4, p);
      c.drawArc(new RectF(4, 14, 20, 28), 180, 180, false, p);
    }
    Drawable d = new BitmapDrawable(s.getResources(), bm);
    d.setBounds(0, 0, dp(25), dp(25));
    return d;
  }

  void pick(int code) {
    try {
      s.startActivityForResult(
          new Intent(Intent.ACTION_OPEN_DOCUMENT)
              .addCategory(Intent.CATEGORY_OPENABLE)
              .setType(code == 81 ? "text/*" : code == 82 ? "audio/*" : "video/*"),
          code);
    } catch (Exception ex) {
      s.notice("没有可用的文件选择器");
    }
  }

  void importSource(Uri uri, int code) {
    s.workshop.work(
        "正在本机提取文案",
        () -> {
          if (code == 81) {
            try (InputStream in = s.getContentResolver().openInputStream(uri);
                ByteArrayOutputStream out = new ByteArrayOutputStream()) {
              byte[] buf = new byte[4096];
              int n;
              while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
                if (out.size() > 100000) throw new IOException("请导入 100 KB 以内的纯文本");
              }
              return out.toString("UTF-8").trim();
            }
          }
          Editing e = new Editing(s, uri);
          try {
            e.analyze(code == 83);
            StringBuilder b = new StringBuilder();
            for (Captions.Cue c : e.captions.cues) b.append(c.text).append('\n');
            return b.toString().trim();
          } finally {
            e.pcm.delete();
          }
        },
        this::draft,
        () -> {});
  }

  void draft(String t) {
    if (t.isEmpty()) s.notice("没有提取到文字");
    else if (t.length() > 20000) s.notice("请分段导入，每段最多 2 万字");
    else s.write(null, t);
  }

  void copy() {
    LinearLayout c = card(body, Color.WHITE);
    c.addView(title("粘贴分享文案", 18, ink));
    EditText text = new EditText(s);
    text.setTextColor(ink);
    text.setHintTextColor(dim);
    text.setHint("粘贴带文字的分享内容，自动移除网址");
    text.setMinLines(3);
    text.setMaxLines(6);
    text.setTextSize(15);
    c.addView(text);
    LinearLayout r = s.row();
    chip(
        r,
        "整理成台词",
        () -> draft(text.getText().toString().replaceAll("https?://[^\\s]+", "").trim()));
    c.addView(r);
    item(body, "音频提取文案", "从本机录音识别普通话", () -> pick(82));
    item(body, "视频提取文案", "将视频中的讲话转成可编辑台词", () -> pick(83));
    item(body, "文档导入", "选择 UTF-8 编码的 TXT、Markdown 等纯文本", () -> pick(81));
  }

  void guide() {
    new AlertDialog.Builder(s)
        .setTitle("录第一条视频")
        .setMessage(
            "新建台词，保存后点「开始提词」。长按台词卡片可以删除。\n\n"
                + "选择前置或后置，再选原生或美颜。比例按钮可以校正镜头方向。拖顶部移位，拖右下角缩放。\n\n"
                + "红键录像，录制时可以隐藏或显示提词。结束后到「作品」回看和剪辑。")
        .setPositiveButton("明白了", null)
        .show();
  }

  void profile() {
    s.membership.profile(this);
    item(body, "提词样式", "字号、透明度与匀速滚动速度", s::options);
    item(body, "悬浮提词", "在其他相机应用上方显示台词", s::floatMode);
    item(body, "视频库", "查看本机作品", () -> show(1));
    item(body, "使用教程", "从新建台词到录制与导出", this::guide);
    item(
        body,
        "稿定 0.6 · 开源项目与电脑版",
        "前往 GitHub 查看版本与下载",
        () -> {
          try {
            s.startActivity(
                new Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://github.com/gchat1316-wmq/gaoding-prompter")));
          } catch (Exception e) {
            s.notice("没有可用的浏览器");
          }
        });
  }
}
