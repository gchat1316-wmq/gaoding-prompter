package studio.koubo.prompt;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

public class SyncProbe {
  public static void main(String[] args) throws Exception {
    File dir = new File(args[0]);
    Movie m = new Movie(dir, 0);
    try {
      Files.copy(
          new File(dir, "flashes.mp4").toPath(),
          m.clip.toPath(),
          StandardCopyOption.REPLACE_EXISTING);
      long origin = 123000000000L;
      m.clock.picture(origin + 337000000, origin + 361000000, true);
      try (DataOutputStream audio =
          new DataOutputStream(new BufferedOutputStream(new FileOutputStream(m.pcm)))) {
        for (int i = 0; i < 16 * Timeline.RATE; i++) {
          long ts = origin + Math.round((i + 1) * Timeline.STEP * 1.001);
          double seconds = (ts - m.clock.videoNs) * 1e-9;
          boolean beep = false;
          for (double at : new double[] {.20, 7, 14.92})
            if (seconds >= at && seconds < at + .04) beep = true;
          int v = beep ? (int) (Math.sin(2 * Math.PI * 880 * seconds) * 16000) : 0;
          audio.writeByte(v);
          audio.writeByte(v >> 8);
          if (i % 800 == 799) m.clock.audio(800, ts + 6500000, ts, i + 1);
        }
      }
      try (FileOutputStream out = new FileOutputStream(new File(dir, "sync.mp4"))) {
        m.merge(out.getFD());
      }
      System.out.println("probe saved");
    } finally {
      m.clear();
    }
  }
}
