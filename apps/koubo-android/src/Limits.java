package studio.koubo.prompt;

final class Limits {
  static final int SCRIPTS = 5;
  static final long RECORD_MS = 180_000;

  static boolean allow(boolean limited, int count, boolean editing) {
    return !limited || editing || count < SCRIPTS;
  }

  static boolean expired(boolean limited, boolean recording, long millis) {
    return limited && recording && millis >= RECORD_MS;
  }
}
