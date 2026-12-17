package studio.koubo.prompt;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.function.*;
import org.json.*;

final class Workshop {
  final Studio s;

  Workshop(Studio studio) {
    s = studio;
  }

  AlertDialog.Builder box(String title) {
    return new AlertDialog.Builder(s).setTitle(title);
  }

  LinearLayout column() {
    LinearLayout col = new LinearLayout(s);
    col.setOrientation(LinearLayout.VERTICAL);
    col.setPadding(s.dp(16), s.dp(8), s.dp(16), s.dp(8));
    return col;
  }

  ScrollView scroll(View view) {
    ScrollView pane = new ScrollView(s);
    pane.addView(view);
    return pane;
  }

  EditText field(LinearLayout col, String hint, String value, boolean multi) {
    EditText e = new EditText(s);
    e.setTextSize(16);
    e.setHint(hint);
    e.setText(value);
    e.setSingleLine(!multi);
    if (multi) {
      e.setMinLines(3);
      e.setMaxLines(7);
      e.setGravity(Gravity.TOP);
    }
    col.addView(e);
    return e;
  }

  String value(EditText e) {
    return e.getText().toString().trim();
  }

  TextView note(LinearLayout col, String text) {
    TextView t = new TextView(s);
    t.setText(text);
    t.setTextSize(14);
    t.setTextColor(s.muted);
    t.setPadding(0, s.dp(6), 0, s.dp(6));
    col.addView(t);
    return t;
  }

  <T> void work(
      String title, java.util.concurrent.Callable<T> task, Consumer<T> done, Runnable failed) {
    AlertDialog wait =
        box(title).setMessage("请保持应用在前台").setView(new ProgressBar(s)).setCancelable(false).show();
    new Thread(
            () -> {
              try {
                T result = task.call();
                s.main.post(
                    () -> {
                      if (s.isDestroyed()) return;
                      wait.dismiss();
                      done.accept(result);
                    });
              } catch (Exception | LinkageError e) {
                s.main.post(
                    () -> {
                      if (s.isDestroyed()) return;
                      wait.dismiss();
                      failed.run();
                      s.notice(
                          e instanceof Problem
                              ? e.getMessage()
                              : title.contains("写稿")
                                  ? "生成失败，请检查网络、模型和接口设置"
                                  : e instanceof IOException && e.getMessage() != null
                                      ? e.getMessage()
                                      : "请检查文件、编码格式与剩余空间");
                    });
              }
            },
            "gaoding-work")
        .start();
  }

  static class Problem extends IOException {
    Problem(String message) {
      super(message);
    }
  }

  static String request(String url, String model, String token, String topic, String style)
      throws Exception {
    URL dest = new URL(url);
    if (!"https".equalsIgnoreCase(dest.getProtocol())
        || dest.getUserInfo() != null
        || dest.getHost().isEmpty()
        || model.isEmpty()) throw new Problem("请填写 HTTPS 完整接口和模型名");
    HttpURLConnection c = (HttpURLConnection) dest.openConnection();
    try {
      c.setInstanceFollowRedirects(false);
      c.setConnectTimeout(15000);
      c.setReadTimeout(90000);
      c.setRequestMethod("POST");
      c.setDoOutput(true);
      c.setRequestProperty("Content-Type", "application/json");
      if (!token.isEmpty()) c.setRequestProperty("Authorization", "Bearer " + token);
      JSONArray messages =
          new JSONArray()
              .put(
                  new JSONObject()
                      .put("role", "system")
                      .put(
                          "content",
                          "为中文短视频创作可以直接朗读的口播稿。开头吸引注意，正文有例子，结尾给出具体建议。每句换行，不要标题、Markdown、舞台说明或虚构事实。"))
              .put(
                  new JSONObject()
                      .put("role", "user")
                      .put("content", "要求：" + style + "\n主题与要点：" + topic));
      byte[] body =
          new JSONObject()
              .put("model", model)
              .put("stream", false)
              .put("messages", messages)
              .toString()
              .getBytes("UTF-8");
      try (OutputStream out = c.getOutputStream()) {
        out.write(body);
      }
      int status = c.getResponseCode();
      if (status != 200) throw new Problem("服务返回 " + status + "，请检查接口、密钥和模型");
      ByteArrayOutputStream data = new ByteArrayOutputStream();
      try (InputStream in = c.getInputStream()) {
        byte[] chunk = new byte[8192];
        int n;
        while ((n = in.read(chunk)) > 0) {
          if (data.size() + n > 1048576) throw new Problem("接口返回过长");
          data.write(chunk, 0, n);
        }
      }
      String text =
          new JSONObject(data.toString("UTF-8"))
              .getJSONArray("choices")
              .getJSONObject(0)
              .getJSONObject("message")
              .getString("content")
              .trim();
      if (text.isEmpty() || text.equals("null") || text.length() > 20000)
        throw new Problem("未收到有效口播稿");
      return text;
    } finally {
      c.disconnect();
    }
  }

  void drafting(EditText script) {
    boolean net = s.allowed(android.Manifest.permission.INTERNET);
    LinearLayout col = column();
    EditText topic = field(col, "主题和要点，每行一个", "", true);
    EditText style = field(col, "时长、语气和听众", "60 秒，给新手，轻松自然", false);
    if (!net) style.setVisibility(View.GONE);
    LinearLayout options = column();
    options.setPadding(0, 0, 0, 0);
    col.addView(options);
    EditText endpoint = field(options, "https://…/v1/chat/completions", "", false);
    EditText model = field(options, "模型名", "", false);
    EditText key = field(options, "API Key（可选）", "", false);
    key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
    key.setSaveEnabled(false);
    key.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
    if (!net) options.setVisibility(View.GONE);
    note(col, net ? "点「发送生成」仅向指定接口发送主题和要求。密钥不保存。提纲模板在本机运行。" : "离线版可按要点套用提纲模板。使用 AI 生成请安装联网版。");
    AlertDialog.Builder builder =
        box(net ? "AI 写稿" : "提纲模板")
            .setView(scroll(col))
            .setNegativeButton("返回", null)
            .setNeutralButton("提纲模板", null);
    if (net) builder.setPositiveButton("发送生成", null);
    AlertDialog dialog = builder.show();
    Consumer<String> preview =
        result -> {
          LinearLayout panel = column();
          EditText draft = field(panel, "预览", result, true);
          box("预览口播稿")
              .setView(scroll(panel))
              .setNegativeButton("返回", null)
              .setPositiveButton(
                  "放入编辑器",
                  (d, i) -> {
                    if (!value(draft).isEmpty()) {
                      script.setText(value(draft));
                      dialog.dismiss();
                    }
                  })
              .show();
        };
    dialog
        .getButton(-3)
        .setOnClickListener(
            v -> {
              String[] lines = value(topic).split("\\n+");
              if (lines[0].isEmpty()) {
                topic.setError("请先写下主题");
                return;
              }
              StringBuilder out = new StringBuilder("今天我们聊聊").append(lines[0]).append("。\n");
              for (int i = 1; i < lines.length; i++)
                out.append("第 ").append(i).append(" 点，").append(lines[i]).append("。\n");
              out.append(lines.length > 1 ? "你最想先试哪一点？" : "你遇到过什么问题？\n我的做法是……\n我们先从第一步开始。");
              preview.accept(out.toString());
            });
    if (net)
      dialog
          .getButton(-1)
          .setOnClickListener(
              v -> {
                String a = value(endpoint),
                    b = value(model),
                    k = value(key),
                    t = value(topic),
                    f = value(style);
                if (t.isEmpty()) {
                  topic.setError("请填写主题");
                  return;
                }
                if (!a.startsWith("https://") || b.isEmpty()) {
                  endpoint.setError("请填完整 HTTPS 接口及模型名");
                  return;
                }
                work("AI 写稿中", () -> request(a, b, k, t, f), preview, () -> {});
              });
  }

  void menu() {
    if (s.retry != null) {
      s.retrySave();
      return;
    }
    String[] items =
        s.recent == null
            ? new String[] {"导入视频 · 生成字幕"}
            : new String[] {"最近录像 · 生成字幕", "导入视频 · 生成字幕", "回看最近录像"};
    box("字幕与静音剪辑")
        .setItems(
            items,
            (d, i) -> {
              if (s.recent == null || i == 1) s.pickMedia(false, 73);
              else if (i == 0) open(s.recent);
              else s.watch();
            })
        .setNegativeButton("取消", null)
        .show();
  }

  Editing job;

  void close() {
    if (job != null) {
      job.cancelled = true;
      job.pcm.delete();
      job = null;
    }
    if (s.cameraPage
        && s.resumed
        && !s.isDestroyed()
        && (s.lens.clip != null || s.allowed(android.Manifest.permission.CAMERA))) s.lens.start();
  }

  void open(Uri uri) {
    try {
      job = new Editing(s, uri);
    } catch (IOException ex) {
      s.notice("请检查剩余空间");
      return;
    }
    s.lens.close();
    Editing current = job;
    work(
        "正在本机识别字幕和静音",
        () -> {
          current.analyze();
          return current;
        },
        this::review,
        this::close);
  }

  void review(Editing current) {
    Captions data = current.captions;
    LinearLayout col = column();
    TextView summary = note(col, "");
    summary.setTextColor(s.mint);
    CheckBox trim = new CheckBox(s);
    trim.setText("剪掉长静音 · 两侧各保留 0.2 秒");
    trim.setChecked(true);
    col.addView(trim);
    LinearLayout config = s.row();
    col.addView(config);
    int[] window = {900, -40};
    TextView gap = s.button(config, "≥ 0.9 秒", () -> {}),
        level = s.button(config, "−40 dB", () -> {});
    Supplier<List<Captions.Cut>> cuts =
        () -> trim.isChecked() ? data.cuts(window[0], window[1]) : Collections.emptyList();
    Runnable update =
        () -> {
          List<Captions.Cut> list = cuts.get();
          int length = (int) (current.duration / 1000);
          summary.setText(
              String.format(
                  Locale.ROOT,
                  "%d 句  ·  剪 %d 处  ·  %.1f → %.1f 秒",
                  data.cues.size(),
                  list.size(),
                  length * .001,
                  Captions.map(length, list) * .001));
        };
    trim.setOnCheckedChangeListener(
        (v, yes) -> {
          gap.setEnabled(yes);
          level.setEnabled(yes);
          update.run();
        });
    gap.setOnClickListener(
        v ->
            box("最短静音")
                .setItems(
                    new String[] {"0.6 秒", "0.9 秒", "1.5 秒", "2 秒"},
                    (d, i) -> {
                      window[0] = new int[] {600, 900, 1500, 2000}[i];
                      gap.setText("≥ " + window[0] / 1000.0 + " 秒");
                      update.run();
                    })
                .show());
    level.setOnClickListener(
        v ->
            box("低于此音量视为静音")
                .setItems(
                    new String[] {"−48 dB · 保守", "−40 dB · 默认", "−32 dB · 较强"},
                    (d, i) -> {
                      window[1] = -48 + i * 8;
                      level.setText(window[1] + " dB");
                      update.run();
                    })
                .show());
    update.run();
    note(col, data.cues.isEmpty() ? "没识别到普通话，可调整静音后导出。" : "点句子试听、修改。时间为原片位置。");
    BaseAdapter rows =
        new BaseAdapter() {
          public int getCount() {
            return data.cues.size();
          }

          public Object getItem(int p) {
            return data.cues.get(p);
          }

          public long getItemId(int p) {
            return p;
          }

          public View getView(int i, View old, ViewGroup root) {
            Captions.Cue cue = data.cues.get(i);
            TextView row = old == null ? new TextView(s) : (TextView) old;
            row.setTextSize(16);
            row.setPadding(0, s.dp(10), 0, s.dp(10));
            row.setTextColor(cue.text.equals(cue.raw) ? s.white : s.mint);
            row.setText(
                Captions.time(cue.start).substring(3, 8)
                    + "    "
                    + (cue.text.isEmpty() ? "已清空" : cue.text));
            return row;
          }
        };
    LinearLayout ops = s.row();
    col.addView(ops);
    s.button(
        ops,
        "按稿纠错",
        () -> {
          String ref = Captions.clean(s.prompt.text);
          work(
              "正在比对原稿",
              () -> {
                Map<Captions.Cue, String> changes = new LinkedHashMap<>();
                StringBuilder info = new StringBuilder();
                for (Captions.Cue c : data.cues) {
                  String fix = Captions.suggest(c.text, ref);
                  if (!fix.equals(c.text)) {
                    changes.put(c, fix);
                    info.append(c.text).append("\n→ ").append(fix).append("\n\n");
                  }
                }
                return new android.util.Pair<>(changes, info.toString());
              },
              result -> {
                Map<Captions.Cue, String> changes = result.first;
                if (changes.isEmpty()) {
                  s.notice("没有明确的近似句，可逐句修改或替换词语");
                  return;
                }
                box("核对 " + changes.size() + " 处建议")
                    .setMessage(result.second)
                    .setNegativeButton("取消", null)
                    .setPositiveButton(
                        "应用",
                        (d, i) -> {
                          changes.forEach((c, t) -> c.text = t);
                          rows.notifyDataSetChanged();
                        })
                    .show();
              },
              () -> {});
        });
    s.button(
        ops,
        "替换词语",
        () -> {
          LinearLayout pair = column();
          EditText a = field(pair, "查找", "", false), b = field(pair, "替换为", "", false);
          box("全部替换")
              .setView(pair)
              .setNegativeButton("取消", null)
              .setPositiveButton(
                  "替换",
                  (d, i) -> {
                    if (!value(a).isEmpty())
                      for (Captions.Cue c : data.cues) c.text = c.text.replace(value(a), value(b));
                    rows.notifyDataSetChanged();
                  })
              .show();
        });
    ListView list = new ListView(s);
    list.setAdapter(rows);
    col.addView(list, -1, s.dp(196));
    list.setOnItemClickListener(
        (parent, item, i, id) -> {
          Captions.Cue c = data.cues.get(i);
          LinearLayout pane = column();
          VideoView player = new VideoView(s);
          pane.addView(player, -1, s.dp(162));
          player.setVideoURI(current.uri);
          player.setOnPreparedListener(
              mp -> {
                mp.seekTo(c.start, android.media.MediaPlayer.SEEK_CLOSEST);
                player.start();
              });
          player.setOnClickListener(
              v -> {
                if (player.isPlaying()) player.pause();
                else {
                  player.seekTo(c.start);
                  player.start();
                }
              });
          note(pane, "原句  " + c.raw);
          EditText text = field(pane, "留空跳过这一句", c.text, true);
          AlertDialog dialog =
              box(Captions.time(c.start))
                  .setView(scroll(pane))
                  .setNegativeButton("取消", null)
                  .setNeutralButton(
                      "还原",
                      (d, j) -> {
                        c.text = c.raw;
                        rows.notifyDataSetChanged();
                      })
                  .setPositiveButton(
                      "保存",
                      (d, j) -> {
                        c.text = value(text);
                        rows.notifyDataSetChanged();
                      })
                  .show();
          dialog.setOnDismissListener(d -> player.stopPlayback());
        });
    AlertDialog dialog =
        box("字幕与静音剪辑")
            .setView(col)
            .setNegativeButton("关闭", null)
            .setNeutralButton("原片 SRT", null)
            .setPositiveButton("导出", null)
            .show();
    dialog.setOnDismissListener(d -> close());
    dialog.getButton(-3).setOnClickListener(v -> export(current, Collections.emptyList(), false));
    dialog.getButton(-1).setOnClickListener(v -> export(current, cuts.get(), true));
  }

  void export(Editing current, List<Captions.Cut> cuts, boolean movie) {
    String base = "稿定-" + System.currentTimeMillis(), content = current.captions.srt(cuts);
    if (!movie && content.isEmpty()) {
      s.notice("没有可导出的字幕");
      return;
    }
    work(
        "正在另存" + (movie ? "视频" : "字幕"),
        () -> {
          Uri result = movie ? current.render(cuts, base) : null;
          if (!content.isEmpty())
            try {
              current.saveSrt(base, content);
            } catch (Exception e) {
              if (!movie) throw new Problem("字幕保存失败");
              throw new Problem("视频已保存，字幕写入失败");
            }
          return result;
        },
        uri -> {
          AlertDialog.Builder done =
              box("导出完成")
                  .setMessage(
                      base
                          + "\n"
                          + (movie ? "视频保存到 Movies/稿定\n" : "")
                          + (content.isEmpty()
                              ? "未识别到字幕"
                              : (movie ? "配套" : "原片") + "字幕保存到 Movies/稿定"))
                  .setNegativeButton("完成", null);
          if (movie)
            done.setPositiveButton(
                "播放",
                (d, i) -> {
                  try {
                    s.startActivity(
                        new Intent(Intent.ACTION_VIEW)
                            .setDataAndType(uri, "video/mp4")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                  } catch (Exception e) {
                    s.notice("请到相册查看");
                  }
                });
          done.show();
        },
        () -> {});
  }
}
