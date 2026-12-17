package studio.koubo.prompt;

import android.content.*;
import android.media.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.Surface;
import java.io.*;
import java.nio.*;
import java.util.*;
import org.json.*;
import org.vosk.Recognizer;

final class Editing {
  final Context ctx;
  final Uri uri;
  final File pcm;
  final Captions captions = new Captions();
  long duration;
  int rotation;
  volatile boolean cancelled;

  Editing(Context c, Uri u) throws IOException {
    ctx = c.getApplicationContext();
    uri = u;
    pcm = File.createTempFile("cut-", ".pcm", ctx.getCacheDir());
  }

  void check() throws IOException {
    if (cancelled) throw new IOException("已取消");
  }

  MediaFormat select(MediaExtractor ex, String type) throws Exception {
    ex.setDataSource(ctx, uri, null);
    for (int i = 0; i < ex.getTrackCount(); i++) {
      MediaFormat format = ex.getTrackFormat(i);
      if (format.getString(MediaFormat.KEY_MIME).startsWith(type)) {
        ex.selectTrack(i);
        return format;
      }
    }
    throw new IOException(type.equals("audio/") ? "视频没有音轨" : "没有视频轨");
  }

  static boolean feed(MediaExtractor ex, MediaCodec dec) throws Exception {
    int id = dec.dequeueInputBuffer(2500);
    if (id < 0) return false;
    ByteBuffer buffer = dec.getInputBuffer(id);
    int n = ex.readSampleData(buffer, 0);
    if (n < 0) {
      dec.queueInputBuffer(id, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
      return true;
    }
    dec.queueInputBuffer(id, 0, n, ex.getSampleTime(), 0);
    ex.advance();
    return false;
  }

  void analyze() throws Exception {
    analyze(true);
  }

  void analyze(boolean movie) throws Exception {
    MediaExtractor video = new MediaExtractor();
    try {
      MediaFormat format = select(video, movie ? "video/" : "audio/");
      duration = format.getLong(MediaFormat.KEY_DURATION);
      rotation = format.getInteger(MediaFormat.KEY_ROTATION, 0);
      if (duration <= 0 || duration > 3600000000L) throw new IOException("请选择 1 小时以内的口播视频");
    } finally {
      video.release();
    }
    decodeAudio();
    try (Recognizer r = new Recognizer(Audio.load(ctx), 16000);
        InputStream input = new BufferedInputStream(new FileInputStream(pcm))) {
      r.setWords(true);
      byte[] data = new byte[8000];
      int len;
      while ((len = input.read(data)) > 0) {
        check();
        if (r.acceptWaveForm(data, len)) words(r.getResult());
      }
      words(r.getFinalResult());
      captions.flush();
    }
  }

  void words(String json) throws Exception {
    JSONArray list = new JSONObject(json).optJSONArray("result");
    for (int i = 0; list != null && i < list.length(); i++) {
      JSONObject token = list.getJSONObject(i);
      captions.word(
          (int) Math.round(token.getDouble("start") * 1000),
          (int) Math.round(token.getDouble("end") * 1000),
          token.getString("word").trim());
    }
  }

  void emit(OutputStream out, short v) throws IOException {
    out.write(v & 255);
    out.write(v >> 8);
    captions.sample(v);
  }

  void decodeAudio() throws Exception {
    MediaExtractor ex = new MediaExtractor();
    MediaCodec decoder = null;
    try (OutputStream out = new BufferedOutputStream(new FileOutputStream(pcm))) {
      MediaFormat fmt = select(ex, "audio/");
      decoder = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
      decoder.configure(fmt, null, null, 0);
      decoder.start();
      MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
      boolean eos = false;
      int idle = 0;
      int limit = (int) (duration * 16 / 1000);
      while (true) {
        check();
        if (++idle > 1800) throw new IOException("音轨解码超时");
        if (!eos) eos = feed(ex, decoder);
        int i = decoder.dequeueOutputBuffer(info, 5000);
        if (i < 0) continue;
        idle = 0;
        if (info.size > 0) {
          MediaFormat f = decoder.getOutputFormat(i);
          int channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT),
              rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE);
          int encoding = f.getInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT);
          boolean floating = encoding == AudioFormat.ENCODING_PCM_FLOAT;
          if (!floating && encoding != AudioFormat.ENCODING_PCM_16BIT)
            throw new IOException("暂不支持这种音频格式");
          int stride = channels * (floating ? 4 : 2), n = info.size / stride;
          ByteBuffer raw = decoder.getOutputBuffer(i).order(ByteOrder.LITTLE_ENDIAN);
          long begin = Math.round(info.presentationTimeUs * .016);
          long end = Math.min(limit, begin + Math.round(n * 16000. / rate));
          while (captions.samples < Math.min(begin, limit)) emit(out, (short) 0);
          while (captions.samples < end) {
            int a = (int) ((captions.samples - begin) * rate / 16000);
            int b =
                Math.min(n, Math.max(a + 1, (int) ((captions.samples - begin + 1) * rate / 16000)));
            int sum = 0, count = 0;
            for (int k = a; k < b; k++)
              for (int c = 0; c < channels; c++) {
                int index = info.offset + k * stride + c * (floating ? 4 : 2);
                sum +=
                    floating
                        ? (int) (32767 * Math.max(-1, Math.min(1, raw.getFloat(index))))
                        : raw.getShort(index);
                count++;
              }
            emit(out, (short) (sum / Math.max(1, count)));
          }
        }
        decoder.releaseOutputBuffer(i, false);
        if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
      }
      if (captions.samples < 1024) throw new IOException("音轨过短");
    } finally {
      ex.release();
      if (decoder != null) decoder.release();
    }
  }

  void audio(Movie movie, List<Captions.Cut> cuts) throws Exception {
    try (RandomAccessFile file = new RandomAccessFile(pcm, "r");
        OutputStream out = new FileOutputStream(movie.pcm)) {
      byte[] buffer = new byte[65536];
      for (int i = 0; i <= cuts.size(); i++) {
        long end = i == cuts.size() ? file.length() : cuts.get(i).start * 32L;
        while (file.getFilePointer() < end) {
          int n = (int) Math.min(end - file.getFilePointer(), buffer.length);
          file.readFully(buffer, 0, n);
          out.write(buffer, 0, n);
        }
        if (i < cuts.size()) file.seek(cuts.get(i).end * 32L);
      }
    }
    movie.clock.videoNs = 1000000000L;
    movie.clock.frames.add(0L);
    movie.clock.clocks.add(movie.clock.videoNs);
  }

  void video(Movie movie, List<Captions.Cut> cuts) throws Exception {
    MediaExtractor ex = new MediaExtractor();
    MediaCodec dec = null, enc = null;
    MediaMuxer mux = null;
    Surface surface = null;
    try {
      MediaFormat vf = select(ex, "video/");
      int width = vf.getInteger(MediaFormat.KEY_WIDTH),
          height = vf.getInteger(MediaFormat.KEY_HEIGHT);
      int rate = Math.max(1, Math.min(60, vf.getInteger(MediaFormat.KEY_FRAME_RATE, 30)));
      MediaFormat target = MediaFormat.createVideoFormat("video/avc", width, height);
      target.setInteger(
          MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
      target.setInteger(
          MediaFormat.KEY_BIT_RATE,
          (int) Math.max(1500000, Math.min(24000000, (long) width * height * rate / 6)));
      target.setInteger(MediaFormat.KEY_FRAME_RATE, rate);
      target.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
      target.setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0);
      enc = MediaCodec.createEncoderByType("video/avc");
      enc.configure(target, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
      surface = enc.createInputSurface();
      enc.start();
      vf.setInteger(MediaFormat.KEY_ROTATION, 0);
      vf.setInteger(MediaFormat.KEY_ALLOW_FRAME_DROP, 0);
      dec = MediaCodec.createDecoderByType(vf.getString(MediaFormat.KEY_MIME));
      dec.configure(vf, surface, null, 0);
      dec.start();
      mux = new MediaMuxer(movie.clip.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
      MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
      boolean fed = false, decoded = false;
      int track = -1, cut = 0, idle = 0;
      long removed = 0, last = -1, written = -1;
      while (true) {
        check();
        if (++idle > 2400) throw new IOException("视频编解码超时");
        if (!decoded) {
          if (!fed) fed = feed(ex, dec);
          int i = dec.dequeueOutputBuffer(info, 3000);
          if (i >= 0) {
            idle = 0;
            long time = info.presentationTimeUs;
            while (cut < cuts.size() && time >= cuts.get(cut).end * 1000L) {
              Captions.Cut gap = cuts.get(cut++);
              removed += (gap.end - gap.start) * 1000L;
            }
            if (info.size > 0
                && (cut == cuts.size() || time < cuts.get(cut).start * 1000L)
                && time - removed > last) {
              last = time - removed;
              dec.releaseOutputBuffer(i, last * 1000L);
            } else dec.releaseOutputBuffer(i, false);
            if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
              decoded = true;
              enc.signalEndOfInputStream();
            }
          }
        }
        while (true) {
          int id = enc.dequeueOutputBuffer(info, decoded ? 5000 : 500);
          if (id == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
            track = mux.addTrack(enc.getOutputFormat());
            mux.start();
            continue;
          }
          if (id < 0) break;
          idle = 0;
          if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
            if (info.presentationTimeUs <= written) throw new IOException("编码器未保留时间戳");
            written = info.presentationTimeUs;
            mux.writeSampleData(track, enc.getOutputBuffer(id), info);
          }
          enc.releaseOutputBuffer(id, false);
          if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
            if (written < 0
                || Math.abs(written - (duration - removed)) > Math.max(180000, 2000000 / rate))
              throw new IOException("成片时长校验失败");
            mux.stop();
            return;
          }
        }
      }
    } finally {
      ex.release();
      if (dec != null) dec.release();
      if (surface != null) surface.release();
      if (enc != null) enc.release();
      if (mux != null) mux.release();
    }
  }

  Uri render(List<Captions.Cut> cuts, String base) throws Exception {
    Movie movie = new Movie(ctx, rotation);
    try {
      audio(movie, cuts);
      video(movie, cuts);
      check();
      return movie.save(ctx, base);
    } finally {
      movie.clear();
    }
  }

  void saveSrt(String base, String content) throws Exception {
    ContentResolver cr = ctx.getContentResolver();
    ContentValues values = new ContentValues();
    values.put(MediaStore.Downloads.DISPLAY_NAME, base + ".srt");
    values.put(MediaStore.Downloads.MIME_TYPE, "application/x-subrip");
    values.put(MediaStore.Downloads.RELATIVE_PATH, "Movies/稿定");
    values.put(MediaStore.Downloads.IS_PENDING, 1);
    Uri output = cr.insert(MediaStore.Files.getContentUri("external"), values);
    if (output == null) throw new IOException("无法创建字幕");
    try {
      try (OutputStream out = cr.openOutputStream(output)) {
        out.write(content.getBytes(java.nio.charset.StandardCharsets.UTF_8));
      }
      values.clear();
      values.put(MediaStore.Downloads.IS_PENDING, 0);
      if (cr.update(output, values, null, null) != 1) throw new IOException("无法写入字幕");
    } catch (Exception e) {
      cr.delete(output, null, null);
      throw e;
    }
  }
}
