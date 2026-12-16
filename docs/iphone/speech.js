const plain = (s) =>
  s
    .normalize("NFKC")
    .toLowerCase()
    .replace(/[^\p{L}\p{N}]/gu, "");
let engine, loading;
export function prepare() {
  if (engine) return Promise.resolve(engine);
  if (!loading)
    loading = new Promise((resolve, reject) => {
      let instance;
      const timer = setTimeout(fail, 150000);
      function fail() {
        clearTimeout(timer);
        instance?.terminate();
        reject(new Error("中文模型加载失败，请检查网络后重试"));
      }
      function start() {
        try {
          instance = new window.Vosk.Model(
            new URL("lib/mandarin.tar.gz", location.href).href,
            -1,
          );
          instance.on("error", () => {
            if (!instance.ready) fail();
          });
          instance.on("load", (event) => {
            if (!event.result) return fail();
            clearTimeout(timer);
            engine = instance;
            resolve(engine);
          });
        } catch {
          fail();
        }
      }
      if (window.Vosk) start();
      else {
        const s = document.createElement("script");
        s.src = "./lib/vosk.js";
        s.onload = start;
        s.onerror = fail;
        document.head.append(s);
      }
    }).finally(() => (loading = null));
  return loading;
}
export function follow(lines, at, move) {
  const keys = lines.map(plain);
  let prev = "",
    candidate = -1,
    since = 0;
  return (text) => {
    const heard = plain(text).slice(-20);
    if (!heard || heard === prev) return;
    prev = heard;
    let current = at(),
      index = current,
      best = 0;
    for (
      let i = Math.max(0, current - 5);
      i < Math.min(current + 7, keys.length);
      i++
    ) {
      const line = keys[i];
      const hay = (keys[i - 1] || "").slice(-16) + line;
      const before = hay.length - line.length;
      for (
        let length = Math.min(heard.length, hay.length, 16);
        length >= 3;
        length--
      ) {
        const part = heard.slice(-length);
        let found = false;
        for (
          let j = Math.max(0, before - length + 2);
          j + length <= hay.length;
          j++
        ) {
          let errors = 0;
          for (let k = 0; k < length; k++) if (hay[j + k] !== part[k]) errors++;
          if (errors > Math.floor(length / 5)) continue;
          const score = length - errors * 1.6 - Math.abs(i - current) * 0.12;
          if (score > best) {
            best = score;
            index = i;
          }
          found = true;
        }
        if (found) break;
      }
    }
    const now = performance.now();
    if (index === current) {
      candidate = -1;
      return;
    }
    if (
      (index === current + 1 && best >= 2.8) ||
      (candidate === index && now - since < 2200 && best >= 3.4)
    ) {
      move(index);
      candidate = -1;
    } else {
      candidate = index;
      since = now;
    }
  };
}
export function recognize(model, pcm) {
  const r = new model.KaldiRecognizer(16000);
  return new Promise((resolve, reject) => {
    const words = [];
    let pos = 0,
      ended = false;
    let timeout;
    function finish(err) {
      clearTimeout(timeout);
      r.remove();
      if (err) reject(new Error("识别中断，请尝试更短的视频"));
      else resolve(words);
    }
    function next() {
      clearTimeout(timeout);
      timeout = setTimeout(() => finish(true), 45000);
      if (pos >= pcm.length) {
        ended = true;
        r.retrieveFinalResult();
        return;
      }
      r.acceptWaveformFloat(pcm.subarray(pos, pos + 16000), 16000);
      pos += 16000;
    }
    r.on("partialresult", next);
    r.on("result", (m) => {
      words.push(...(m.result.result || []));
      if (ended) finish(false);
      else next();
    });
    r.on("error", () => finish(true));
    r.setWords(true);
    next();
  });
}
export function captions(words, seconds) {
  const lines = [];
  for (const w of words) {
    const last = lines.at(-1);
    if (
      !last ||
      w.start - last.end >= 0.42 ||
      w.end - last.start > 4.8 ||
      last.text.length + w.word.length > 17
    ) {
      lines.push({ start: w.start, end: w.end, text: w.word });
    } else {
      last.text += w.word;
      last.end = w.end;
    }
  }
  lines.forEach((c, i) => {
    c.end = Math.min(
      seconds,
      lines[i + 1]?.start ?? seconds,
      Math.max(c.start + 0.45, c.end + 0.13),
    );
  });
  return lines.filter((c) => c.end > c.start);
}
export function cuts(pcm, cues, minimum = 0.9) {
  const out = [];
  let first = 0,
    active = 0,
    k = 0;
  for (let i = 0; i <= pcm.length; i += 320) {
    const t = i / 16000;
    while (k < cues.length && cues[k].end <= t) k++;
    let power = 0;
    for (let j = i; j < i + 320 && j < pcm.length; j++)
      power += pcm[j] * pcm[j];
    if (
      i + 320 < pcm.length &&
      power < 0.032 &&
      (!cues[k] || cues[k].start >= t + 0.02)
    )
      continue;
    if (t - first >= minimum - 0.001) out.push([first + 0.2, t - 0.2]);
    if (power >= 0.032) active++;
    first = t + 0.02;
  }
  return active >= 8 ? out : [];
}
export function map(t, gaps) {
  return gaps.reduce((x, [a, b]) => x - Math.max(0, Math.min(t, b) - a), t);
}
export function srt(lines, gaps = []) {
  const stamp = (t) =>
    new Date(Math.round(map(t, gaps) * 1000))
      .toISOString()
      .slice(11, 23)
      .replace(".", ",");
  return lines
    .filter((c) => c.text.trim())
    .map(
      (c, i) =>
        [
          i + 1,
          stamp(c.start) + " --> " + stamp(c.end),
          c.text.trim().replace(/[\r\n]+/g, " "),
        ].join("\n") + "\n\n",
    )
    .join("");
}
export function suggest(text, script) {
  const ref = script.replace(/[^\p{L}\p{N}]/gu, "");
  const n = text.length;
  if (n < 5 || n > 24 || ref.includes(text)) return text;
  let best = Math.min(3, Math.floor(n / 4)) + 1,
    match = text;
  for (let i = 0; i + n <= ref.length; i++) {
    let dist = 0;
    for (let j = 0; j < n && dist <= best; j++) {
      if (text[j] !== ref[j + i])
        dist += /[0-9一二三四五六七八九零十百千万亿点两]/.test(
          text[j] + ref[j + i],
        )
          ? 10
          : 1;
    }
    if (dist < best) {
      match = ref.slice(i, i + n);
      best = dist;
    } else if (dist === best && match !== ref.slice(i, i + n)) match = text;
  }
  return match;
}
