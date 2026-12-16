package studio.koubo.prompt;

import android.content.SharedPreferences;

final class Looks {
  static final String[] GRADES = {"原色", "暖阳", "清透", "鲜明", "黑白", "胶片"};
  static final String[] SCENES = {"原景", "虚化", "青黛", "暖砂", "照片"};
  volatile int beauty, light, grade, amount, scene;
  volatile boolean mirror;
  volatile android.graphics.Bitmap photo;

  Looks(SharedPreferences p) {
    beauty = p.getInt("smooth", 0);
    light = p.getInt("light", 0);
    grade = p.getInt("grade", 0);
    amount = p.getInt("amount", 75);
    scene = p.getInt("scene", 0);
    mirror = p.getBoolean("mirror", false);
  }

  void save(SharedPreferences p) {
    p.edit()
        .putInt("smooth", beauty)
        .putInt("light", light)
        .putInt("grade", grade)
        .putInt("amount", amount)
        .putInt("scene", scene == 4 ? 0 : scene)
        .putBoolean("mirror", mirror)
        .apply();
  }
}
