package studio.koubo.prompt;

import ai.onnxruntime.*;
import android.content.res.AssetManager;
import java.io.*;
import java.nio.*;
import java.util.Collections;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

final class Matte {
  static final int SIDE = 256, N = SIDE * SIDE;
  private final ExecutorService queue =
      Executors.newSingleThreadExecutor(r -> new Thread(null, r, "portrait-mask", 8388608));
  final ByteBuffer pixels = ByteBuffer.allocateDirect(N * 4);
  private final FloatBuffer planes =
      ByteBuffer.allocateDirect(N * 12).order(ByteOrder.nativeOrder()).asFloatBuffer();
  private final AtomicBoolean working = new AtomicBoolean();
  private OrtSession session;
  private volatile boolean failed;
  private long previous;
  private final AssetManager assets;
  final Runnable error;
  volatile ByteBuffer output;

  Matte(AssetManager assets, Runnable error) {
    this.assets = assets;
    this.error = error;
  }

  boolean request(long ns) {
    if (failed || ns - previous < 90000000L || !working.compareAndSet(false, true)) return false;
    previous = ns;
    pixels.clear();
    return true;
  }

  void submit() {
    queue.execute(
        () -> {
          try {
            OrtEnvironment env = OrtEnvironment.getEnvironment();
            if (session == null) {
              try (InputStream in = assets.open("selfie_segmentation.onnx");
                  OrtSession.SessionOptions options = new OrtSession.SessionOptions()) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] block = new byte[16384];
                int len;
                while ((len = in.read(block)) > 0) bytes.write(block, 0, len);
                options.setIntraOpNumThreads(2);
                options.setInterOpNumThreads(1);
                session = env.createSession(bytes.toByteArray(), options);
              }
            }
            for (int i = 0; i < N; i++) {
              planes.put(i, (pixels.get(i * 4) & 255) / 255f);
              planes.put(i + N, (pixels.get(i * 4 + 1) & 255) / 255f);
              planes.put(i + N * 2, (pixels.get(i * 4 + 2) & 255) / 255f);
            }
            try (OnnxTensor input =
                    OnnxTensor.createTensor(env, planes, new long[] {1, 3, SIDE, SIDE});
                OrtSession.Result results =
                    session.run(Collections.singletonMap("pixel_values", input))) {
              FloatBuffer alpha = ((OnnxTensor) results.get(0)).getFloatBuffer();
              ByteBuffer mask = ByteBuffer.allocateDirect(N);
              for (int i = 0; i < N; i++)
                mask.put(i, (byte) Math.round(255 * Math.max(0, Math.min(1, alpha.get(i)))));
              output = mask;
            }
          } catch (Exception | LinkageError e) {
            android.util.Log.e("Gaoding", "人像分割失败", e);
            failed = true;
            error.run();
          } finally {
            working.set(false);
          }
        });
  }

  void close() {
    queue.execute(
        () -> {
          if (session != null)
            try {
              session.close();
            } catch (OrtException ignored) {
            }
        });
    queue.shutdown();
  }
}
