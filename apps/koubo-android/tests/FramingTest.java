package studio.koubo.prompt;

public final class FramingTest {
  static void check(boolean b) {
    if (!b) throw new AssertionError();
  }

  public static void main(String[] args) {
    for (boolean front : new boolean[] {false, true})
      for (int r : new int[] {0, 90, 180, 270}) {
        int sensor = front ? 270 : 90;
        int rotation = Framing.rotation(sensor, r, front, 0);
        check(rotation == (sensor + (front ? r : 360 - r)) % 360);
        check(Framing.rotation(sensor, r, front, 90) == (rotation + 90) % 360);
        Framing original = new Framing(1280, 720, rotation, 7, 1280);
        check(original.width == (r % 180 == 0 ? 720 : 1280));
        for (int i = 0; i < 7; i++) {
          Framing f = new Framing(1280, 720, rotation, i, 1280);
          check(f.width % 2 == 0 && f.height % 2 == 0);
          check(
              Math.abs(
                      f.width / (double) f.height
                          - Framing.ASPECTS[i][0] / (double) Framing.ASPECTS[i][1])
                  < .006);
          check(f.cropX <= 1 && f.cropY <= 1 && Math.max(f.cropX, f.cropY) == 1);
        }
      }
    for (int swap = 0; swap <= 1; swap++)
      for (int a : new int[] {-1, 1})
        for (int b : new int[] {-1, 1}) {
          float[] matrix = new float[16];
          matrix[swap * 4] = a * .8f;
          matrix[5 - swap * 4] = b * .6f;
          matrix[12] = a > 0 ? .1f : .9f;
          matrix[13] = b > 0 ? .2f : .8f;
          Framing.sensorCrop(matrix);
          check(matrix[0] == .8f && matrix[5] == -.6f && matrix[1] == 0 && matrix[4] == 0);
          check(Math.abs(matrix[12] - .1f) < 1e-6 && Math.abs(matrix[13] - .8f) < 1e-6);
        }
    System.out.println(
        "Framing OK: both cameras, 4 rotations, 8 aspect modes, 8 producer transforms");
  }
}
