import AVFoundation
import Foundation

struct Caption: Identifiable, Equatable {
  let id = UUID()
  let start: Int
  var end: Int
  let original: String
  var text: String
  static func plain(_ s: String) -> [Character] {
    s.filter { $0.isLetter || $0.isNumber }.map { $0 }
  }
  func suggestion(_ script: [Character]) -> String {
    let value = Array(text)
    let n = value.count
    guard (5...24).contains(n), script.count >= n, value == Self.plain(text) else { return text }
    var best = min(3, n / 4) + 1
    var hit = text
    for i in 0...(script.count - n) {
      var distance = 0
      for j in 0..<n where value[j] != script[i + j] {
        let a = value[j]
        let b = script[i + j]
        if a.isNumber || b.isNumber || "零一二三四五六七八九十百千万亿两点".contains(a)
          || "零一二三四五六七八九十百千万亿两点".contains(b)
        {
          distance = 10
          break
        }
        distance += 1
        if distance > best { break }
      }
      if distance == 0 { return text }
      if distance < best {
        best = distance
        hit = String(script[i..<(i + n)])
      } else if distance == best && hit != String(script[i..<(i + n)]) {
        hit = text
      }
    }
    return hit
  }
  static func time(_ ms: Int) -> String {
    String(
      format: "%02d:%02d:%02d,%03d", ms / 3_600_000, ms / 60000 % 60, ms / 1000 % 60, ms % 1000)
  }
}

struct CutList {
  let ranges: [Range<Int>]
  func map(_ ms: Int) -> Int {
    var result = ms
    for gap in ranges {
      if ms <= gap.lowerBound { break }
      result -= min(gap.upperBound, ms) - gap.lowerBound
    }
    return result
  }
  func srt(_ cues: [Caption]) -> String {
    var n = 0
    var result = ""
    for c in cues {
      let text = c.text.split(whereSeparator: { $0.isNewline }).joined(separator: " ")
        .trimmingCharacters(in: .whitespaces)
      let a = map(c.start)
      let b = map(c.end)
      if text.isEmpty || b <= a { continue }
      n += 1
      result += "\(n)\n\(Caption.time(a)) --> \(Caption.time(b))\n\(text)\n\n"
    }
    return result
  }
}

struct Transcript {
  let source: URL
  let duration: Int
  var levels = [Int]()
  var cues = [Caption]()
  func cuts(minimum: Int, db: Int) -> CutList {
    let threshold = 32768 * pow(10, Double(db) / 20)
    var run = 0
    var c = 0
    var active = 0
    var gaps = [Range<Int>]()
    for i in 0...levels.count {
      let t = i * 20
      while c < cues.count && cues[c].end <= t { c += 1 }
      if i < levels.count && Double(levels[i]) < threshold
        && (c == cues.count || cues[c].start >= t + 20)
      {
        continue
      }
      if t - run >= max(500, minimum) { gaps.append((run + 200)..<(t - 200)) }
      if i < levels.count { active += 1 }
      run = t + 20
    }
    return CutList(ranges: active < 8 ? [] : gaps)
  }
  struct Word: Decodable {
    let start: Double
    let end: Double
    let word: String
  }
  struct Sentence: Decodable { let result: [Word]? }
  static func analyze(_ url: URL, words: [Word] = []) throws -> Transcript {
    let asset = AVURLAsset(url: url)
    guard let track = asset.tracks(withMediaType: .audio).first,
      !asset.tracks(withMediaType: .video).isEmpty
    else { throw CameraError("请选择包含声音的视频") }
    let seconds = asset.duration.seconds
    guard seconds.isFinite, seconds > 0, seconds <= 3600 else { throw CameraError("请选择一小时以内的口播视频") }
    var result = Transcript(source: url, duration: Int(seconds * 1000))
    #if !GAODING_IOS
      vosk_set_log_level(-1)
      guard
        let directory = Bundle.main.url(
          forResource: "vosk-model-small-cn-0.22", withExtension: nil),
        let model = vosk_model_new(directory.path)
      else { throw CameraError("找不到普通话模型") }
      defer { vosk_model_free(model) }
      guard let recognizer = vosk_recognizer_new(model, 16000) else {
        throw CameraError("无法启动语音识别")
      }
      defer { vosk_recognizer_free(recognizer) }
      vosk_recognizer_set_words(recognizer, 1)
    #endif
    let reader = try AVAssetReader(asset: asset)
    let output = AVAssetReaderTrackOutput(
      track: track,
      outputSettings: [
        AVFormatIDKey: kAudioFormatLinearPCM, AVSampleRateKey: 16000, AVNumberOfChannelsKey: 1,
        AVLinearPCMBitDepthKey: 16, AVLinearPCMIsFloatKey: false, AVLinearPCMIsBigEndianKey: false,
        AVLinearPCMIsNonInterleaved: false,
      ])
    guard reader.canAdd(output) else { throw CameraError("不支持该音轨") }
    reader.add(output)
    guard reader.startReading() else { throw reader.error ?? CameraError("音轨读取失败") }
    var samples = 0
    var power = 0
    var first = 0
    var last = 0
    var text = ""
    func flush() {
      guard !text.isEmpty else { return }
      if let prev = result.cues.last {
        first = max(first, prev.start + 1)
        result.cues[result.cues.count - 1].end = min(prev.end, first)
      }
      let end = min(result.duration, max(first + 450, last + 130))
      if first < end {
        result.cues.append(Caption(start: first, end: end, original: text, text: text))
      }
      text = ""
    }
    #if !GAODING_IOS
      func parse(_ ptr: UnsafePointer<CChar>?) throws {
        guard let ptr else { throw CameraError("没有收到识别结果") }
        let sentence = try JSONDecoder().decode(
          Sentence.self, from: Data(String(cString: ptr).utf8))
        appendWords(sentence.result ?? [])
      }
    #endif
    func appendWords(_ tokens: [Word]) {
      for term in tokens {
        let a = Int((term.start * 1000).rounded())
        let b = Int((term.end * 1000).rounded())
        if a - last >= 420 || text.count + term.word.count > 17 || b - first > 4800 { flush() }
        if text.isEmpty { first = max(0, a) }
        text += term.word
        last = b
      }
    }
    func accept(_ bytes: Data) throws {
      if bytes.isEmpty { return }
      try bytes.withUnsafeBytes { (raw: UnsafeRawBufferPointer) in
        for i in stride(from: 0, to: bytes.count, by: 2) {
          let v = Int(raw.loadUnaligned(fromByteOffset: i, as: Int16.self))
          power += v * v
          samples += 1
          if samples % 320 == 0 {
            result.levels.append(Int(sqrt(Double(power) / 320)))
            power = 0
          }
        }
        #if !GAODING_IOS
          let status = vosk_recognizer_accept_waveform(
            recognizer, raw.bindMemory(to: CChar.self).baseAddress, Int32(bytes.count))
          if status < 0 { throw CameraError("识别失败") }
          if status == 1 { try parse(vosk_recognizer_result(recognizer)) }
        #endif
      }
    }
    while let buffer = output.copyNextSampleBuffer() {
      try autoreleasepool {
        guard let block = buffer.dataBuffer else { throw CameraError("音轨不完整") }
        let start = Int((buffer.presentationTimeStamp.seconds * 16000).rounded())
        guard start <= result.duration * 16 + 16000 else { throw CameraError("音频时间戳不连续") }
        while start > samples { try accept(Data(count: 2 * min(4000, start - samples))) }
        let offset = max(0, samples - start) * 2
        let length = CMBlockBufferGetDataLength(block) - offset
        if length <= 0 { return }
        guard length % 2 == 0 else { throw CameraError("音频格式错误") }
        var blockData = Data(count: length)
        let status = blockData.withUnsafeMutableBytes {
          CMBlockBufferCopyDataBytes(
            block, atOffset: offset, dataLength: length, destination: $0.baseAddress!)
        }
        guard status == 0 else { throw CameraError("音频解码失败") }
        try accept(blockData)
      }
    }
    guard reader.status == .completed, samples >= 1024 else {
      throw reader.error ?? CameraError("音轨不可用")
    }
    #if GAODING_IOS
      appendWords(words)
    #else
      try parse(vosk_recognizer_final_result(recognizer))
    #endif
    flush()
    return result
  }
  func composition(_ cuts: CutList) throws -> AVMutableComposition {
    let asset = AVURLAsset(url: source)
    let edit = AVMutableComposition()
    var start = 0
    for gap in cuts.ranges + [duration..<duration] {
      guard start <= gap.lowerBound, gap.upperBound <= duration else { throw CameraError("剪辑时间无效") }
      if gap.lowerBound > start {
        let range = CMTimeRange(
          start: CMTime(value: Int64(start), timescale: 1000),
          duration: CMTime(value: Int64(gap.lowerBound - start), timescale: 1000))
        try edit.insertTimeRange(range, of: asset, at: edit.duration)
      }
      start = gap.upperBound
    }
    if let track = asset.tracks(withMediaType: .video).first {
      edit.tracks(withMediaType: .video).first?.preferredTransform = track.preferredTransform
    }
    return edit
  }
  func export(_ cuts: CutList, to url: URL) throws {
    let edit = try composition(cuts)
    guard
      let exporter = AVAssetExportSession(
        asset: edit, presetName: AVAssetExportPresetHighestQuality),
      exporter.supportedFileTypes.contains(.mp4)
    else { throw CameraError("无法编码 MP4") }
    exporter.outputFileType = .mp4
    exporter.outputURL = url
    let done = DispatchSemaphore(value: 0)
    exporter.exportAsynchronously { done.signal() }
    done.wait()
    guard exporter.status == .completed else { throw exporter.error ?? CameraError("导出失败") }
  }
}
