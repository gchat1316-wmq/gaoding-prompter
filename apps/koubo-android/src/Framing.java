package studio.koubo.prompt;

final class Framing {
  static final String[] LABELS = {"9:16", "16:9", "3:4", "4:3", "1:1", "6:7", "7:6", "原比例"};
  static final int[][] ASPECTS = {{9, 16}, {16, 9}, {3, 4}, {4, 3}, {1, 1}, {6, 7}, {7, 6}};
  final int width, height;
  final float cropX, cropY;

  Framing(int w, int h, int rotation, int ratio, int maxEdge) {
    int x = rotation % 180 == 0 ? w : h, y = rotation % 180 == 0 ? h : w;
    double source = x / (double) y;
    double target =
        ratio >= 0 && ratio < ASPECTS.length
            ? ASPECTS[ratio][0] / (double) ASPECTS[ratio][1]
            : source;
    cropX = (float) Math.min(1, target / source);
    cropY = (float) Math.min(1, source / target);
    double scale = Math.min(1, maxEdge / (double) Math.max(x * cropX, y * cropY));
    width = even(x * cropX * scale);
    height = even(y * cropY * scale);
  }

  private static int even(double x) {
    return Math.max(16, (int) Math.round(x * .5) * 2);
  }

  static int rotation(int sensor, int display, boolean front, int adjustment) {
    return Math.floorMod(sensor + (front ? display : -display) + adjustment, 360);
  }

  // Camera2 may already bake a quarter-turn and mirror into the producer's
  // texture transform. Keep the producer crop and GL vertical flip. Apply the
  // sensor/display rotation and user mirror exactly once in portrait.frag.
  static void sensorCrop(float[] m) {
    float x = m[0], y = m[1], u = m[4], v = m[5];
    float w = Math.abs(x) + Math.abs(u), h = Math.abs(y) + Math.abs(v);
    m[12] += Math.min(0, x) + Math.min(0, u);
    m[13] += Math.max(0, y) + Math.max(0, v);
    m[0] = w;
    m[5] = -h;
    m[1] = m[4] = 0;
  }
}
