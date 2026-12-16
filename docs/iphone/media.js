export const recorderFor = (stream) => {
  if (!window.MediaRecorder)
    throw new Error("此浏览器不支持录像，请升级 Safari");
  const mimeType = [
    "video/mp4",
    "video/webm;codecs=vp8,opus",
    "video/webm",
  ].find((t) => MediaRecorder.isTypeSupported(t));
  return new MediaRecorder(stream, mimeType ? { mimeType } : {});
};
export function record(stream) {
  const recorder = recorderFor(stream),
    chunks = [];
  const result = new Promise((resolve, reject) => {
    recorder.ondataavailable = (e) => {
      if (e.data.size) chunks.push(e.data);
    };
    recorder.onerror = () =>
      reject(new Error("录像中断，请检查权限和剩余空间"));
    recorder.onstop = () =>
      chunks.length
        ? resolve(
            new Blob(chunks, { type: chunks[0].type || recorder.mimeType }),
          )
        : reject(new Error("没有录到画面，请再试一次"));
  });
  recorder.start(1000);
  return { recorder, result };
}
export async function decode(blob) {
  async function read(file) {
    return new OfflineAudioContext(1, 16000, 16000).decodeAudioData(
      await file.arrayBuffer(),
    );
  }
  let audio;
  try {
    audio = await read(blob);
  } catch {
    audio = await read(await remuxAudio(blob));
  }
  if (audio.duration > 181) throw new Error("请使用三分钟内的片段");
  const pcm = audio.getChannelData(0);
  if (audio.numberOfChannels > 1) {
    const right = audio.getChannelData(1);
    for (let i = 0; i < pcm.length; i++) pcm[i] = (pcm[i] + right[i]) / 2;
  }
  return pcm;
}
export async function save(blob, name) {
  const file = new File([blob], name, { type: blob.type.split(";")[0] });
  if (navigator.canShare?.({ files: [file] })) {
    try {
      return await navigator.share({ files: [file] });
    } catch (e) {
      if (e.name === "AbortError") return;
    }
  }
  const url = URL.createObjectURL(file);
  const a = document.createElement("a");
  a.href = url;
  a.download = name;
  document.body.append(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 60000);
}
export function clipName(blob) {
  return "稿定-" + Date.now() + (blob.type.includes("webm") ? ".webm" : ".mp4");
}
async function remuxAudio(blob) {
  const m = await import("./lib/media-codecs.js");
  const input = new m.Input({
    source: new m.BlobSource(blob),
    formats: m.ALL_FORMATS,
  });
  try {
    const a = await input.getPrimaryAudioTrack();
    if (a?.codec !== "aac") throw new Error("需要 AAC 音轨");
    const output = new m.Output({
      target: new m.BufferTarget(),
      format: new m.Mp4OutputFormat({ fastStart: "in-memory" }),
    });
    const source = new m.EncodedAudioPacketSource(a.codec);
    output.addAudioTrack(source);
    await output.start();
    const decoderConfig = await a.getDecoderConfig();
    for await (const packet of new m.EncodedPacketSink(a).packets())
      if (packet.timestamp >= 0) await source.add(packet, { decoderConfig });
    await output.finalize();
    return new Blob([output.target.buffer], { type: "audio/mp4" });
  } finally {
    input.dispose();
  }
}
export async function render(blob, duration, gaps, report) {
  if (!gaps.length) return blob;
  if (!window.VideoEncoder || !window.VideoDecoder)
    throw new Error("此设备不支持视频剪切，请升级 Safari 或保存原片与原片字幕");
  const m = await import("./lib/media-codecs.js");
  const input = new m.Input({
    source: new m.BlobSource(blob),
    formats: m.ALL_FORMATS,
  });
  const output = new m.Output({
    target: new m.BufferTarget(),
    format: new m.Mp4OutputFormat({ fastStart: "in-memory" }),
  });
  try {
    const a = await input.getPrimaryAudioTrack(),
      v = await input.getPrimaryVideoTrack();
    if (a?.codec !== "aac" || !v)
      throw new Error("剪切需要有 AAC 声音的 MP4 或 MOV");
    const audio = new m.EncodedAudioPacketSource(a.codec);
    const video = new m.VideoSampleSource({
      codec: "avc",
      bitrate: 3500000,
      keyFrameInterval: 2,
    });
    output.addVideoTrack(video, { rotation: v.rotation });
    output.addAudioTrack(audio);
    await output.start();
    const decoderConfig = await a.getDecoderConfig();
    let removed = 0,
      frames = 0;
    const deleted = (t) =>
      gaps.reduce((s, [a, b]) => s + Math.max(0, Math.min(b, t) - a), 0);
    async function sound() {
      for await (const packet of new m.EncodedPacketSink(a).packets()) {
        if (packet.timestamp < 0) continue;
        if (
          deleted(packet.timestamp + packet.duration) - removed >=
          packet.duration / 2
        ) {
          removed += packet.duration;
          continue;
        }
        await audio.add(
          packet.clone({ timestamp: packet.timestamp - removed }),
          { decoderConfig },
        );
      }
      audio.close();
    }
    async function picture() {
      for await (const frame of new m.VideoSampleSink(v).samples()) {
        try {
          const t = frame.timestamp;
          if (t < 0 || gaps.some(([a, b]) => t >= a && t < b)) continue;
          frame.setTimestamp(t - deleted(t));
          await video.add(frame);
          if (++frames % 12 === 0)
            report(Math.min(99, Math.floor((100 * t) / duration)));
        } finally {
          frame.close();
        }
      }
      video.close();
    }
    await Promise.all([sound(), picture()]);
    await output.finalize();
    const file = new Blob([output.target.buffer], { type: "video/mp4" });
    const track = await decode(file);
    if (
      !frames ||
      Math.abs(track.length / 16000 - (duration - deleted(duration))) > 0.25 ||
      !track.some((x) => Math.abs(x) > 0.001)
    )
      throw new Error("成片音轨校验失败，请保存原片");
    return file;
  } catch (e) {
    if (output.state === "started") await output.cancel().catch(() => {});
    throw e;
  } finally {
    input.dispose();
  }
}
