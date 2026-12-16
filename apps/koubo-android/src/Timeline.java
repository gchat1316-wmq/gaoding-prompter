package studio.koubo.prompt;

import java.io.*;
import java.util.*;

final class Timeline {
  static final int RATE = 16000;
  static final long STEP = 1000000000L / RATE;
  static final int AAC_FRAME = 1024;
  final List<Long> frames = new ArrayList<>(), clocks = new ArrayList<>();
  final long[] recent = new long[7];
  int count;
  long videoNs, lastStamp, total, lastAnchor;
  boolean hardware;

  void picture(long timestamp, long received, boolean realtime) {
    if (videoNs == 0)
      videoNs =
          realtime && timestamp > 0 && Math.abs(timestamp - received) < 500000000L
              ? timestamp
              : received;
  }

  void audio(int added, long now, long stamp, long position) {
    total += added;
    long end = stamp + (total - position) * STEP;
    boolean valid =
        stamp > lastStamp
            && position > 0
            && Math.abs(now - end) < 200000000L
            && end <= now + 20000000L;
    if (valid) {
      lastStamp = stamp;
      if (!hardware) {
        count = 0;
        hardware = true;
        frames.clear();
        clocks.clear();
      }
    } else if (hardware) return;
    long origin = (valid ? end : now) - total * STEP;
    recent[count++ % recent.length] = origin;
    if (!frames.isEmpty() && total - lastAnchor < RATE / 2) return;
    if (count < recent.length && count > 1) return;
    long[] sorted = Arrays.copyOf(recent, Math.min(count, recent.length));
    Arrays.sort(sorted);
    long at = total * STEP + sorted[sorted.length / 2];
    int n = frames.size();
    if (n != 0 && at <= clocks.get(n - 1)) return;
    frames.add(total);
    clocks.add(at);
    lastAnchor = total;
  }

  long frameAt(long ns) {
    int i = Collections.binarySearch(clocks, ns);
    if (i >= 0) return frames.get(i);
    i = -i - 1;
    if (i == 0 || i == frames.size()) {
      int k = Math.max(0, i - 1);
      return frames.get(k) + Math.round((ns - clocks.get(k)) / (double) STEP);
    }
    long x = frames.get(i - 1), y = frames.get(i);
    long t = clocks.get(i - 1), dt = clocks.get(i) - t;
    long nominal = (y - x) * STEP;
    if (Math.abs(dt - nominal) > 40000000L) {
      return x + Math.min(y - x, Math.round((ns - t) / (double) STEP));
    }
    return x + Math.round((ns - t) * (double) (y - x) / dt);
  }

  static final class Pcm implements Closeable {
    private final RandomAccessFile raw;
    private final Timeline clock;
    final long length;
    long sent;
    private final byte[] buffer = new byte[16384];

    Pcm(File file, Timeline timeline, long durationUs) throws IOException {
      if (timeline.videoNs <= 0 || timeline.clocks.isEmpty() || durationUs <= 0)
        throw new IOException("时间戳无效");
      clock = timeline;
      length = (durationUs * RATE + 500000) / 1000000;
      if (clock.frameAt(clock.videoNs) >= file.length() / 2
          || clock.frameAt(clock.videoNs + durationUs * 1000) <= 0)
        throw new IOException("音画时间没有交集");
      raw = new RandomAccessFile(file, "r");
    }

    int read(byte[] out, int max) throws IOException {
      int n = (int) Math.min(Math.min(length - sent, max / 2), AAC_FRAME);
      if (n == 0) return -1;
      long t = clock.videoNs + sent * STEP;
      long a = clock.frameAt(t);
      long b = clock.frameAt(t + n * STEP);
      int span = (int) (b - a);
      if (span < 0 || span * 2 > buffer.length) throw new IOException("采样时钟跳变");
      Arrays.fill(out, 0, n * 2, (byte) 0);
      int skip = (int) Math.max(0, Math.min(span, -a));
      int size = (int) Math.min(span - skip, Math.max(0, raw.length() / 2 - Math.max(0, a)));
      if (size > 0) {
        raw.seek(2 * Math.max(0, a));
        raw.readFully(buffer, skip * 2, size * 2);
        for (int i = 0; i < n; i++) {
          double x = i * (double) span / n;
          int k = (int) x;
          if (k < skip || k >= skip + size) continue;
          int v = sample(k);
          if (k + 1 < skip + size) v += (int) Math.round((sample(k + 1) - v) * (x - k));
          out[2 * i] = (byte) v;
          out[2 * i + 1] = (byte) (v >> 8);
        }
      }
      sent += n;
      return 2 * n;
    }

    private int sample(int i) {
      return (buffer[2 * i] & 255) | (buffer[2 * i + 1] << 8);
    }

    public void close() throws IOException {
      raw.close();
    }
  }
}
