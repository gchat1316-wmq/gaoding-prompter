from array import array
import subprocess
import sys


def decode(*args):
    return subprocess.check_output(
        ["ffmpeg", "-v", "error", "-i", sys.argv[1], "-t", "15.1", *args, "pipe:1"],
        timeout=30,
    )


audio = array("h", decode("-vn", "-ac", "1", "-ar", "16000", "-f", "s16le"))
if sys.byteorder == "big":
    audio.byteswap()
video = decode("-an", "-vf", "scale=1:1,format=gray", "-f", "rawvideo")
flashes = [i / 25 for i, y in enumerate(video) if y > 128]
if flashes != [0.2, 7, 14.92] or len(video) != 375:
    raise SystemExit("Unexpected flash sequence")
for t in flashes:
    start, end = max(0, int((t - 0.18) * 16000)), min(len(audio), int((t + 0.18) * 16000))
    tone = [i for i in range(start, end) if abs(audio[i]) > 4000]
    if not tone or tone[-1] - tone[0] < 560:
        raise SystemExit(f"Missing or truncated tone at {t} s")
    error = tone[0] / 16 - t * 1000
    print(f"Flash {t:.2f} s, tone {tone[0] / 16000:.6f} s, offset {error:+.3f} ms")
    if abs(error) > 10:
        raise SystemExit("Synthetic sync tolerance exceeded")
