package studio.koubo.prompt;

import android.content.Context;
import android.media.*;
import android.os.*;
import java.io.*;
import java.util.concurrent.*;
import java.util.function.BiConsumer;
import java.util.zip.*;
import org.json.JSONObject;
import org.vosk.*;

final class Audio {
  static final int RATE = Timeline.RATE;
  private static Model model;

  static synchronized Model load(Context ctx) throws IOException {
    if (model != null) return model;
    File home = new File(ctx.getFilesDir(), "vosk-model-small-cn-0.22");
    File done = new File(home, ".ready");
    if (!done.exists()) {
      try (ZipInputStream zip = new ZipInputStream(ctx.getAssets().open("mandarin.zip"))) {
        ZipEntry entry;
        byte[] buf = new byte[65536];
        while ((entry = zip.getNextEntry()) != null) {
          File out = new File(ctx.getFilesDir(), entry.getName());
          if (entry.isDirectory()) continue;
          if (!out.getCanonicalPath().startsWith(home.getCanonicalPath() + "/"))
            throw new IOException();
          out.getParentFile().mkdirs();
          try (FileOutputStream os = new FileOutputStream(out)) {
            int n;
            while ((n = zip.read(buf)) > 0) os.write(buf, 0, n);
          }
        }
      }
      done.createNewFile();
    }
    model = new Model(home.getPath());
    return model;
  }

  private final ArrayBlockingQueue<byte[]> packets = new ArrayBlockingQueue<>(10);
  private final Handler main = new Handler(Looper.getMainLooper());
  private AudioRecord mic;
  private Thread reader;
  volatile boolean live, armed;
  volatile int generation;

  void start(
      Context ctx, Movie movie, BiConsumer<String, Boolean> words, Runnable ready, Runnable fault)
      throws Exception {
    File pcm = movie == null ? null : movie.pcm;
    armed = pcm == null;
    int min =
        AudioRecord.getMinBufferSize(
            RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
    if (min < 0) throw new IOException("不支持 16 kHz 录音");
    mic =
        new AudioRecord(
            MediaRecorder.AudioSource.MIC,
            RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            Math.max(16384, min * 2));
    mic.startRecording();
    if (mic.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING)
      throw new IOException("录音启动失败");
    live = true;
    reader =
        new Thread(
            () -> {
              android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO);
              try (OutputStream stream =
                  pcm == null ? null : new BufferedOutputStream(new FileOutputStream(pcm))) {
                boolean initial = true;
                AudioTimestamp ts = new AudioTimestamp();
                while (live) {
                  byte[] part = new byte[1600];
                  int n = mic.read(part, 0, part.length);
                  if (n <= 0) {
                    if (!live) break;
                    throw new IOException();
                  }
                  if (stream != null) {
                    long now = SystemClock.elapsedRealtimeNanos();
                    boolean stamped =
                        mic.getTimestamp(ts, AudioTimestamp.TIMEBASE_BOOTTIME)
                            == AudioRecord.SUCCESS;
                    movie.clock.audio(
                        n / 2, now, stamped ? ts.nanoTime : 0, stamped ? ts.framePosition : 0);
                    stream.write(part, 0, n);
                  }
                  if (!armed) {
                    if (initial) {
                      initial = false;
                      main.post(
                          () -> {
                            if (live) ready.run();
                          });
                    }
                    continue;
                  }

                  if (!live) break;
                  if (words != null) {
                    if (n < part.length) part = java.util.Arrays.copyOf(part, n);
                    if (!packets.offer(part)) {
                      packets.poll();
                      packets.offer(part);
                    }
                  }
                }
              } catch (Exception ex) {
                if (live)
                  main.post(
                      () -> {
                        if (live) fault.run();
                      });
              }
            },
            "koubo-pcm");
    reader.start();
    if (words != null)
      new Thread(
              () -> {
                try (Recognizer r = new Recognizer(load(ctx), RATE)) {
                  int last = generation;
                  String previous = "";
                  while (live) {
                    byte[] data = packets.poll(200, TimeUnit.MILLISECONDS);
                    if (last != generation) {
                      last = generation;
                      r.reset();
                      previous = "";
                      continue;
                    }
                    if (data == null) continue;
                    boolean end = r.acceptWaveForm(data, data.length);
                    String result =
                        new JSONObject(end ? r.getResult() : r.getPartialResult())
                            .optString(end ? "text" : "partial");
                    int current = last;
                    if (!end && result.equals(previous)) continue;
                    previous = end ? "" : result;
                    if (end || !result.isEmpty())
                      main.post(
                          () -> {
                            if (live && current == generation) words.accept(result, end);
                          });
                  }
                } catch (Exception | LinkageError ex) {
                  if (live)
                    main.post(
                        () -> {
                          if (live) words.accept(null, true);
                        });
                }
              },
              "koubo-speech")
          .start();
  }

  void reset() {
    generation++;
    packets.clear();
  }

  void stop() {
    live = false;
    if (mic != null) {
      try {
        mic.stop();
      } catch (Exception ignored) {
      }
      try {
        if (reader != null) reader.join(1000);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
      mic.release();
      mic = null;
    }
  }
}
