package studio.koubo.prompt;

import android.graphics.*;
import android.view.Surface;
import java.io.*;
import java.net.*;

final class LocalFeed implements Runnable {
  final Lens lens;
  final String url;
  final int generation;
  volatile boolean stopped;
  volatile Surface target;
  volatile HttpURLConnection connection;

  LocalFeed(Lens lens, String url, int generation) {
    this.lens = lens;
    this.url = url;
    this.generation = generation;
  }

  static boolean valid(String s) {
    try {
      URI u = new URI(s);
      if (!"http".equals(u.getScheme())
          || u.getHost() == null
          || u.getUserInfo() != null
          || u.getFragment() != null
          || u.getPort() == 0
          || u.getPort() > 65535) return false;
      String[] ip = u.getHost().split("\\.");
      if (ip.length != 4) return false;
      int[] n = new int[4];
      for (int i = 0; i < 4; i++) {
        n[i] = Integer.parseInt(ip[i]);
        if (n[i] < 0 || n[i] > 255 || !String.valueOf(n[i]).equals(ip[i])) return false;
      }
      return n[0] == 10
          || n[0] == 127
          || n[0] == 192 && n[1] == 168
          || n[0] == 172 && n[1] >= 16 && n[1] < 32;
    } catch (Exception e) {
      return false;
    }
  }

  public void run() {
    try {
      if (!valid(url)) throw new IOException();
      connection = (HttpURLConnection) new URL(url).openConnection(Proxy.NO_PROXY);
      connection.setInstanceFollowRedirects(false);
      connection.setConnectTimeout(5000);
      connection.setReadTimeout(5000);
      connection.setUseCaches(false);
      if (connection.getResponseCode() != 200) throw new IOException();
      try (InputStream in = new BufferedInputStream(connection.getInputStream(), 65536)) {
        byte[] data = new byte[4194304];
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        boolean opening = false;
        while (!stopped) {
          int size = JpegFrames.read(in, data);
          if (stopped) break;
          BitmapFactory.Options opt = new BitmapFactory.Options();
          opt.inJustDecodeBounds = true;
          BitmapFactory.decodeByteArray(data, 0, size, opt);
          if (opt.outWidth <= 0
              || opt.outHeight <= 0
              || opt.outWidth > 8192
              || opt.outHeight > 8192) throw new IOException();
          opt.inJustDecodeBounds = false;
          while (Math.max(opt.outWidth, opt.outHeight) / Math.max(1, opt.inSampleSize) > 1600)
            opt.inSampleSize = Math.max(1, opt.inSampleSize) * 2;
          Bitmap image = BitmapFactory.decodeByteArray(data, 0, size, opt);
          if (image == null) continue;
          try {
            if (!opening) {
              opening = true;
              int width = image.getWidth(), height = image.getHeight();
              lens.main.post(
                  () -> {
                    if (!stopped && generation == lens.token)
                      lens.pipeline(width, height, 0, false, generation, s -> target = s);
                  });
            }
            Surface out = target;
            if (out != null && out.isValid()) {
              Canvas c = out.lockCanvas(null);
              try {
                c.drawBitmap(image, null, new Rect(0, 0, c.getWidth(), c.getHeight()), paint);
              } finally {
                out.unlockCanvasAndPost(c);
              }
            }
          } finally {
            image.recycle();
          }
        }
      }
    } catch (Exception e) {
      lens.main.post(
          () -> {
            if (!stopped && generation == lens.token) lens.fail("局域网视频源中断，请检查 MJPEG 地址");
          });
    } finally {
      if (connection != null) connection.disconnect();
    }
  }

  void close() {
    stopped = true;
    HttpURLConnection c = connection;
    if (c != null) new Thread(c::disconnect, "stop-feed").start();
  }
}
