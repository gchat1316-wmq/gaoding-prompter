package studio.koubo.prompt;

public class LimitsTest {
  static void check(boolean condition) {
    if (!condition) throw new AssertionError();
  }

  public static void main(String[] args) {
    for (int i = 0; i < 10; i++) {
      check(Limits.allow(false, i, false));
      check(Limits.allow(true, i, true));
      check(Limits.allow(true, i, false) == (i < 5));
    }
    check(!Limits.expired(false, true, 300000));
    check(!Limits.expired(true, false, 300000));
    check(!Limits.expired(true, true, 179999));
    check(Limits.expired(true, true, 180000));
    System.out.println("PASS 5 scripts, retained edits and 180-second cutoff");
  }
}
