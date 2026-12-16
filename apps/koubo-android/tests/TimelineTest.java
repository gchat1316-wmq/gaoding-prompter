package studio.koubo.prompt;

import java.io.*;

public class TimelineTest {
  static int checks;

  static void check(boolean ok) {
    if (!ok) throw new AssertionError("clock " + (checks + 1));
    checks++;
  }

  public static void main(String[] args) throws Exception {
    long start = 81000000000L;
    Timeline clock = new Timeline();
    clock.picture(start + 300000000L, start + 320000000L, true);
    clock.picture(start + 330000000L, start + 360000000L, true);
    check(clock.videoNs == start + 300000000L);
    for (int i = 1; i <= 3600; i++) {
      long ts = start + Math.round(50000000L * i * 1.0005);
      clock.audio(800, ts + (i % 5) * 1000000L, ts, i * 800L);
    }
    check(clock.hardware);
    for (long sec : new long[] {0, 1, 10, 60, 120, 179}) {
      long observed = clock.frameAt(start + sec * 1000000000L);
      check(Math.abs(observed - Math.round(sec * 16000 / 1.0005)) < 4);
    }
    Timeline fallback = new Timeline();
    fallback.picture(500, start, false);
    check(fallback.videoNs == start);
    for (int i = 1; i <= 50; i++) fallback.audio(800, start + 50000000L * i + 100000000, 0, 0);
    check(!fallback.hardware);
    check(fallback.frameAt(start) == -1600);
    File file = File.createTempFile("gaoding-test", ".pcm");
    try {
      try (FileOutputStream out = new FileOutputStream(file)) {
        for (int i = 0; i < 32000; i++) {
          out.write(i == 1600 ? 60 : 0);
          out.write(0);
        }
      }
      byte[] block = new byte[2048];
      try (Timeline.Pcm src = new Timeline.Pcm(file, fallback, 2300000)) {
        int i = 0, n, matches = 0;
        while ((n = src.read(block, block.length)) > 0) {
          for (int j = 0; j < n; j += 2, i++)
            if (block[j] != 0) {
              check(i == 3200);
              matches++;
            }
        }
        check(matches == 1);
        check(i == 36800);
      }
      fallback.videoNs = start + 150000000;
      try (Timeline.Pcm src = new Timeline.Pcm(file, fallback, 1000000)) {
        check(src.read(block, block.length) == 2048);
        check(block[1600] == 60);
      }
    } finally {
      file.delete();
    }
    System.out.println(checks + " clock checks passed");
  }
}
