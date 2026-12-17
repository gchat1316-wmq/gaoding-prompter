import {
  prepare,
  follow,
  recognize,
  captions,
  cuts,
  map,
  srt,
  suggest,
} from "./speech.js";
import { record, decode, save, clipName, render } from "./media.js";
const $ = (id) => document.getElementById(id),
  cam = $("camera"),
  reader = $("reader"),
  panel = $("prompt"),
  stage = $("stage");
const sample =
  "大家好，欢迎来到稿定。\n今天介绍录屏编辑。\n首先打开录制窗口。\n然后选择屏幕区域。\n最后保存视频文件。";
const stat = (t) => ($("status").textContent = t);
const get = (key, fallback) => {
  try {
    return localStorage.getItem("gd-" + key) ?? fallback;
  } catch {
    return fallback;
  }
};
const store = (key, value) => {
  try {
    localStorage.setItem("gd-" + key, value);
  } catch {
    stat("暂时无法保存设置");
  }
};
let toastTimer;
function tell(text) {
  const toast = $("toast");
  (
    Array.from(document.querySelectorAll("dialog[open]")).at(-1) ||
    document.body
  ).append(toast);
  toast.hidden = false;
  toast.textContent = text;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => (toast.hidden = true), 4200);
}
function warn(e) {
  tell(
    e?.name === "NotAllowedError"
      ? "请允许使用相机和麦克风，并在 Safari 中打开"
      : e?.message || "操作失败，请重试",
  );
}
function click(id, action) {
  $(id).onclick = async () => {
    try {
      await action();
    } catch (e) {
      warn(e);
    }
  };
}
const seconds = (t) =>
  Math.floor(t / 60)
    .toString()
    .padStart(2, "0") +
  ":" +
  Math.floor(t % 60)
    .toString()
    .padStart(2, "0");
const show = (id) => $(id).showModal();
document
  .querySelectorAll("[data-close]")
  .forEach(
    (button) => (button.onclick = () => button.closest("dialog").close()),
  );
click("help", () => show("guide"));
click("settings", () => show("styler"));
let lines = [],
  current = 0,
  speech = null,
  auto = 0,
  stream,
  recording,
  front = true,
  clock,
  wake,
  loading = false,
  working = false;
function jump(i, animate = true) {
  current = Math.max(0, Math.min(i, lines.length - 1));
  Array.from(reader.children).forEach((node, j) =>
    node.classList.toggle("active", current === j),
  );
  const selected = reader.children[current];
  if (selected)
    reader.scrollTo({
      top: selected.offsetTop - reader.offsetTop,
      behavior: animate ? "smooth" : "instant",
    });
  $("count").textContent = current + 1 + " / " + lines.length;
}
function setScript(text) {
  lines = text
    .split(/\n+|(?<=[。！？；])/u)
    .flatMap((x) => x.trim().match(/.{1,23}/gu) || [])
    .filter(Boolean);
  if (!lines.length) lines = [sample.split("\n")[0]];
  reader.replaceChildren(
    ...lines.map((line, i) => {
      const p = document.createElement("div");
      p.textContent = line;
      p.onclick = () => {
        if (auto) stopAuto();
        jump(i);
      };
      return p;
    }),
  );
  jump(0, false);
}
function fit() {
  const w = stage.clientWidth,
    h = stage.clientHeight;
  const priorVisibility = panel.style.visibility;
  panel.style.cssText =
    "left:12px;top:14px;width:" +
    (w - 24) +
    "px;height:" +
    Math.max(110, Math.min(208, h * 0.34)) +
    "px";
  panel.style.visibility = priorVisibility;
  jump(current, false);
}
function drag(id, resize) {
  const el = $(id);
  el.onpointerdown = (e) => {
    e.preventDefault();
    el.setPointerCapture(e.pointerId);
    const left = panel.offsetLeft,
      top = panel.offsetTop,
      width = panel.offsetWidth,
      height = panel.offsetHeight;
    const x = e.clientX,
      y = e.clientY;
    const clamp = (v, a, b) => Math.min(Math.max(a, v), b);
    el.onpointermove = (m) => {
      const dx = m.clientX - x,
        dy = m.clientY - y;
      if (resize) {
        panel.style.width =
          clamp(width + dx, 196, stage.clientWidth - left) + "px";
        panel.style.height =
          clamp(height + dy, 100, stage.clientHeight - top) + "px";
      } else {
        panel.style.left =
          clamp(left + dx, 0, stage.clientWidth - width) + "px";
        panel.style.top =
          clamp(top + dy, 0, stage.clientHeight - height) + "px";
      }
    };
    el.onlostpointercapture = () => {
      el.onpointermove = null;
      if (resize) jump(current, false);
    };
  };
}
drag("move", false);
drag("size", true);
for (const [id, unit, property] of [
  ["font", "px", "--fontsize"],
  ["opacity", "%", "--alpha"],
  ["speed", " 字 / 分"],
]) {
  const field = $(id);
  field.value = get(id, field.value);
  field.oninput = () => {
    $(id + "Out").textContent = field.value + unit;
    store(id, field.value);
    if (property)
      stage.style.setProperty(
        property,
        id === "font" ? field.value + "px" : field.value / 100,
      );
  };
  field.oninput();
}
setScript(get("text", sample));
fit();
new ResizeObserver(fit).observe(stage);
click("fit", fit);
click("reset", () => {
  stopAuto();
  jump(0);
});
click("write", () => {
  editingId = selected;
  stopAuto();
  stopSpeech();
  $("script").value = get("text", sample);
  show("writer");
});
click("sample", () => {
  $("script").value = sample;
});
click("saveText", () => {
  const value = $("script").value.trim();
  if (!value) return tell("请输入口播稿");
  if (!saveEntry(value)) return;
  store("text", value);
  setScript(value);
  $("writer").close();
  if (!$("desk").hidden) {
    $("search").value = "";
    home(0);
  }
});
$("writer").onclose = () => ($("secret").value = "");
click("adopt", () => {
  $("script").value = $("draft").value;
  $("draftBox").hidden = true;
  $("writer").querySelector("details").open = false;
});
click("generate", async () => {
  if (
    !$("endpoint").value.startsWith("https://") ||
    !$("topic").value.trim() ||
    !$("model").value.trim()
  )
    return tell("请填主题、完整 HTTPS 地址和模型名");
  const url = new URL($("endpoint").value);
  if (url.username || url.password) return tell("请勿在网址中填写账号或密钥");
  const key = $("secret").value;
  $("generate").disabled = true;
  $("generate").textContent = "正在写稿…";
  const ctrl = new AbortController(),
    timer = setTimeout(() => ctrl.abort(), 75000);
  try {
    const r = await fetch(url, {
      method: "POST",
      redirect: "error",
      credentials: "omit",
      referrerPolicy: "no-referrer",
      signal: ctrl.signal,
      headers: {
        "Content-Type": "application/json",
        ...(key ? { Authorization: "Bearer " + key } : {}),
      },
      body: JSON.stringify({
        model: $("model").value,
        stream: false,
        messages: [
          {
            role: "system",
            content:
              "写一段可以直接朗读的中文口播稿，短句换行，不要标题、分镜或编造事实。",
          },
          { role: "user", content: $("topic").value },
        ],
      }),
    });
    if (!r.ok) return tell("接口返回 " + r.status + "，请检查配置");
    const text = (await r.json()).choices?.[0]?.message?.content?.trim();
    if (!text || text.length > 10000) return tell("接口未返回有效短稿");
    $("draft").value = text;
    $("draftBox").hidden = false;
    $("draft").focus();
  } catch {
    tell("请检查网络和接口的浏览器跨域设置");
  } finally {
    clearTimeout(timer);
    $("generate").disabled = false;
    $("generate").textContent = "发送生成";
  }
});
function stopAuto() {
  clearTimeout(auto);
  auto = 0;
  $("play").textContent = "匀速排练";
  if (!speech) $("mode").textContent = "手动提词";
}
function startAuto() {
  function step() {
    auto = setTimeout(
      () => {
        if (current >= lines.length - 1) {
          stopAuto();
          return;
        }
        jump(current + 1);
        step();
      },
      Math.max(800, (lines[current].length * 60000) / Number($("speed").value)),
    );
  }
  stopSpeech();
  if (current === lines.length - 1) jump(0);
  $("play").textContent = "暂停滚动";
  $("mode").textContent = "匀速滚动";
  step();
}
click("play", () => (auto ? stopAuto() : startAuto()));
function stopSpeech() {
  if (!speech) return;
  const { mic, context, processor, source, recognizer } = speech;
  speech = null;
  processor.onaudioprocess = null;
  processor.disconnect();
  source.disconnect();
  recognizer.remove();
  context.close();
  if (mic !== stream) mic.getTracks().forEach((t) => t.stop());
  $("voice").classList.remove("on");
  $("mode").textContent = "手动提词";
  stat("已暂停语音跟读");
}
function lock(yes) {
  loading = yes;
  for (const i of [
    "voice",
    "write",
    "switch",
    "shutter",
    "play",
    "edit",
    "goHome",
    "moreBtn",
    "selectLens",
    "look",
    "aspect",
    "zoom",
  ])
    $(i).disabled = yes;
}
async function startSpeech() {
  stopAuto();
  lock(true);
  let mic, context;
  try {
    stat("首次加载普通话模型约 48 MB，请稍候…");
    context = new AudioContext();
    await context.resume();
    mic =
      stream || (await navigator.mediaDevices.getUserMedia({ audio: true }));
    const model = await prepare();
    if (document.hidden) throw new Error("请回到前台重新开启跟读");
    const recognizer = new model.KaldiRecognizer(context.sampleRate);
    const tracker = follow(
      lines,
      () => current,
      (i) => jump(i),
    );
    const listen = (m) => {
      if (speech?.recognizer === recognizer)
        tracker(m.result.text || m.result.partial || "");
    };
    recognizer.on("result", listen);
    recognizer.on("partialresult", listen);
    recognizer.on("error", () => {
      if (speech?.recognizer === recognizer) {
        stopSpeech();
        tell("识别中断，请重新开启");
      }
    });
    const source = context.createMediaStreamSource(mic),
      processor = context.createScriptProcessor(4096, 1, 1);
    processor.onaudioprocess = (e) => recognizer.acceptWaveform(e.inputBuffer);
    source.connect(processor);
    processor.connect(context.destination);
    speech = { mic, context, source, processor, recognizer };
    $("mode").textContent = "语音跟读";
    $("voice").classList.add("on");
    stat("正在听 · 停顿时稿子会等你");
  } catch (e) {
    if (mic && mic !== stream) mic.getTracks().forEach((t) => t.stop());
    context?.close();
    stat("可切换为匀速排练");
    throw e;
  } finally {
    lock(false);
    if (recording) live(true);
  }
}
click("voice", () => (speech ? stopSpeech() : startSpeech()));
function demo() {
  stopDraw();
  cam.srcObject = null;
  cam.src = "demo.mp4";
  cam.loop = true;
  cam.muted = true;
  cam.style.transform = "";
  cam.load();
  $("source").textContent = "演示画面";
  $("switch").querySelector("span").textContent = "打开镜头";
}
function closeCamera() {
  stopSpeech();
  stream?.getTracks().forEach((t) => t.stop());
  stream = null;
  demo();
}
async function camera(change) {
  if (!navigator.mediaDevices?.getUserMedia)
    throw new Error("请在 Safari 中通过 HTTPS 打开");
  const followAgain = !!speech;
  stopSpeech();
  if (change && stream) front = !front;
  closeCamera();
  lock(true);
  try {
    stream = await navigator.mediaDevices.getUserMedia({
      video: {
        facingMode: { ideal: front ? "user" : "environment" },
        width: { ideal: 1280 },
        height: { ideal: 720 },
        frameRate: { ideal: 30 },
      },
      audio: true,
    });
    if (document.hidden) {
      closeCamera();
      throw new Error("请返回页面打开镜头");
    }
    cam.removeAttribute("src");
    cam.srcObject = stream;
    cam.muted = true;
    cam.loop = false;
    cam.style.transform = front ? "scaleX(-1)" : "";
    await cam.play();
    startDraw();
    $("switch").querySelector("span").textContent = "切换镜头";
    $("source").textContent = front ? "前置镜头" : "后置镜头";
    stat("点红键录像 · 提词文字不会录进画面");
  } catch (e) {
    closeCamera();
    throw e;
  } finally {
    lock(false);
  }
  if (followAgain) await startSpeech();
}
click("switch", () => camera(true));
function live(yes) {
  document.body.classList.toggle("live", yes);
  $("shutter").ariaLabel = yes ? "停止录像" : "开始录像";
  for (const id of [
    "write",
    "edit",
    "switch",
    "help",
    "voice",
    "goHome",
    "moreBtn",
    "selectLens",
    "look",
    "aspect",
    "zoom",
  ])
    $(id).disabled = yes;
  $("switch").hidden = yes;
  if (!yes) {
    clearInterval(clock);
    $("time").textContent = "00:00";
    wake?.release().catch(() => {});
  }
}
function stopRecording() {
  if (recording?.recorder.state === "recording") recording.recorder.stop();
}
click("shutter", async () => {
  if (recording) {
    stopRecording();
    return;
  }
  if (!stream) await camera(false);
  if (!stream?.active) return;
  if (canvas.hidden) recording = record(stream);
  else {
    const track = canvas.captureStream(30).getVideoTracks()[0];
    try {
      recording = record(new MediaStream([track, ...stream.getAudioTracks()]));
      recording.canvasTrack = track;
    } catch (error) {
      track.stop();
      throw error;
    }
  }
  live(true);
  const start = performance.now();
  navigator.wakeLock
    ?.request("screen")
    .then((w) => {
      if (recording) wake = w;
      else w.release();
    })
    .catch(() => {});
  const capped = limited();
  stat(capped ? "录制中 · 03:00 自动保存" : "录制中 · 请保持页面在前台");
  clock = setInterval(() => {
    const t = (performance.now() - start) / 1000;
    $("time").textContent = seconds(t);
    if (capped && t >= 180) stopRecording();
  }, 250);
  try {
    const blob = await recording.result;
    openMedia(blob);
    show("editor");
    void keep(blob, "录像");
  } finally {
    recording?.canvasTrack?.stop();
    recording = null;
    live(false);
    stopAuto();
    closeCamera();
    stat("本次录制已结束，关闭网页前请保存");
  }
});
document.addEventListener("visibilitychange", () => {
  if (document.hidden) {
    stopAuto();
    stopRecording();
    if (!recording) closeCamera();
  }
});
window.addEventListener("pagehide", () => {
  stopRecording();
  closeCamera();
});
let original = null,
  url,
  pcm,
  rows = [],
  gaps = [],
  file,
  filename;
const review = $("review"),
  tools = $("tools");
function update() {
  if (!pcm) return;
  gaps = $("trim").checked ? cuts(pcm, rows, Number($("gap").value)) : [];
  const duration = pcm.length / 16000;
  $("report").textContent =
    rows.length +
    " 句 · 剪 " +
    gaps.length +
    " 处 · " +
    duration.toFixed(1) +
    " → " +
    map(duration, gaps).toFixed(1) +
    " 秒";
  file = null;
  $("outputs").hidden = true;
  $("render").textContent = gaps.length ? "生成剪后视频" : "使用原片时长";
}
function openMedia(blob) {
  if (url) URL.revokeObjectURL(url);
  original = blob;
  url = URL.createObjectURL(blob);
  review.src = url;
  review.load();
  pcm = file = null;
  rows = [];
  $("media").hidden = false;
  tools.hidden = true;
  $("outputs").hidden = true;
}
click("edit", () => {
  stopAuto();
  closeCamera();
  show("editor");
});
$("editor").onclose = () => review.pause();
$("editor").oncancel = (e) => {
  if (working) e.preventDefault();
};
click("choose", () => $("picker").click());
$("picker").onchange = (e) => {
  const file = e.target.files[0];
  if (file) {
    openMedia(file);
    if (!$("editor").open) show("editor");
    void keep(file, file.name);
  }
  e.target.value = "";
};
click("demo", async () => {
  const r = await fetch("demo.mp4");
  if (r.ok) openMedia(await r.blob());
  else tell("样片加载失败");
});
click("original", () => save(original, clipName(original)));
function busy(yes) {
  working = yes;
  $("editor")
    .querySelectorAll("button,textarea,select,input")
    .forEach((e) => (e.disabled = yes));
  review.controls = !yes;
}
function display() {
  $("cues").replaceChildren(
    ...rows.map((c) => {
      const box = document.createElement("div"),
        b = document.createElement("button"),
        field = document.createElement("textarea");
      b.textContent = seconds(c.start);
      b.onclick = () => {
        review.currentTime = c.start;
        review.play().catch(warn);
      };
      field.value = c.text;
      field.rows = 2;
      field.setAttribute("aria-label", "修改 " + b.textContent + " 字幕");
      field.oninput = () => (c.text = field.value);
      box.append(b, field);
      return box;
    }),
  );
}
click("analyze", async () => {
  if (original.size > 250 * 1024 * 1024 || review.duration > 181)
    return tell("请先选择 3 分钟、250 MB 以内的视频");
  if (rows.length && !confirm("重新识别会替换已修改的字幕，继续吗？")) return;
  busy(true);
  review.pause();
  try {
    $("analyze").textContent = "读取声音…";
    const sound = await decode(original).catch(() => {
      throw new Error("无法解码音轨，请换一段有声音的短视频");
    });
    $("analyze").textContent = "加载模型…";
    const model = await prepare();
    $("analyze").textContent = "识别中…";
    const words = await recognize(model, sound);
    pcm = sound;
    rows = captions(words, sound.length / 16000);
    tools.hidden = false;
    display();
    update();
    if (!rows.length) tell("未识别到普通话，仍可剪静音");
  } finally {
    busy(false);
    $("analyze").textContent = "生成字幕";
  }
});
$("trim").onchange = $("gap").onchange = update;
click("correct", () => {
  const script = get("text", sample);
  const changes = rows
    .map((c) => [c, suggest(c.text, script)])
    .filter(([c, t]) => c.text !== t);
  if (!changes.length)
    return tell("没有明确的近似句，请手动核对或先保存对应原稿");
  if (
    confirm(
      changes
        .slice(0, 12)
        .map(([c, t]) => c.text + "\n→ " + t)
        .join("\n\n") +
        "\n\n应用这 " +
        Math.min(12, changes.length) +
        " 处修改？",
    )
  ) {
    changes.slice(0, 12).forEach(([c, t]) => (c.text = t));
    display();
  }
});
function downloadText(cuts, name) {
  const text = srt(rows, cuts);
  if (!text) return tell("暂无字幕可保存");
  return save(
    new Blob([text], { type: "application/x-subrip" }),
    name + ".srt",
  );
}
click("srt", () => downloadText([], "稿定-原片"));
click("render", async () => {
  busy(true);
  review.pause();
  try {
    file = await render(
      original,
      pcm.length / 16000,
      gaps,
      (p) => ($("render").textContent = "保持前台 · " + p + "%"),
    );
    filename = clipName(file);
    void keep(file, "成片");
    $("outputs").hidden = false;
    $("outputs").scrollIntoView({ block: "nearest" });
  } finally {
    busy(false);
    $("render").textContent = "重新生成";
  }
});
click("movie", () => save(file, filename));
click("titles", () => downloadText(gaps, filename.split(".")[0]));
if ("serviceWorker" in navigator)
  navigator.serviceWorker.register("./worker.js").catch(() => {});

let selected = get("selected", "first"),
  editingId = selected;
function entries() {
  try {
    const saved = JSON.parse(get("library", "null"));
    if (Array.isArray(saved)) return saved;
  } catch {}
  return get("text", "") ? [{ id: "first", text: get("text", sample) }] : [];
}
function saveEntry(text) {
  const id = editingId || crypto.randomUUID();
  const rows = entries();
  const others = rows.filter((row) => row.id !== id);
  if (limited() && others.length >= 5 && !rows.some((row) => row.id === id)) {
    plans(true);
    return false;
  }
  const next = [{ id, text, date: Date.now() }, ...others];
  try {
    localStorage.setItem("gd-library", JSON.stringify(next));
  } catch {
    tell("空间不足，请复制台词备份");
    return false;
  }
  selected = id;
  store("selected", id);
  return true;
}
const limited = () => get("preview", "0") === "1";
function plans(full = false) {
  $("planHeading").textContent = full ? "已达到 5 篇台词上限" : "稿定会员";
  show("plans");
}
function profile() {
  $("preview").checked = limited();
  $("membership").hidden = !limited();
  $("planInfo").textContent = limited()
    ? "免费版每次录制 3 分钟，最多保存 5 篇台词。预览不会扣费。"
    : "关闭时不限录像时长和台词数量。";
}
$("preview").onchange = () => {
  store("preview", $("preview").checked ? "1" : "0");
  profile();
};
click("membership", () => plans());
click("guideBtn", () => show("guide"));
click("styleBtn", () => show("styler"));
click("aiText", () => {
  create("");
  $("writer").querySelector("details").open = true;
});
click("importText", () => $("textPicker").click());
click("cleanText", () => {
  const text = $("copyText")
    .value.replace(/https?:\/\/\S+/g, "")
    .trim();
  if (!text || text.length > 10000) return tell("请提供一万字以内的文案正文");
  create(text);
});
function action(label, fn) {
  const btn = document.createElement("button");
  btn.textContent = label;
  btn.onclick = fn;
  return btn;
}
function use(row) {
  selected = row.id;
  store("selected", selected);
  store("text", row.text);
  setScript(row.text);
  visibility(true);
  side(front);
  show("chooser");
}
function edit(row) {
  editingId = row.id;
  $("script").value = row.text;
  show("writer");
}
function read(row) {
  $("fullText").textContent = row.text;
  $("remove").hidden = !entries().some((r) => r.id === row.id);
  $("change").onclick = () => {
    $("reading").close();
    edit(row);
  };
  $("use").onclick = () => {
    $("reading").close();
    use(row);
  };
  $("remove").onclick = () => {
    if (!confirm("删除这篇台词？")) return;
    const next = entries().filter((r) => r.id !== row.id);
    try {
      localStorage.setItem("gd-library", JSON.stringify(next));
    } catch {
      return tell("无法删除，请重试");
    }
    if (row.id === selected) {
      selected = next[0]?.id || "first";
      const text = next[0]?.text || sample;
      store("selected", selected);
      store("text", text);
      setScript(text);
    }
    $("reading").close();
    drawEntries();
  };
  show("reading");
  $("reading").scrollTop = 0;
}
function drawEntries() {
  const list = $("entries");
  list.replaceChildren();
  const rows = entries();
  const q = $("search").value.trim().toLowerCase();
  for (const row of rows) {
    if (!row.text.toLowerCase().includes(q)) continue;
    const el = document.createElement("article"),
      heading = document.createElement("strong"),
      summary = document.createElement("span"),
      meta = document.createElement("small");
    const [title, ...rest] = row.text.split("\n");
    heading.textContent = title.slice(0, 26);
    summary.textContent = rest.join(" ").trim() || title.slice(26);
    const content = action("", () => read(row));
    content.append(heading, summary);
    meta.textContent =
      row.text.length +
      " 字" +
      (row.date
        ? "　" +
          new Date(row.date).toLocaleDateString("zh-CN", {
            month: "numeric",
            day: "numeric",
          }) +
          " " +
          new Date(row.date).toTimeString().slice(0, 5)
        : "");
    el.append(
      content,
      meta,
      action("编辑", () => edit(row)),
      action("▷ 开始提词", () => use(row)),
    );
    list.append(el);
  }
  if (!rows.length && !q) {
    const example = action("示例台词　·　轻点查看全文", () =>
      read({ id: "first", text: sample }),
    );
    example.className = "rowBtn";
    list.append(example);
  } else if (!list.childElementCount) list.textContent = "没有匹配的台词";
}
let pageIndex = 0;
function home(n) {
  pageIndex = n;
  cam.pause();
  $("desk").hidden = false;
  document.querySelector("main").inert = true;
  $("pageName").textContent = ["台词库", "视频库", "", "文案", "我的"][n];
  $("loadText").hidden = n !== 0;
  $("loadMovie").hidden = n !== 1;
  for (const i of [0, 1, 3, 4]) {
    $("page" + i).hidden = i !== n;
    $("nav" + i).setAttribute("aria-current", i === n ? "page" : "false");
  }
  $("pages").scrollTop = 0;
  clearShelf();
  if (n === 0) drawEntries();
  if (n === 1) gallery();
  if (n === 4) profile();
}
function studio() {
  clearShelf();
  $("desk").hidden = true;
  document.querySelector("main").inert = false;
  stat(
    limited()
      ? "免费单次 03:00 · 到时自动保存"
      : "拖动顶部移动提词窗 · 右下角调整大小",
  );
}
for (const n of [0, 1, 3, 4]) click("nav" + n, () => home(n));
click("nav2", () => {
  side(front);
  show("chooser");
});
click("rehearse", () => {
  $("chooser").close();
  studio();
  closeCamera();
  visibility(true);
});
click("goHome", () => {
  stopAuto();
  closeCamera();
  home(0);
});
click("browse", () => {
  $("chooser").close();
  stopAuto();
  closeCamera();
  home(0);
});
click("moreBtn", () => show("more"));
$("more").addEventListener(
  "click",
  (e) => {
    if (e.target.closest("button")) $("more").close();
  },
  true,
);
$("search").oninput = drawEntries;
function create(value) {
  if (limited() && entries().length >= 5) return plans(true);
  edit({ id: null, text: value });
}

// Keep video bytes in IndexedDB. No files are sent to a server.
function videos(mode, fn) {
  return new Promise((resolve, reject) => {
    const open = indexedDB.open("gaoding-videos", 1);
    open.onupgradeneeded = () =>
      open.result.createObjectStore("clips", { autoIncrement: true });
    open.onerror = () => reject(open.error);
    open.onsuccess = () => {
      const db = open.result;
      try {
        const tx = db.transaction("clips", mode);
        tx.onabort = () => reject(tx.error);
        const req = fn(tx.objectStore("clips"));
        tx.oncomplete = () => resolve(req.result);
      } catch (e) {
        reject(e);
      } finally {
        db.close();
      }
    };
  });
}
async function keep(blob, title) {
  try {
    const meta = { title, date: Date.now() };
    try {
      await videos("readwrite", (clips) => clips.add({ ...meta, blob }));
    } catch (error) {
      // Ephemeral WebKit stores can persist typed bytes but reject Blob objects.
      if (
        !["UnknownError", "DataCloneError", "NotSupportedError"].includes(
          error.name,
        ) ||
        blob.size > 250 * 1024 * 1024
      )
        throw error;
      const bytes = await blob.arrayBuffer();
      await videos("readwrite", (clips) =>
        clips.add({ ...meta, bytes, type: blob.type }),
      );
    }
    if (!$("desk").hidden && pageIndex === 1) gallery();
    return true;
  } catch {
    tell("视频未存入作品，请在剪辑中手动保存原片或成片。");
    return false;
  }
}
let shelfVersion = 0;
const urls = [];
function clearShelf() {
  ++shelfVersion;
  $("shelf").replaceChildren();
  urls.splice(0).forEach((u) => URL.revokeObjectURL(u));
}
async function gallery() {
  clearShelf();
  const version = shelfVersion,
    shelf = $("shelf");
  try {
    const ids = await videos("readonly", (clips) => clips.getAllKeys());
    if (version !== shelfVersion) return;
    if (!ids.length) {
      shelf.textContent = "还没有作品，拍一段视频或从手机导入。";
      return;
    }
    const more = action("加载更多", async () => {
      more.remove();
      for (let i = 0; i < 10 && ids.length; i++) {
        const id = ids.pop(),
          row = await videos("readonly", (clips) => clips.get(id));
        if (version !== shelfVersion) return;
        if (!row) continue;
        if (row.bytes) {
          row.blob = new Blob([row.bytes], { type: row.type });
          delete row.bytes;
        }
        const tile = document.createElement("div"),
          v = document.createElement("video"),
          label = document.createElement("span");
        const url = URL.createObjectURL(row.blob);
        urls.push(url);
        v.preload = "metadata";
        v.muted = true;
        v.playsInline = true;
        v.src = url + "#t=0.1";
        label.textContent = "▶";
        v.onloadedmetadata = () => {
          if (Number.isFinite(v.duration))
            label.textContent = "▶ " + seconds(v.duration);
        };
        const watch = action("", () => {
          openMedia(row.blob);
          show("editor");
        });
        watch.ariaLabel = "播放与剪辑 " + row.title;
        watch.append(v, label);
        const item = document.createElement("small");
        item.textContent =
          row.title +
          " · " +
          new Date(row.date).toLocaleDateString("zh-CN", {
            month: "numeric",
            day: "numeric",
          });
        tile.append(
          watch,
          item,
          action("移除", async () => {
            if (!confirm("从作品移除此视频？已导出到手机的文件会保留。"))
              return;
            try {
              await videos("readwrite", (clips) => clips.delete(id));
              gallery();
            } catch (e) {
              warn(e);
            }
          }),
        );
        shelf.append(tile);
      }
      if (ids.length) shelf.append(more);
    });
    await more.onclick();
  } catch {
    if (version === shelfVersion)
      shelf.textContent = "浏览器存储不可用。请及时导出视频。";
  }
}
click("loadMovie", () => $("picker").click());
click("create", () => create(""));
click("loadText", () => $("textPicker").click());
$("textPicker").onchange = async (e) => {
  const file = e.target.files[0];
  e.target.value = "";
  if (!file) return;
  try {
    if (file.size > 100000) throw Error();
    const value = await file.text();
    if (value.length > 10000) throw Error();
    create(value);
  } catch {
    tell("请选择一万字内的纯文本文件");
  }
};
function visibility(visible) {
  panel.style.visibility = visible ? "visible" : "hidden";
  $("visibility").textContent = visible ? "隐藏提词" : "显示提词";
  $("visibility").setAttribute("aria-pressed", String(visible));
  store("visible", String(visible));
}
click("visibility", () => visibility(panel.style.visibility === "hidden"));
visibility(get("visible", "true") === "true");
const canvas = $("view"),
  ctx = canvas.getContext("2d", { alpha: false }),
  soft = document.createElement("canvas"),
  skin = soft.getContext("2d");
let beauty = false,
  zoom = 1,
  renderId = 0;
function stopDraw() {
  cancelAnimationFrame(renderId);
  canvas.hidden = true;
  cam.classList.remove("feed");
}
function startDraw() {
  stopDraw();
  if (!stream || !cam.videoWidth) return;
  const sw = cam.videoWidth,
    sh = cam.videoHeight;
  if (!canvas.captureStream || !ctx || !skin) {
    $("aspect").value = "原比例";
    beauty = false;
    zoom = 1;
    updateLook();
    tell("浏览器不支持画面处理，已切换到原始镜头");
    return;
  }
  if (!beauty && zoom === 1 && $("aspect").value === "原比例") return;
  const [a, b] = $("aspect").value.split(":").map(Number);
  const target = a / b || sw / sh;
  const w = Math.min(sw, sh * target),
    h = Math.min(sh, sw / target);
  const scale = Math.min(1, 1280 / Math.max(w, h));
  canvas.width = Math.max(2, Math.round((w * scale) / 2) * 2);
  canvas.height = Math.max(2, Math.round((h * scale) / 2) * 2);
  const cw = canvas.width,
    ch = canvas.height;
  soft.width = Math.round(cw / 6);
  soft.height = Math.round(ch / 6);
  if (front) {
    ctx.translate(cw, 0);
    ctx.scale(-1, 1);
  }
  let last = -1;
  function paint() {
    if (cam.readyState >= 2 && cam.currentTime !== last) {
      last = cam.currentTime;
      const crop = [
        (sw - w / zoom) / 2,
        (sh - h / zoom) / 2,
        w / zoom,
        h / zoom,
      ];
      ctx.drawImage(cam, ...crop, 0, 0, cw, ch);
      if (beauty) {
        skin.drawImage(cam, ...crop, 0, 0, soft.width, soft.height);
        ctx.globalAlpha = 0.32;
        ctx.drawImage(soft, 0, 0, cw, ch);
        ctx.globalAlpha = 0.065;
        ctx.fillStyle = "#fff2dc";
        ctx.fillRect(0, 0, cw, ch);
        ctx.globalAlpha = 1;
      }
    }
    renderId = requestAnimationFrame(paint);
  }
  paint();
  canvas.hidden = false;
  cam.classList.add("feed");
}
function updateLook() {
  $("look").textContent = beauty ? "美颜" : "原生";
  $("look").classList.toggle("on", beauty);
  $("zoom").textContent = zoom + "×";
}
function side(isFront) {
  front = isFront;
  $("front").classList.toggle("on", front);
  $("back").classList.toggle("on", !front);
}
click("front", () => side(true));
click("back", () => side(false));
async function openLens(retouch) {
  $("chooser").close();
  studio();
  beauty = retouch;
  updateLook();
  await camera(false);
}
click("natural", () => openLens(false));
click("beauty", () => openLens(true));
click("selectLens", () => {
  side(front);
  show("chooser");
});
click("look", () => {
  beauty = !beauty;
  updateLook();
  startDraw();
});
click("zoom", () => {
  zoom = zoom === 1 ? 1.5 : zoom === 1.5 ? 2 : 1;
  updateLook();
  startDraw();
});
$("aspect").onchange = startDraw;
home(0);
