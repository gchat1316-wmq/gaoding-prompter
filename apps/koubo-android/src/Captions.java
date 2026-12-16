package studio.koubo.prompt;

import java.util.*;

final class Captions {
  static final class Cue {
    final int start;
    int end;
    final String raw;
    String text;

    Cue(int start, int end, String value) {
      this.start = start;
      this.end = end;
      raw = text = value;
    }
  }

  static final class Cut {
    final int start, end;

    Cut(int a, int b) {
      start = a;
      end = b;
    }
  }

  final List<Cue> cues = new ArrayList<>();
  final List<Integer> levels = new ArrayList<>();
  int samples, from, until;
  long power;
  String phrase = "";

  void sample(short v) {
    power += (long) v * v;
    if (++samples % 320 == 0) {
      levels.add((int) Math.sqrt(power / 320.0));
      power = 0;
    }
  }

  void word(int a, int b, String word) {
    if (word.isEmpty() || b <= a) return;
    if (a - until >= 420 || phrase.length() + word.length() > 17 || b - from > 4800) flush();
    if (phrase.isEmpty()) from = Math.max(0, a);
    phrase += word;
    until = b;
  }

  void flush() {
    if (!phrase.isEmpty()) {
      if (!cues.isEmpty()) {
        Cue last = cues.get(cues.size() - 1);
        from = Math.max(from, last.start + 1);
        last.end = Math.min(last.end, from);
      }
      int end = Math.min(samples / 16, Math.max(from + 450, until + 130));
      if (end > from) cues.add(new Cue(from, end, phrase));
      phrase = "";
    }
  }

  List<Cut> cuts(int minMs, int db) {
    List<Cut> result = new ArrayList<>();
    double threshold = 32768 * Math.pow(10, db / 20.);
    int run = 0, c = 0, active = 0;
    for (int i = 0; i <= levels.size(); i++) {
      int t = i * 20;
      while (c < cues.size() && cues.get(c).end <= t) c++;
      if (i < levels.size()
          && levels.get(i) < threshold
          && (c == cues.size() || cues.get(c).start >= t + 20)) continue;
      if (t - run >= Math.max(minMs, 500)) result.add(new Cut(run + 200, t - 200));
      if (i < levels.size()) active++;
      run = t + 20;
    }
    if (active < 8) result.clear();
    return result;
  }

  static int map(int ms, List<Cut> cuts) {
    int out = ms;
    for (Cut cut : cuts) {
      if (ms <= cut.start) break;
      out -= Math.min(cut.end, ms) - cut.start;
    }
    return out;
  }

  static String time(int ms) {
    return String.format(
        Locale.ROOT,
        "%02d:%02d:%02d,%03d",
        ms / 3600000,
        ms / 60000 % 60,
        ms / 1000 % 60,
        ms % 1000);
  }

  String srt(List<Cut> cuts) {
    StringBuilder s = new StringBuilder();
    int n = 0;
    for (Cue cue : cues) {
      String line = cue.text.replaceAll("[\\r\\n]+", " ").trim();
      int a = map(cue.start, cuts), b = map(cue.end, cuts);
      if (line.isEmpty() || a >= b) continue;
      s.append(++n)
          .append('\n')
          .append(time(a))
          .append(" --> ")
          .append(time(b))
          .append('\n')
          .append(line)
          .append("\n\n");
    }
    return s.toString();
  }

  static String clean(String script) {
    return script.replaceAll("[^\\p{L}\\p{N}]", "");
  }

  static boolean number(char ch) {
    return Character.isDigit(ch) || "零一二三四五六七八九十百千万亿两点".indexOf(ch) >= 0;
  }

  static String suggest(String value, String script) {
    int n = value.length();
    if (n < 5 || n > 24 || !clean(value).equals(value) || script.contains(value)) return value;
    int best = Math.min(3, n / 4) + 1;
    String hit = value;
    for (int i = 0; i + n <= script.length(); i++) {
      int score = 0;
      for (int j = 0; j < n && score <= best; j++) {
        char a = value.charAt(j), b = script.charAt(i + j);
        if (a != b) score += number(a) || number(b) ? 10 : 1;
      }
      if (score < best) {
        best = score;
        hit = script.substring(i, i + n);
      } else if (score == best && !script.startsWith(hit, i)) hit = value;
    }
    return hit;
  }
}
