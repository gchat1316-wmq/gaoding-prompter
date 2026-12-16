package studio.koubo.prompt;

import java.util.*;

public final class CaptionsTest {
  static void check(boolean ok) {
    if (!ok) throw new AssertionError();
  }

  public static void main(String[] args) {
    Captions c = new Captions();
    for (int i = 0; i < 64000; i++) c.sample((short) (i < 16000 || i >= 48000 ? 1500 : 0));
    c.word(0, 500, "大家好");
    c.word(3000, 3500, "欢迎");
    c.flush();
    List<Captions.Cut> gaps = c.cuts(900, -40);
    check(gaps.size() == 1);
    check(Captions.map(3500, gaps) == 1900);
    check(Captions.map(1800, gaps) == 1200);
    check(c.srt(gaps).contains("00:00:01,400 --> 00:00:02,030\n欢迎"));
    check(c.srt(Collections.emptyList()).contains("00:00:03,000"));
    check(c.cuts(2100, -40).isEmpty());
    check(c.cuts(900, -5).size() == 1);
    check(Captions.suggest("今天介绍绿瓶编辑", "今天介绍录屏编辑").equals("今天介绍录屏编辑"));
    check(Captions.suggest("今天介绍绿瓶编辑", "今天介绍录屏编辑今天介绍录平编辑").equals("今天介绍绿瓶编辑"));
    check(Captions.suggest("开会时间是三点", "开会时间是四点").equals("开会时间是三点"));
    check(Captions.suggest("开会时间是32", "开会时间是42").equals("开会时间是32"));
    Captions silent = new Captions();
    for (int i = 0; i < 64000; i++) silent.sample((short) 0);
    check(silent.cuts(900, -40).isEmpty());
    System.out.println("Captions PASS");
  }
}
