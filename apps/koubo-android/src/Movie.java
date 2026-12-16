package studio.koubo.prompt;

import android.content.*;
import android.media.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import java.io.*;
import java.nio.ByteBuffer;

final class Movie {
  final File clip, pcm;
  final int rotation;
  final Timeline clock = new Timeline();
  long startNs;

  Movie(Context ctx, int rotation) throws IOException {
    this(ctx.getCacheDir(), rotation);
  }

  Movie(File dir, int rotation) throws IOException {
    this.rotation = rotation;
    clip = File.createTempFile("take-", ".mp4", dir);
    pcm = File.createTempFile("speech-", ".pcm", dir);
  }

  void clear() {
    clip.delete();
    pcm.delete();
  }

  Uri save(Context ctx) throws Exception {
    return save(ctx, "稿定-" + System.currentTimeMillis());
  }

  Uri save(Context ctx, String base) throws Exception {
    ContentResolver cr = ctx.getContentResolver();
    ContentValues values = new ContentValues();
    values.put(MediaStore.Video.Media.DISPLAY_NAME, base + ".mp4");
    values.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
    values.put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/稿定");
    values.put(MediaStore.Video.Media.IS_PENDING, 1);
    Uri uri = cr.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values);
    if (uri == null) throw new IOException();
    boolean ok = false;
    try {
      try (ParcelFileDescriptor fd = cr.openFileDescriptor(uri, "rw")) {
        merge(fd.getFileDescriptor());
      }
      values.clear();
      values.put(MediaStore.Video.Media.IS_PENDING, 0);
      if (cr.update(uri, values, null, null) != 1) throw new IOException();
      ok = true;
      return uri;
    } finally {
      if (!ok) cr.delete(uri, null, null);
    }
  }

  void merge(FileDescriptor fd) throws Exception {
    MediaExtractor video = new MediaExtractor();
    MediaCodec encoder = null;
    MediaMuxer mux = null;
    try {
      video.setDataSource(clip.getPath());
      MediaFormat vf = video.getTrackFormat(0);
      video.selectTrack(0);
      long start = video.getSampleTime();
      if (start < 0 || pcm.length() < 2048) throw new IOException("片段太短");
      long duration = vf.getLong(MediaFormat.KEY_DURATION);
      try (Timeline.Pcm raw = new Timeline.Pcm(pcm, clock, duration)) {
        try {
          encoder = MediaCodec.createByCodecName("c2.android.aac.encoder");
        } catch (IOException | IllegalArgumentException unavailable) {
          encoder = MediaCodec.createEncoderByType("audio/mp4a-latm");
        }
        MediaFormat af = MediaFormat.createAudioFormat("audio/mp4a-latm", Audio.RATE, 1);
        af.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        af.setInteger(MediaFormat.KEY_BIT_RATE, 64000);
        encoder.configure(af, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        encoder.start();
        mux = new MediaMuxer(fd, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        mux.setOrientationHint(rotation);
        int vt = mux.addTrack(vf), at = -1;
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo(), vi = new MediaCodec.BufferInfo();
        ByteBuffer frame = ByteBuffer.allocateDirect(4 * 1024 * 1024);
        byte[] bytes = new byte[4096];
        long samples = 0, prev = -1, encoded = 0;
        int delay = Timeline.AAC_FRAME;
        boolean eos = false;
        int idle = 0;
        while (true) {
          if (++idle > 500) throw new IOException("音频编码超时");
          if (!eos) {
            int id = encoder.dequeueInputBuffer(5000);
            if (id >= 0) {
              ByteBuffer buf = encoder.getInputBuffer(id);
              buf.clear();
              int len = raw.read(bytes, Math.min(bytes.length, buf.remaining()));
              if (len < 0 && samples < raw.length + 5L * Timeline.AAC_FRAME) {
                len = Math.min(buf.remaining(), Timeline.AAC_FRAME * 2);
                java.util.Arrays.fill(bytes, 0, len, (byte) 0);
              }
              eos = len < 0;
              if (!eos) buf.put(bytes, 0, len);
              encoder.queueInputBuffer(
                  id,
                  0,
                  Math.max(0, len),
                  samples * 1000000L / Audio.RATE,
                  eos ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
              if (!eos) samples += len / 2;
              idle = 0;
            }
          }
          int id = encoder.dequeueOutputBuffer(info, 5000);
          if (id == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
            MediaFormat output = encoder.getOutputFormat();
            // Android 11's reference AAC-LC codec emits two priming frames without reporting
            // encoder-delay.
            int fallback =
                encoder.getName().equals("c2.android.aac.encoder")
                    ? 2 * Timeline.AAC_FRAME
                    : Timeline.AAC_FRAME;
            delay = output.getInteger(MediaFormat.KEY_ENCODER_DELAY, fallback);
            delay = Math.round((float) delay / Timeline.AAC_FRAME) * Timeline.AAC_FRAME;
            at = mux.addTrack(output);
            mux.start();
          }
          if (id < 0) continue;
          idle = 0;
          boolean last = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
          while (video.getSampleTime() >= 0
              && (last || video.getSampleTime() - start <= info.presentationTimeUs)) {
            frame.clear();
            int size = video.readSampleData(frame, 0);
            if (size < 0 || size > frame.capacity()) throw new IOException();
            vi.set(
                0,
                size,
                video.getSampleTime() - start,
                video.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC);
            mux.writeSampleData(vt, frame, vi);
            if (!video.advance()) break;
          }
          if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
            long pts = (encoded - delay) * 1000000L / Audio.RATE;
            encoded += Timeline.AAC_FRAME;
            if (pts >= 0 && pts < duration) {
              info.presentationTimeUs = pts;
              info.flags &= ~MediaCodec.BUFFER_FLAG_END_OF_STREAM;
              prev = pts;
              mux.writeSampleData(at, encoder.getOutputBuffer(id), info);
            }
          }
          encoder.releaseOutputBuffer(id, false);
          if (last) break;
        }
        if (prev < 0 || duration - prev > 65000) throw new IOException("音频编码不完整");
        ByteBuffer empty = ByteBuffer.allocateDirect(1);
        info.set(0, 0, duration, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
        mux.writeSampleData(at, empty, info);
        if (vi.presentationTimeUs < duration) mux.writeSampleData(vt, empty, info);
        mux.stop();
      }
    } finally {
      video.release();
      if (encoder != null) encoder.release();
      if (mux != null) mux.release();
    }
  }
}
