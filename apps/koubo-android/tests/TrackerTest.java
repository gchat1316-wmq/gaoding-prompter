package studio.koubo.prompt;

public class TrackerTest {
  static int checks;

  static void check(boolean ok) {
    if (!ok) throw new AssertionError("case " + (checks + 1));
    checks++;
  }

  public static void main(String[] args) {
    String text = "今天介绍录屏编辑。首先打开录制窗口。然后选择屏幕区域。最后保存视频文件。";
    Tracker t = new Tracker(text);
    check(t.hear("今天 介绍 录屏 编辑", 0) == 8);
    check(t.hear("首先打开录制窗口", 800) == 17);
    check(t.hear("然后选择屏幕区域", 1500) == 26);
    t.boundary();
    check(t.hear("嗯", 1600) < 0);
    check(t.hear("临时讲点别的", 1700) < 0);
    check(t.hear("首先打开录制", 2300) < 0);
    check(t.hear("首先打开录制", 2500) < 0);
    check(t.hear("首先打开录制窗口", 2700) == 17);
    check(t.hear("然后选择屏幕区域", 3200) == 26);
    check(t.hear("最后保存视屏文件", 4100) == 35);
    t.seek(0);
    check(t.hear("今天介绍", 4400) == 4);
    check(new Tracker("打开摄像头。打开摄像头。").hear("打开摄像头", 0) < 0);
    check(new Tracker("用 Ｃａｐ 测试").hear("用cap测试", 0) == 8);
    Tracker replay = new Tracker(text);
    String[][] recognized = {
      {"今天", "今天 介绍", "今天 介绍 路 平安", "今天 介绍 六 屏边", "今天 介绍 绿 瓶 编辑"},
      {"首先", "首先 打开", "首先 打开 录制", "首先 打开 录制 窗口"},
      {"然后", "然后 选择", "然后 选择 屏幕", "然后 选择 屏幕 区域"},
      {"首先", "首先 打开", "首先 打开 录制", "首先 打开 录制 窗口"},
      {"然后", "然后 选择", "然后 选择 屏幕", "然后 选择 屏幕 区域"},
      {"最后", "最后 保存", "最后 保存 视频", "最后 保存 视频 文件"}
    };
    int[] expected = {0, 1, 2, 1, 2, 3};
    int cursor = 0;
    long now = 0;
    for (int k = 0; k < recognized.length; k++) {
      for (String phrase : recognized[k]) {
        now += 300;
        int next = replay.hear(phrase, now, phrase.equals(recognized[k][recognized[k].length - 1]));
        if (next >= 0) cursor = next;
      }
      System.out.println(
          "识别到 " + recognized[k][recognized[k].length - 1] + " → 第 " + (cursor / 9 + 1) + " 句");
      check(cursor / 9 == expected[k]);
    }
    Tracker pause = new Tracker(text);
    check(pause.hear("今天介绍录屏编辑", 0, true) == 8);
    check(pause.hear("首先打开录制", 300, true) == 15);
    check(pause.hear("", 8000, true) < 0 && pause.index == 14);
    check(pause.hear("窗口", 9000, true) == 17);
    check(pause.hear("然后选择屏幕区域", 10000, true) == 26);
    check(pause.hear("首先打开", 11000) < 0);
    check(pause.hear("首先打开录制窗口", 15000, true) < 0 && pause.index == 24);
    check(pause.hear("首先打开", 15400) < 0);
    check(pause.hear("首先打开录制", 15700) == 15);
    check(pause.hear("首先打开录制窗口", 16100, true) == 17);
    check(pause.hear("然后选择屏幕区域", 17000, true) == 26);
    check(pause.hear("首先打开录制窗口", 18000) < 0);
    check(pause.hear("首先打开录制窗口", 18300, true) == 17);
    Tracker truncated = new Tracker(text);
    check(truncated.hear("首先打开录制窗口然后选择屏幕区域", 0) == 26);
    check(truncated.hear("首先打开录制", 400) < 0);
    check(truncated.hear("首先打开录制窗口", 700, true) < 0 && truncated.index == 24);
    check(truncated.hear("首先打开录制", 800) < 0);
    truncated.seek(26);
    check(truncated.hear("首先打开录制窗口", 1400, true) < 0);
    check(new Tracker(text).hear("今天介绍绿瓶编辑", 0) == 8);
    check(new Tracker(text).hear("今天介绍嗯录屏编辑", 0) == 8);
    check(new Tracker(text).hear("今天介绍录编辑", 0) == 8);
    check(new Tracker("请不要打开录像").hear("请要打开录像", 0) < 0);
    check(new Tracker("请设置20秒倒计时").hear("请设置30秒倒计时", 0) < 0);
    Tracker far = new Tracker("甲乙丙丁甲乙丙丁甲乙丙丁甲乙丙丁甲乙丙丁甲乙丙丁。最后保存视频文件。");
    check(far.hear("最后保存视频", 100) < 0);
    check(far.hear("最后保存视频文件", 400) == 33);
    check(new Tracker("我们重新开始。我们重新开始。").hear("我们重新开始", 0) < 0);
    System.out.println(checks + " tracker checks passed");
  }
}
