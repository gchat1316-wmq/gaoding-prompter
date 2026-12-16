package studio.koubo.prompt;

import java.io.*;

public class JpegFramesTest {
  public static void main(String[] args) throws IOException {
    byte[] dst = new byte[16];
    byte[] frame = {(byte) 255, (byte) 216, 0, (byte) 255, 0, 8, (byte) 255, (byte) 217};
    ByteArrayOutputStream data = new ByteArrayOutputStream();
    for (int n = 0; n < 2; n++) {
      data.write("--boundary\r\nContent-Type: image/jpeg\r\n\r\n".getBytes("US-ASCII"));
      data.write(frame);
    }
    InputStream stream = new ByteArrayInputStream(data.toByteArray());
    for (int n = 0; n < 2; n++) {
      int length = JpegFrames.read(stream, dst);
      if (length != frame.length || !java.util.Arrays.equals(frame, java.util.Arrays.copyOf(dst, length)))
        throw new AssertionError("Damaged MJPEG frame");
    }
    expectInvalid(new ByteArrayInputStream(frame, 0, 6), dst);
    expectInvalid(new ByteArrayInputStream(new byte[65538]), dst);
    expectInvalid(new ByteArrayInputStream(frame), new byte[4]);
    System.out.println("5 MJPEG checks passed");
  }

  static void expectInvalid(InputStream stream, byte[] destination) throws IOException {
    try {
      JpegFrames.read(stream, destination);
      throw new AssertionError("Unexpected JPEG accepted");
    } catch (IOException expected) {
    }
  }
}
