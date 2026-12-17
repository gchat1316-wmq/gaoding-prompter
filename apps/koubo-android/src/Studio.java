package studio.koubo.prompt;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.InputFilter;
import android.view.*;
import android.widget.*;
import java.util.Locale;
import java.util.function.IntConsumer;

public final class Studio extends Activity {
  static final String SAMPLE =
      "大家好，欢迎来到稿定。\n今天介绍录屏编辑。\n首先打开录制窗口。\n然后选择屏幕区域。\n接下来检查麦克风。\n调整相机画面大小。\n按下按钮开始录制。\n最后保存视频文件。";
  final Handler main = new Handler(Looper.getMainLooper());
  final int ink = 0xff0c1116,
      white = 0xfff4f7fa,
      mint = Prompt.MINT,
      muted = 0xffa8b5bc,
      card = 0xff202930,
      red = 0xffff575e;
  Lens lens;
  Library library;
  Membership membership;
  boolean limitThisTake;
  TextView visibility, format, zoomButton, raw, beauty;
  boolean cameraPage, hidden;
  volatile float zoom = 1f;
  String currentId;

  void showPrompt(boolean show) {
    hidden = !show;
    prefs.edit().putBoolean("hidden", hidden).apply();
    prompt.setContentDescription(hidden ? null : "拖顶部移动，拖右下角缩放，滑动正文定位");
    prompt.invalidate();
    visibility.setText(hidden ? "显示提词" : "隐藏提词");
    visibility.setTextColor(hidden ? mint : white);
  }

  void preset(boolean retouch) {
    looks.beauty = retouch ? prefs.getInt("lastBeauty", 46) : 0;
    looks.light = retouch ? prefs.getInt("lastLight", 20) : 0;
    if (!retouch) {
      looks.grade = looks.scene = 0;
      looks.photo = null;
    }
    looks.save(prefs);
    refresh();
  }

  void openCamera(boolean retouch, boolean front) {
    preset(retouch);
    lens.close();
    lens.clip = null;
    lens.chosen = null;
    prefs.edit().putBoolean("front", front).apply();
    cameraPage = true;
    if (!allowed(Manifest.permission.CAMERA)) {
      requestPermissions(
          new String[] {Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO}, 1);
    } else connect();
  }

  void connect() {
    if (!cameraPage || !resumed || lens.active || workshop.job != null) return;
    if (lens.clip == null) {
      if (!allowed(Manifest.permission.CAMERA)) return;
      if (lens.chosen == null)
        try {
          lens.list();
          for (int i = 0; i < lens.ids.size(); i++) {
            if (lens.labels.get(i).startsWith(prefs.getBoolean("front", true) ? "前置" : "后置")) {
              lens.chosen = lens.ids.get(i);
              break;
            }
          }
        } catch (Exception ignored) {
        }
    }
    lens.start();
  }

  void reframe(int ratio, boolean hd, int turn) {
    prefs
        .edit()
        .putInt("ratio", ratio)
        .putBoolean("fullHD", hd)
        .putInt("turn." + lens.sourceKey(), turn)
        .apply();
    lens.close();
    connect();
    refresh();
  }

  void formatMenu() {
    int ratio = prefs.getInt("ratio", lens.clip == null ? 0 : 7);
    boolean hd = prefs.getBoolean("fullHD", false);
    int turn = prefs.getInt("turn." + lens.sourceKey(), 0);
    String[] all = java.util.Arrays.copyOf(Framing.LABELS, 11);
    all[8] = "方向校正   ·   顺时针转 90°";
    all[9] = "恢复自动方向";
    all[10] = hd ? "改用 720p 源" : "优先使用 1080p 源";
    String resolution =
        lens.graph == null ? "" : lens.graph.width + " × " + lens.graph.height + "   ·   ";
    new AlertDialog.Builder(this)
        .setTitle(resolution + "校正 " + turn + "°")
        .setSingleChoiceItems(
            all,
            ratio,
            (d, i) -> {
              d.dismiss();
              reframe(
                  i < 8 ? i : ratio,
                  i == 10 ? !hd : hd,
                  i == 8 ? (turn + 90) % 360 : i == 9 ? 0 : turn);
            })
        .setNegativeButton("取消", null)
        .show();
  }

  @Override
  public void onBackPressed() {
    if (busy) {
      stop();
      return;
    }
    if (!saving) library.show(0);
  }

  Looks looks;
  TextView effects;
  Prompt prompt, overlay;
  Audio audio;
  TextView lensButton, clock, status, practice, more, replay;
  View shutter;
  boolean busy, recording, saving, voice = true, resumed, pendingFloat;
  boolean modelReady, modelError;
  long since;
  SharedPreferences prefs;
  Uri recent;
  Movie retry;
  final Workshop workshop = new Workshop(this);

  int dp(float n) {
    return Math.round(n * getResources().getDisplayMetrics().density);
  }

  GradientDrawable shape(int color, int radius) {
    GradientDrawable bg = new GradientDrawable();
    bg.setColor(color);
    bg.setCornerRadius(dp(radius));
    return bg;
  }

  TextView label(String t, int sz, int color) {
    TextView b = new TextView(this);
    b.setText(t);
    b.setTextSize(sz);
    b.setTextColor(color);
    b.setGravity(Gravity.CENTER);
    b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    b.setSingleLine();
    b.setAutoSizeTextTypeUniformWithConfiguration(
        10, sz, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
    return b;
  }

  LinearLayout row() {
    LinearLayout r = new LinearLayout(this);
    r.setGravity(Gravity.CENTER);
    return r;
  }

  TextView button(LinearLayout r, String t, Runnable action) {
    TextView b = label(t, 15, white);
    b.setBackground(shape(card, 14));
    b.setOnClickListener(v -> action.run());
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(46), 1);
    p.setMargins(dp(4), 0, dp(4), 0);
    r.addView(b, p);
    return b;
  }

  void notice(String text) {
    Toast.makeText(this, text, Toast.LENGTH_LONG).show();
  }

  @Override
  public void onCreate(Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    prefs = getSharedPreferences("take", 0);
    looks = new Looks(prefs);
    membership = new Membership(this);
    voice = prefs.getBoolean("voice", true);
    if (prefs.contains("uri")) recent = Uri.parse(prefs.getString("uri", ""));
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    getWindow().setStatusBarColor(ink);
    getWindow().setNavigationBarColor(ink);
    if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setBackgroundColor(ink);
    root.setOnApplyWindowInsetsListener(
        (v, i) -> {
          if (Build.VERSION.SDK_INT >= 30)
            v.setPadding(
                i.getSystemWindowInsetLeft(),
                i.getSystemWindowInsetTop(),
                i.getSystemWindowInsetRight(),
                i.getSystemWindowInsetBottom());
          return i;
        });
    LinearLayout top = row();
    top.setPadding(dp(10), 0, dp(10), 0);
    TextView home = label("‹ 首页", 16, mint);
    home.setOnClickListener(
        v -> {
          if (!busy && !saving) library.show(0);
        });
    top.addView(home, dp(56), dp(48));
    clock = label("00:00", 17, white);
    clock.setTypeface(Typeface.MONOSPACE);
    top.addView(clock, new LinearLayout.LayoutParams(0, dp(44), 1));
    format = button(top, "9:16", this::formatMenu);
    lensButton = button(top, "镜头  ▾", this::chooseLens);
    root.addView(top, -1, dp(62));
    FrameLayout stage = new FrameLayout(this);
    stage.setBackgroundColor(0xff182329);
    TextureView texture = new TextureView(this);
    texture.setOpaque(false);
    stage.addView(texture, -1, -1);
    lens = new Lens(this, texture);
    prompt = new Prompt(this, false);
    stage.addView(prompt, new FrameLayout.LayoutParams(-1, dp(260)));
    stage.addOnLayoutChangeListener(
        (v, l, t, r, b, ol, ot, or, ob) -> {
          if (r - l == or - ol && b - t == ob - ot) return;
          int w = Math.min(r - l, prefs.getInt("w", r - l - dp(24)));
          int h = Math.min(b - t, prefs.getInt("h", Math.min(dp(284), (b - t) * 3 / 5)));
          FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h);
          lp.leftMargin = Math.min(r - l - w, prefs.getInt("x", dp(12)));
          lp.topMargin = Math.min(b - t - h, prefs.getInt("y", dp(16)));
          prompt.setLayoutParams(lp);
        });
    root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));
    LinearLayout bar = row();
    bar.setPadding(dp(6), 0, dp(6), 0);
    visibility = button(bar, "隐藏提词", () -> showPrompt(hidden));
    raw = button(bar, "原生", () -> preset(false));
    beauty = button(bar, "美颜", () -> preset(true));
    effects = button(bar, "滤镜", this::appearance);
    zoomButton =
        button(
            bar,
            "1×",
            () -> {
              zoom = zoom == 1 ? 1.5f : zoom == 1.5f ? 2 : 1;
              zoomButton.setText(zoom == 1 ? "1×" : zoom == 2 ? "2×" : "1.5×");
            });
    root.addView(bar, -1, dp(50));
    showPrompt(!prefs.getBoolean("hidden", false));
    status = label("", 13, muted);
    root.addView(status, -1, dp(26));
    more =
        button(
            top,
            "•••",
            () -> {
              new AlertDialog.Builder(this)
                  .setTitle("更多")
                  .setItems(
                      new String[] {
                        "查看与编辑台词",
                        "提词样式",
                        voice ? "改为匀速提词" : "改为语音跟读",
                        "滤镜与背景",
                        overlay == null ? "悬浮提词" : "收起悬浮窗",
                        "字幕与剪辑"
                      },
                      (d, i) -> {
                        switch (i) {
                          case 0:
                            library.read(currentId, prompt.text);
                            break;
                          case 1:
                            options();
                            break;
                          case 2:
                            voice = !voice;
                            prefs.edit().putBoolean("voice", voice).apply();
                            refresh();
                            break;
                          case 3:
                            appearance();
                            break;
                          case 4:
                            floatMode();
                            break;
                          case 5:
                            workshop.menu();
                            break;
                        }
                      })
                  .show();
            });
    more.setContentDescription("更多");
    LinearLayout actions = row();
    actions.setPadding(dp(14), 0, dp(14), 0);
    practice =
        button(
            actions,
            "排练",
            () -> {
              if (recording && lens.started) {
                if (audio != null) audio.reset();
                prompt.play(!prompt.run, prompt.voice);
                refresh();
              } else if (busy && !recording) stop();
              else begin(false);
            });
    shutter =
        new View(this) {
          final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

          protected void onDraw(Canvas c) {
            float x = getWidth() / 2f, y = getHeight() / 2f;
            p.setColor(white);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(3));
            c.drawCircle(x, y, dp(34), p);
            p.setColor(red);
            p.setStyle(Paint.Style.FILL);
            if (recording)
              c.drawRoundRect(x - dp(14), y - dp(14), x + dp(14), y + dp(14), dp(5), dp(5), p);
            else c.drawCircle(x, y, dp(28), p);
          }
        };
    shutter.setOnClickListener(
        v -> {
          if (recording) stop();
          else begin(true);
        });
    actions.addView(shutter, dp(116), dp(86));
    replay =
        button(
            actions,
            "作品",
            () -> {
              if (retry != null) workshop.menu();
              else library.show(1);
            });
    root.addView(actions, -1, dp(88));
    setContentView(root);
    library = new Library(this);
    currentId = prefs.getString("currentId", "default");
    library.seed();
    library.start();
    refresh();
    new Thread(
            () -> {
              try {
                Audio.load(getApplicationContext());
                main.post(
                    () -> {
                      modelReady = true;
                      refresh();
                    });
              } catch (Exception | LinkageError e) {
                main.post(
                    () -> {
                      modelError = true;
                      voice = false;
                      refresh();
                    });
              }
            },
            "load-vosk")
        .start();
  }

  boolean allowed(String perm) {
    return checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED;
  }

  void refresh() {
    if (isDestroyed()) return;
    boolean idle = !busy && !saving;
    for (TextView t : new TextView[] {more, lensButton, replay, effects, format, raw, beauty}) {
      t.setEnabled(idle);
      t.setAlpha(idle ? 1f : .4f);
    }
    boolean retouch = looks.beauty + looks.light > 0;
    beauty.setTextColor(retouch ? mint : white);
    raw.setTextColor(!retouch && looks.grade == 0 && looks.scene == 0 ? mint : white);
    format.setText(Framing.LABELS[prefs.getInt("ratio", lens.clip == null ? 0 : 7)] + " ▾");
    practice.setText(recording ? (prompt.run ? "暂停提词" : "继续提词") : busy ? "结束排练" : "排练");
    replay.setText(retry != null ? "重试保存" : "作品");
    practice.setEnabled((!recording || lens.started) && !saving);
    practice.setAlpha(practice.isEnabled() ? 1 : .4f);
    shutter.setContentDescription(recording ? "停止录像" : "开始录像");
    shutter.setEnabled(!saving && (!busy || recording));
    shutter.setAlpha(shutter.isEnabled() ? 1 : .4f);
    shutter.invalidate();
    if (!busy) {
      clock.setText("00:00");
      clock.setTextColor(white);
      prompt.voice = voice;
      prompt.invalidate();
    }
    status.setText(
        saving
            ? "正在合成声音与画面，请稍候"
            : busy
                ? (recording
                    ? (lens.started ? limitThisTake ? "录制中  ·  03:00 自动保存" : "录制中" : "正在准备麦克风与镜头…")
                    : "排练中  ·  不保存音视频")
                : modelError
                    ? "语音模型不可用，请使用匀速滚动"
                    : voice && !modelReady
                        ? "正在加载本地中文模型…"
                        : lens.clip == null && !allowed(Manifest.permission.CAMERA)
                            ? "点击镜头授权相机，或直接排练"
                            : (voice ? "语音跟读" : "匀速提词")
                                + (membership.limited() ? "  ·  免费单次 03:00" : ""));
  }

  void chooseLens() {
    boolean permitted = allowed(Manifest.permission.CAMERA);
    try {
      if (permitted) lens.list();
    } catch (Exception ex) {
      notice("暂时无法读取镜头列表");
    }
    java.util.ArrayList<String> items = new java.util.ArrayList<>();
    if (permitted) items.addAll(lens.labels);
    else items.add("允许相机访问");
    final int count = items.size();
    items.add("本地视频  ·  循环播放");
    items.add("演示镜头  ·  试用画面效果");
    if (allowed(Manifest.permission.INTERNET)) items.add("局域网  ·  MJPEG 实时画面");
    new AlertDialog.Builder(this)
        .setTitle("镜头与视频源")
        .setItems(
            items.toArray(new String[0]),
            (d, i) -> {
              if (i == count) pickMedia(false);
              else if (i == count + 1) videoSource(Uri.parse("demo:portrait"));
              else if (i == count + 2) networkSource();
              else if (!permitted) requestPermissions(new String[] {Manifest.permission.CAMERA}, 2);
              else {
                lens.close();
                lens.clip = null;
                lens.chosen = lens.ids.get(i);
                connect();
              }
            })
        .setNegativeButton("取消", null)
        .show();
  }

  void networkSource() {
    EditText field = new EditText(this);
    field.setSingleLine(true);
    field.setHint("http://192.168.1.8:8080/video");
    field.setInputType(
        android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
    new AlertDialog.Builder(this)
        .setTitle("连接局域网相机")
        .setView(field)
        .setMessage("仅支持本机或私有 IPv4 地址。HTTP 画面未加密，请使用可信网络。声音取自本机麦克风。")
        .setNegativeButton("取消", null)
        .setPositiveButton(
            "连接",
            (d, i) -> {
              String s = field.getText().toString().trim();
              if (LocalFeed.valid(s)) videoSource(Uri.parse(s));
              else notice("请填写局域网 HTTP 视频地址");
            })
        .show();
  }

  void videoSource(Uri uri) {
    lens.close();
    lens.clip = uri;
    connect();
    if (!"http".equals(uri.getScheme())) notice("录像时从头循环，仅录麦克风声音");
  }

  void pickMedia(boolean image) {
    pickMedia(image, image ? 71 : 72);
  }

  void pickMedia(boolean image, int code) {
    try {
      Intent i =
          new Intent(Intent.ACTION_OPEN_DOCUMENT)
              .addCategory(Intent.CATEGORY_OPENABLE)
              .setType(image ? "image/*" : "video/*")
              .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
      startActivityForResult(i, code);
    } catch (ActivityNotFoundException ex) {
      notice("没有可用的文件选择器");
    }
  }

  @Override
  protected void onActivityResult(int code, int result, Intent data) {
    super.onActivityResult(code, result, data);
    if (result != RESULT_OK || data == null || data.getData() == null) return;
    Uri uri = data.getData();
    if (!"content".equals(uri.getScheme())) {
      notice("请选择本地媒体文件");
      return;
    }
    if (code >= 81 && code <= 83) {
      library.importSource(uri, code);
      return;
    }
    if (code == 84) {
      library.videos.remember(uri);
      return;
    }
    if (code == 73) {
      workshop.open(uri);
      return;
    }
    if (code == 72) {
      videoSource(uri);
      return;
    }
    if (code != 71) return;
    new Thread(
            () -> {
              try {
                Bitmap photo =
                    ImageDecoder.decodeBitmap(
                        ImageDecoder.createSource(getContentResolver(), uri),
                        (decoder, info, src) -> {
                          android.util.Size size = info.getSize();
                          float scale =
                              Math.min(1f, 1600f / Math.max(size.getWidth(), size.getHeight()));
                          decoder.setTargetSize(
                              Math.max(1, Math.round(scale * size.getWidth())),
                              Math.max(1, Math.round(scale * size.getHeight())));
                          decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                        });
                main.post(
                    () -> {
                      if (isDestroyed() || busy) return;
                      looks.photo = photo;
                      looks.scene = 4;
                      looks.save(prefs);
                      notice("已应用照片背景，本次使用有效");
                    });
              } catch (Exception ex) {
                main.post(() -> notice("该图片无法读取"));
              }
            },
            "background-photo")
        .start();
  }

  void choices(LinearLayout col, String[] names, int active, IntConsumer select) {
    LinearLayout buttons = row();
    col.addView(buttons, -1, dp(52));
    for (int i = 0; i < names.length; i++) {
      int idx = i;
      TextView b =
          button(
              buttons,
              names[i],
              () -> {
                select.accept(idx);
                for (int j = 0; j < buttons.getChildCount(); j++) {
                  TextView item = (TextView) buttons.getChildAt(j);
                  item.setBackground(shape(j == idx ? mint : card, 12));
                  item.setTextColor(j == idx ? ink : white);
                }
              });
      if (i == active) {
        b.setBackground(shape(mint, 12));
        b.setTextColor(ink);
      }
    }
  }

  void appearance() {
    Dialog sheet = new Dialog(this, android.R.style.Theme_Material_Dialog_NoActionBar);
    LinearLayout col = row();
    col.setOrientation(LinearLayout.VERTICAL);
    col.setBackground(shape(ink, 22));
    col.setPadding(dp(10), dp(12), dp(10), dp(16));
    LinearLayout panel = row();
    panel.setOrientation(LinearLayout.VERTICAL);
    IntConsumer tab =
        index -> {
          panel.removeAllViews();
          if (index == 0) {
            slider(panel, "磨皮", 0, 100, looks.beauty, v -> looks.beauty = v);
            slider(panel, "提亮", 0, 100, looks.light, v -> looks.light = v);
          } else if (index == 1) {
            choices(panel, Looks.GRADES, looks.grade, v -> looks.grade = v);
            slider(panel, "滤镜强度", 0, 100, looks.amount, v -> looks.amount = v);
          } else {
            choices(
                panel,
                Looks.SCENES,
                looks.scene,
                v -> {
                  if (v == 4) {
                    sheet.dismiss();
                    pickMedia(true);
                  } else looks.scene = v;
                });
            panel.addView(label("人像分割在本机运行，照片背景仅限本次", 13, muted), -1, dp(50));
          }
        };
    choices(col, new String[] {"美颜", "滤镜", "背景"}, 0, tab);
    col.addView(panel, -1, dp(174));
    tab.accept(0);
    LinearLayout foot = row();
    button(
        foot,
        "还原",
        () -> {
          looks.beauty = looks.light = looks.scene = looks.grade = 0;
          looks.amount = 75;
          looks.mirror = false;
          looks.photo = null;
          sheet.dismiss();
        });
    TextView mirror = button(foot, "镜像", () -> {});
    mirror.setTextColor(looks.mirror ? mint : white);
    mirror.setOnClickListener(
        v -> {
          looks.mirror = !looks.mirror;
          mirror.setTextColor(looks.mirror ? mint : white);
        });
    button(foot, "完成", sheet::dismiss).setTextColor(mint);
    col.addView(foot, -1, dp(50));
    sheet.setContentView(col);
    prompt.setVisibility(View.INVISIBLE);
    sheet.setOnDismissListener(
        d -> {
          prompt.setVisibility(View.VISIBLE);
          if (looks.beauty + looks.light > 0)
            prefs
                .edit()
                .putInt("lastBeauty", looks.beauty)
                .putInt("lastLight", looks.light)
                .apply();
          looks.save(prefs);
          refresh();
        });
    Window w = sheet.getWindow();
    w.setGravity(Gravity.BOTTOM);
    w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
    w.setDimAmount(0f);
    sheet.show();
    w.setLayout(-1, -2);
  }

  void begin(boolean film) {
    if (busy || saving) return;
    if (voice && !modelReady) {
      notice("请等待中文模型，或切换匀速滚动");
      return;
    }
    if ((film || voice) && !allowed(Manifest.permission.RECORD_AUDIO)) {
      requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, 3);
      return;
    }
    if (film && !lens.ready) {
      chooseLens();
      return;
    }
    if (film && retry != null) {
      retrySave();
      return;
    }
    dismissFloat();
    busy = true;
    recording = film;
    refresh();
    try {
      if (film) lens.movie = new Movie(this, 0);
      beginAudio(film ? lens.movie : null);
    } catch (Exception e) {
      interrupt("麦克风启动失败");
    }
  }

  void beginAudio(Movie file) throws Exception {
    if (recording || voice) {
      audio = new Audio();
      audio.start(
          getApplicationContext(),
          file,
          voice
              ? (s, complete) -> {
                if (s == null) {
                  prompt.play(false, true);
                  notice("识别已暂停，可手动滑动定位");
                  refresh();
                } else prompt.listen(s, complete);
              }
              : null,
          () -> {
            if (recording && lens.active) lens.record();
          },
          () -> interrupt("录音发生错误"));
    }
    if (file == null) startClock();
    else {
      Audio current = audio;
      main.postDelayed(
          () -> {
            if (current == audio && recording && !lens.started) interrupt("启动超时，请重新选择镜头");
          },
          7000);
    }
  }

  void startClock() {
    if (audio != null) audio.armed = true;
    limitThisTake = membership.limited();
    since = SystemClock.elapsedRealtime();
    prompt.play(true, voice);
    refresh();
    main.removeCallbacks(timer);
    timer.run();
  }

  final Runnable timer =
      new Runnable() {
        public void run() {
          if (!busy) return;
          long n = (SystemClock.elapsedRealtime() - since) / 1000;
          if (Limits.expired(limitThisTake, recording, SystemClock.elapsedRealtime() - since)) {
            stop();
            notice("已到 3 分钟，正在保存本次录像");
            return;
          }
          clock.setText(String.format(Locale.ROOT, "%02d:%02d", n / 60, n % 60));
          clock.setTextColor(recording ? red : mint);
          long delay = 250;
          if (limitThisTake && recording)
            delay =
                Math.min(
                    delay, Math.max(1, Limits.RECORD_MS - (SystemClock.elapsedRealtime() - since)));
          main.postDelayed(this, delay);
        }
      };

  void interrupt(String message) {
    if (busy) stop();
    if (message != null) notice(message);
  }

  void stop() {
    if (!busy) return;
    boolean film = recording;
    busy = false;
    recording = false;
    prompt.play(false, voice);
    main.removeCallbacks(timer);
    Movie take = lens.movie;
    if (film) lens.stopFrames();
    Movie movie = film ? lens.finish() : null;
    if (audio != null) {
      audio.stop();
      audio = null;
    }
    if (film) {
      if (movie == null && take != null) take.clear();
      if (movie != null) {
        export(movie);
      } else notice("没有保存视频，请确保录制至少两秒");
    }
    refresh();
  }

  void export(Movie movie) {
    saving = true;
    new Thread(
            () -> {
              try {
                Uri uri = movie.save(getApplicationContext());
                movie.clear();
                prefs.edit().putString("uri", uri.toString()).apply();
                main.post(
                    () -> {
                      recent = uri;
                      retry = null;
                      notice("已保存到相册 · Movies/稿定");
                    });
              } catch (Exception e) {
                main.post(
                    () -> {
                      retry = movie;
                      notice("保存失败，已暂存。请检查剩余空间再点重试保存");
                    });
              } finally {

                main.post(
                    () -> {
                      saving = false;
                      refresh();
                    });
              }
            },
            "export-mp4")
        .start();
  }

  void retrySave() {
    new AlertDialog.Builder(this)
        .setTitle("上一段视频尚未保存")
        .setMessage("录像暂存在本机缓存。请先检查存储空间，然后重试。")
        .setPositiveButton(
            "重试保存",
            (d, i) -> {
              export(retry);
              refresh();
            })
        .setNeutralButton(
            "丢弃此段",
            (d, i) -> {
              retry.clear();
              retry = null;
              refresh();
            })
        .setNegativeButton("取消", null)
        .show();
  }

  void watch() {
    if (retry != null) {
      retrySave();
      return;
    }
    if (recent == null) {
      notice("录制完成后，可以在这里回看最近一条");
      return;
    }
    try {
      startActivity(
          new Intent(Intent.ACTION_VIEW)
              .setDataAndType(recent, "video/mp4")
              .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
    } catch (Exception e) {
      notice("请到相册的稿定目录查看");
    }
  }

  void write() {
    write(currentId, prompt.text);
  }

  void write(String id, String initial) {
    if (!library.canSave(id)) return;
    AlertDialog.Builder builder =
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert);
    EditText field = new EditText(builder.getContext());
    field.setMinLines(8);
    field.setMaxLines(15);
    field.setTextSize(19);
    field.setGravity(Gravity.TOP);
    field.setFilters(new InputFilter[] {new InputFilter.LengthFilter(20000)});
    field.setText(initial);
    field.setPadding(dp(24), dp(12), dp(24), dp(12));
    LinearLayout container = new LinearLayout(this);
    container.setOrientation(LinearLayout.VERTICAL);
    container.addView(field);
    TextView clear = label("清空编辑区", 14, library.dim);
    clear.setOnClickListener(v -> field.setText(""));
    container.addView(clear, -1, dp(40));
    AlertDialog editor =
        builder
            .setTitle("口播稿")
            .setView(container)
            .setNegativeButton("取消", null)
            .setNeutralButton(allowed(Manifest.permission.INTERNET) ? "AI 写稿" : "提纲模板", null)
            .setPositiveButton("保存", null)
            .create();
    editor.show();
    editor
        .getButton(AlertDialog.BUTTON_POSITIVE)
        .setOnClickListener(
            v -> {
              String text = field.getText().toString().trim();
              if (text.isEmpty()) {
                field.setError("请填写台词");
                return;
              }
              if (!library.canSave(id)) return;
              library.save(id, text);
              editor.dismiss();
            });
    editor.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> workshop.drafting(field));
  }

  void slider(LinearLayout col, String title, int min, int max, int initial, IntConsumer consumer) {
    TextView t = label(title + "   " + initial, 16, white);
    col.addView(t, -1, dp(38));
    SeekBar bar = new SeekBar(this);
    bar.setMin(min);
    bar.setMax(max);
    bar.setProgress(initial);
    col.addView(bar, -1, dp(44));
    bar.setOnSeekBarChangeListener(
        new SeekBar.OnSeekBarChangeListener() {
          public void onProgressChanged(SeekBar b, int v, boolean user) {
            t.setText(title + "   " + v);
            consumer.accept(v);
          }

          public void onStartTrackingTouch(SeekBar b) {}

          public void onStopTrackingTouch(SeekBar b) {}
        });
  }

  void options() {
    LinearLayout col = row();
    col.setOrientation(LinearLayout.VERTICAL);
    col.setPadding(dp(16), 0, dp(16), dp(12));
    slider(
        col,
        "字号",
        16,
        46,
        (int) prompt.font,
        n -> {
          prompt.font = n;
          prompt.layoutText();
        });
    slider(
        col,
        "背景不透明度 %",
        0,
        100,
        prompt.opacity,
        n -> {
          prompt.opacity = n;
          prompt.invalidate();
        });
    slider(col, "匀速模式速度", 5, 80, (int) prompt.speed, n -> prompt.speed = n);
    new AlertDialog.Builder(this)
        .setTitle("提词样式")
        .setView(col)
        .setPositiveButton("完成", null)
        .setOnDismissListener(
            d ->
                prefs
                    .edit()
                    .putInt("font", (int) prompt.font)
                    .putInt("alpha", prompt.opacity)
                    .putInt("speed", (int) prompt.speed)
                    .apply())
        .show();
  }

  void floatMode() {
    if (overlay != null) {
      dismissFloat();
      return;
    }
    new AlertDialog.Builder(this)
        .setTitle("在其他相机上方读稿")
        .setMessage("开启后自行切换到其他相机。悬浮窗使用匀速滚动，麦克风留给录像应用。录屏或直播时请先试录，确认画面中是否包含稿件。")
        .setPositiveButton(
            "开启悬浮窗",
            (d, i) -> {
              if (Settings.canDrawOverlays(this)) showFloat();
              else
                try {
                  pendingFloat = true;
                  startActivity(
                      new Intent(
                          Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                          Uri.parse("package:" + getPackageName())));
                } catch (Exception ex) {
                  pendingFloat = false;
                  notice("请在系统设置中允许显示在其他应用上层");
                }
            })
        .setNegativeButton("取消", null)
        .show();
  }

  void showFloat() {
    if (overlay != null) return;
    Prompt p = new Prompt(this, true);
    WindowManager.LayoutParams wp =
        new WindowManager.LayoutParams(
            getResources().getDisplayMetrics().widthPixels - dp(28),
            dp(224),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT);
    wp.gravity = Gravity.TOP | Gravity.LEFT;
    wp.x = dp(14);
    wp.y = dp(70);
    try {
      getWindowManager().addView(p, wp);
      overlay = p;
      moveTaskToBack(true);
    } catch (Exception ex) {
      notice("系统未允许开启悬浮窗");
    }
  }

  void dismissFloat() {
    if (overlay != null) {
      overlay.play(false, false);
      getWindowManager().removeView(overlay);
      overlay = null;
    }
  }

  @Override
  protected void onResume() {
    super.onResume();
    resumed = true;
    if (!cameraPage && library.screen == null) library.start();
    if (pendingFloat) {
      pendingFloat = false;
      if (Settings.canDrawOverlays(this)) {
        showFloat();
        return;
      }
    }
    if (overlay != null) dismissFloat();
    connect();
    refresh();
  }

  @Override
  public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
    super.onRequestPermissionsResult(code, perms, results);
    connect();
    refresh();
  }

  @Override
  protected void onPause() {
    resumed = false;
    stop();
    lens.close();
    super.onPause();
  }

  @Override
  protected void onDestroy() {
    dismissFloat();
    if (workshop.job != null) workshop.close();
    library.videos.io.shutdownNow();
    super.onDestroy();
  }
}
