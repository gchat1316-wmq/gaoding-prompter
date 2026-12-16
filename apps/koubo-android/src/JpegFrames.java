package studio.koubo.prompt;

import java.io.*;

final class JpegFrames {
  static int read(InputStream in, byte[] frame) throws IOException {
    int prev = -1, pos = 0;
    for (int i = 0; i < frame.length + 65536; i++) {
      int b = in.read();
      if (b < 0) throw new EOFException();
      if (pos > 0) {
        if (pos == frame.length) throw new IOException("JPEG 太大");
        frame[pos++] = (byte) b;
        if (prev == 255 && b == 217) return pos;
      } else if (prev == 255 && b == 216) {
        frame[pos++] = (byte) 255;
        frame[pos++] = (byte) 216;
      } else if (i >= 65536) break;
      prev = b;
    }
    throw new IOException("不是 MJPEG");
  }
}
