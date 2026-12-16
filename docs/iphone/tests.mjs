import assert from "node:assert/strict";
import { follow, captions, cuts, srt, suggest, map } from "./speech.js";
const pcm = new Float32Array(16000 * 4);
pcm.fill(0.4, 0, 16000);
pcm.fill(0.4, 48000);
const lines = captions(
  [
    { word: "今天介绍绿瓶编辑", start: 0, end: 0.55 },
    { word: "大家好", start: 3, end: 3.8 },
  ],
  4,
);
assert.equal(lines.length, 2);
assert.equal(suggest(lines[0].text, "今天介绍录屏编辑"), "今天介绍录屏编辑");
assert.equal(suggest("开会时间在三点", "开会时间在四点"), "开会时间在三点");
const gaps = cuts(pcm, lines);
assert.equal(gaps.length, 1);
assert.ok(Math.abs(map(3, gaps) - 1.4) < 1e-5);
assert.ok(srt(lines, gaps).includes("00:00:01,400"));
assert.deepEqual(cuts(pcm.fill(0), []), []);
let pos = 0;
const track = follow(
  ["今天介绍录屏编辑", "首先打开录制窗口", "然后选择屏幕区域"],
  () => pos,
  (n) => (pos = n),
);
track("首先打开");
assert.equal(pos, 1);
track("然后选择");
assert.equal(pos, 2);
track("今天介绍");
assert.equal(pos, 2);
track("今天介绍录屏");
assert.equal(pos, 0);
console.log("iPhone web checks passed");
