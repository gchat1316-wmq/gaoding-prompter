package studio.koubo.prompt;

import java.text.Normalizer;
import java.util.Locale;

final class Tracker {
  final String normalized;
  final int[] offsets;
  int index, pending = -1;
  long pendingAt, changedAt = -1;
  int committed;
  String pendingText = "";
  static final int MAX = 16;
  private final int[] cost = new int[MAX + 1];
  String last = "";

  static String clean(String text) {
    StringBuilder b = new StringBuilder();
    String s = Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
    for (int i = 0; i < s.length(); i++)
      if (Character.isLetterOrDigit(s.charAt(i))) b.append(s.charAt(i));
    return b.toString();
  }

  Tracker(String text) {
    offsets = new int[text.length() + 1];
    StringBuilder b = new StringBuilder();
    for (int i = 0; i < text.length(); i++) {
      char c = Character.toLowerCase(text.charAt(i));
      if (c >= 0xff01 && c <= 0xff5e) c -= 0xfee0;
      if (Character.isLetterOrDigit(c)) {
        b.append(c);
        offsets[b.length()] = i + 1;
      }
    }
    normalized = b.toString();
  }

  void seek(int offset) {
    index = 0;
    while (index < normalized.length() && offsets[index + 1] <= offset) index++;
    boundary();
  }

  void boundary() {
    last = "";
    pending = -1;
    changedAt = -1;
    committed = 0;
  }

  private static boolean protectedChar(char c) {
    return Character.isDigit(c) || "零〇一二两三四五六七八九十百千万亿不没未别无勿".indexOf(c) >= 0;
  }

  private boolean conflict(String s, int a, int b) {
    for (int k = 0; k < 4 && (a > 0 || b > 0); k++) {
      char heard = a > 0 ? s.charAt(--a) : 0, expected = b > 0 ? normalized.charAt(--b) : 0;
      if (heard == expected) continue;
      if (protectedChar(heard) || protectedChar(expected)) return true;
      if (heard == 0 || expected == 0) break;
    }
    return false;
  }

  private int score(String s, int end) {
    int n = s.length();
    if (s.charAt(n - 1) != normalized.charAt(end - 1)) return 0;
    int limit = Math.min(MAX, end);
    java.util.Arrays.fill(cost, 99);
    cost[1] = 0;
    int best = 0;
    for (int i = 2; i <= Math.min(n, MAX); i++) {
      char a = s.charAt(n - i);
      int previous = cost[1];
      cost[1] = 99;
      for (int j = 2; j <= limit; j++) {
        char b = normalized.charAt(end - j);
        int above = cost[j];
        int edits = a == b ? previous : protectedChar(a) || protectedChar(b) ? 99 : previous + 1;
        if (!protectedChar(a)) edits = Math.min(edits, above + 1);
        if (!protectedChar(b)) edits = Math.min(edits, cost[j - 1] + 1);
        cost[j] = edits;
        previous = above;
        int len = Math.min(i, j);
        if (len < 3 || edits > (len >= 8 ? 2 : len >= 5 ? 1 : 0) || a != b) continue;
        if (conflict(s, n - i, end - j)) continue;
        best = Math.max(best, 4 * len - 5 * edits);
      }
    }
    return best;
  }

  int hear(String text, long now) {
    return hear(text, now, false);
  }

  int hear(String text, long now, boolean complete) {
    if (now < changedAt) return -1;
    String s = clean(text);
    if (changedAt >= 0 && now - changedAt > 1600) pending = -1;
    if (s.equals(last) && !complete) return -1;
    if (!s.equals(last)) changedAt = now;
    last = s;
    int result = match(s, now, complete);
    if (complete) boundary();
    return result;
  }

  private int match(String s, long now, boolean complete) {
    if (s.length() < 3) {
      pending = -1;
      if (s.length() == 2
          && index > 0
          && normalized.startsWith(s, index)
          && normalized.indexOf(s, Math.max(0, index - 18)) == index
          && normalized.indexOf(s, index + 1) < 0
          && !protectedChar(s.charAt(0))
          && !protectedChar(s.charAt(1))) {
        index += 2;
        committed = 2;
        return offsets[index];
      }
      return -1;
    }
    int best = -1, high = 0;
    boolean tie = false;
    for (int end = Math.max(3, index - 90);
        end <= Math.min(normalized.length(), index + 100);
        end++) {
      int local = score(s, end);
      if (local > high) {
        high = local;
        best = end;
        tie = false;
      } else if (local > 0 && local == high) tie = true;
    }
    if (best < 0 || tie || best == index) {
      pending = -1;
      return -1;
    }
    if (best < index || best > index + 24) {
      int needed = best < index ? 4 : 6;
      if (high < 4 * needed || s.length() < committed + needed) {
        pending = -1;
        return -1;
      }
      boolean grew = best > pending && best <= pending + 12 && s.startsWith(pendingText);
      boolean finalized = complete && best == pending && s.equals(pendingText) && high >= 24;
      if (pending < 0 || now - pendingAt > 1600 || !(grew || finalized)) {
        pending = best;
        pendingText = s;
        pendingAt = now;
        return -1;
      }
      if (now - pendingAt < 160) return -1;
    }
    pending = -1;
    committed = Math.max(committed, s.length());
    index = best;
    return offsets[index];
  }
}
