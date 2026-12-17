import AVFoundation
import CoreImage
import Foundation

@main
struct Checks {
  static func main() async throws {
    let saved = (1...6).map { Manuscript(text: String($0)) }
    precondition(FreePreview.duration == 180)
    for n in 0...6 {
      let library = Array(saved.prefix(n))
      precondition(FreePreview.permits(library, limited: true) == (n < 5))
      precondition(FreePreview.permits(library, limited: false))
      precondition(FreePreview.permits(library, limited: true, id: saved[0].id))
    }
    let portrait = CIImage(color: .black).cropped(to: CGRect(x: 0, y: 0, width: 720, height: 1280))
    for (index, size) in [
      (0, CGSize(width: 720, height: 1280)), (1, CGSize(width: 720, height: 406)),
      (4, CGSize(width: 720, height: 720)),
    ] {
      for zoom: CGFloat in [1, 1.5, 2] {
        let frame = Framing(index: index, zoom: zoom).apply(portrait)
        precondition(frame.extent.origin == .zero && frame.extent.size == size)
      }
    }
    let lines = Follower.split("大家好，欢迎来到稿定。\n今天介绍录屏编辑。\n首先打开录制窗口。")
    precondition(lines.count == 3)
    var follower = Follower()
    let time = Date()
    var cursor = follower.position("今天介绍录屏", lines: lines, current: 0, now: time)
    precondition(cursor == 1)
    cursor = follower.position(
      "今天介绍录屏", lines: lines, current: cursor, now: time.addingTimeInterval(8))
    precondition(cursor == 1)
    cursor = follower.position(
      "大家好欢迎", lines: lines, current: cursor, now: time.addingTimeInterval(8.1))
    precondition(cursor == 1)
    cursor = follower.position(
      "大家好欢迎来到稿定", lines: lines, current: cursor, now: time.addingTimeInterval(8.4))
    precondition(cursor == 0)
    var approximate = Follower()
    let next = approximate.position("来到稿定今天介绍绿屏编辑", lines: lines, current: 0)
    precondition(next == 1)
    let sample = URL(fileURLWithPath: "examples/input.mp4")
    let extracted = try await FileSpeech.audioTrack(from: sample)
    defer { try? FileManager.default.removeItem(at: extracted) }
    let audioTracks = try await AVURLAsset(url: extracted).loadTracks(withMediaType: .audio)
    precondition(!audioTracks.isEmpty)
    let data = try Transcript.analyze(
      sample,
      words: [
        .init(start: 0.03, end: 4.7, word: "大家好欢迎来到稿定今天介绍绿瓶编辑"),
        .init(start: 6.8, end: 8.1, word: "首先打开录制窗口"),
        .init(start: 11.3, end: 13, word: "最后保存视频文件"),
      ])
    precondition(data.cues.count == 3)
    let script = try String(contentsOfFile: "examples/script.txt", encoding: .utf8)
    var linesToExport = data.cues
    linesToExport[0].text = linesToExport[0].suggestion(Caption.plain(script))
    precondition(linesToExport[0].text.contains("录屏编辑"))
    let cuts = data.cuts(minimum: 900, db: -40)
    precondition(!cuts.ranges.isEmpty && cuts.map(data.duration) < data.duration)
    let text = cuts.srt(linesToExport)
    precondition(text.contains(Caption.time(cuts.map(data.cues[2].start))))
    let output = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
      .appendingPathExtension("mp4")
    defer { try? FileManager.default.removeItem(at: output) }
    try data.export(cuts, to: output)
    let result = AVURLAsset(url: output)
    let audio = result.tracks(withMediaType: .audio).first!.timeRange
    let picture = result.tracks(withMediaType: .video).first!.timeRange
    let skew = abs(audio.end.seconds - picture.end.seconds)
    precondition(
      abs(result.duration.seconds * 1000 - Double(cuts.map(data.duration))) < 100 && skew < 0.1)
    print(
      "PASS · 提词、停顿、回读、按稿纠错、SRT、静音剪辑和样片导出", data.duration, "→", cuts.map(data.duration),
      "ms，音画结束时间差", skew * 1000, "ms")
  }
}
