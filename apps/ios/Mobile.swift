import AVFoundation
import CoreImage
import Speech
import SwiftUI

struct Follower {
  var pending = -1
  var previous = ""
  var lastTime = Date.distantPast
  static func clean(_ s: String) -> String { String(Caption.plain(s.lowercased())) }
  static func split(_ text: String) -> [String] {
    var lines = [String]()
    var line = ""
    for ch in text {
      if !ch.isNewline { line.append(ch) }
      if ch.isNewline || "。！？；".contains(ch) || line.count >= 21 {
        if !clean(line).isEmpty { lines.append(line) }
        line = ""
      }
    }
    if !clean(line).isEmpty { lines.append(line) }
    return lines.isEmpty ? ["请点写稿输入文字"] : lines
  }
  mutating func position(_ text: String, lines: [String], current: Int, now: Date = Date()) -> Int {
    let recent = String(Self.clean(text).suffix(20))
    guard lines.indices.contains(current), recent.count >= 3, recent != previous else {
      return current
    }
    previous = recent
    var chosen = current
    var best = 0.0
    for i in max(0, current - 4)..<min(lines.count, current + 6) {
      let before = i == 0 ? [] : Array(Self.clean(lines[i - 1]).suffix(14))
      let key = before + Array(Self.clean(lines[i]))
      for n in stride(from: min(key.count, recent.count, 14), through: 3, by: -1) {
        let tail = Array(recent.suffix(n))
        let start = max(0, before.count - n + 2)
        guard start <= key.count - n else { continue }
        var matched = false
        for j in start...(key.count - n) {
          var errors = 0
          for k in 0..<n where tail[k] != key[j + k] { errors += 1 }
          guard errors <= n / 5 else { continue }
          matched = true
          let score = Double(n) - Double(errors) * 1.6 - Double(abs(i - current)) * 0.12
          if score > best {
            chosen = i
            best = score
          }
        }
        if matched { break }
      }
    }
    if chosen == current {
      pending = -1
      return current
    }
    if chosen == current + 1 || (pending == chosen && now.timeIntervalSince(lastTime) < 2.2) {
      pending = -1
      return chosen
    }
    pending = chosen
    lastTime = now
    return current
  }
}

enum DeviceSpeech {
  static func supported() async throws -> SFSpeechRecognizer {
    let auth = await withCheckedContinuation { resume in
      SFSpeechRecognizer.requestAuthorization { resume.resume(returning: $0) }
    }
    guard auth == .authorized else { throw CameraError("需要在设置里允许语音识别") }
    guard let service = SFSpeechRecognizer(locale: Locale(identifier: "zh-CN")),
      service.isAvailable, service.supportsOnDeviceRecognition
    else { throw CameraError("本机普通话识别暂不可用。可以使用匀速提词或网页版本。") }
    return service
  }
}
final class FileSpeech {
  static func audioTrack(from url: URL) async throws -> URL {
    let audio = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
      .appendingPathExtension("m4a")
    guard
      let exporter = AVAssetExportSession(
        asset: AVURLAsset(url: url), presetName: AVAssetExportPresetAppleM4A)
    else { throw CameraError("无法提取原片声音") }
    exporter.outputURL = audio
    exporter.outputFileType = .m4a
    await withCheckedContinuation { done in exporter.exportAsynchronously { done.resume() } }
    guard exporter.status == .completed else {
      try? FileManager.default.removeItem(at: audio)
      throw exporter.error ?? CameraError("音轨提取失败")
    }
    return audio
  }
  var task: SFSpeechRecognitionTask?
  var finished = false
  func words(_ url: URL) async throws -> [Transcript.Word] {
    let service = try await DeviceSpeech.supported()
    let audio = try await Self.audioTrack(from: url)
    defer { try? FileManager.default.removeItem(at: audio) }
    let request = SFSpeechURLRecognitionRequest(url: audio)
    request.requiresOnDeviceRecognition = true
    request.shouldReportPartialResults = false
    return try await withCheckedThrowingContinuation { completion in
      func finish(_ result: Result<[Transcript.Word], Error>) {
        DispatchQueue.main.async { [self] in
          guard !finished else { return }
          finished = true
          task?.cancel()
          task = nil
          completion.resume(with: result)
        }
      }
      self.task = service.recognitionTask(with: request) { result, error in
        if let result, result.isFinal {
          finish(
            .success(
              result.bestTranscription.segments.map {
                Transcript.Word(
                  start: $0.timestamp, end: $0.timestamp + $0.duration, word: $0.substring)
              }))
        } else if let error {
          finish(.failure(error))
        }
      }
      DispatchQueue.main.asyncAfter(deadline: .now() + 90) {
        finish(.failure(CameraError("识别超时，请改用短片")))
      }
    }
  }
}

struct Manuscript: Identifiable, Codable {
  var id = UUID()
  var text: String
  var date = Date()
}
enum FreePreview {
  static let duration = 180
  static let capacity = 5
  static func permits(_ library: [Manuscript], limited: Bool, id: UUID? = nil) -> Bool {
    !limited || library.count < capacity || library.contains { $0.id == id }
  }
}
struct Framing {
  static let labels = ["9:16", "16:9", "3:4", "4:3", "1:1", "6:7", "7:6", "原比例"]
  var index = 0
  var zoom: CGFloat = 1
  func apply(_ image: CIImage) -> CIImage {
    let rect = image.extent
    let ratios: [CGFloat] = [
      9 / 16, 16 / 9, 3 / 4, 4 / 3, 1, 6 / 7, 7 / 6, rect.width / rect.height,
    ]
    let ratio = ratios[index]
    let width = (min(rect.width, rect.height * ratio) / 2).rounded() * 2
    let height = (min(rect.height, rect.width / ratio) / 2).rounded() * 2
    return image.transformed(
      by: CGAffineTransform(
        a: zoom, b: 0, c: 0, d: zoom, tx: width / 2 - rect.midX * zoom,
        ty: height / 2 - rect.midY * zoom)
    ).cropped(to: CGRect(x: 0, y: 0, width: width, height: height))
  }
}
final class Mobile: NSObject, ObservableObject, AVCaptureVideoDataOutputSampleBufferDelegate,
  AVCaptureAudioDataOutputSampleBufferDelegate
{
  @Published var frame: CGImage?
  @Published var status = "点「打开镜头」开始预览"
  @Published var active = false
  @Published var recording = false
  @Published var working = false
  @Published var following = false
  @Published var started = Date()
  static let example = "大家好，欢迎来到稿定。\n今天介绍录屏编辑。\n首先打开录制窗口。\n然后选择屏幕区域。\n最后保存视频文件。"
  @Published var script = UserDefaults.standard.string(forKey: "script") ?? Mobile.example {
    didSet {
      UserDefaults.standard.set(script, forKey: "script")
      lines = Follower.split(script)
      line = 0
      finder = Follower()
    }
  }
  @Published var lines = [String]()
  @Published var line = 0
  @Published var last: URL?
  @Published var look = Style() {
    didSet {
      let value = look
      queue.async { self.settings = value }
    }
  }
  @Published var library = [Manuscript]()
  var selected: UUID?
  func saveLibrary() {
    if let data = try? JSONEncoder().encode(library) {
      UserDefaults.standard.set(data, forKey: "scripts.v5")
    }
  }
  func select(_ entry: Manuscript) {
    selected = entry.id
    script = entry.text
    UserDefaults.standard.set(entry.id.uuidString, forKey: "selected")
  }
  func save(_ text: String, id: UUID?) {
    let entry = Manuscript(id: id ?? UUID(), text: text)
    library.removeAll { $0.id == entry.id }
    library.insert(entry, at: 0)
    select(entry)
    saveLibrary()
  }
  func remove(_ entry: Manuscript) {
    library.removeAll { $0.id == entry.id }
    if selected == entry.id {
      if let first = library.first {
        select(first)
      } else {
        selected = nil
        script = Self.example
        UserDefaults.standard.removeObject(forKey: "selected")
      }
    }
    saveLibrary()
  }
  @Published var framing = Framing() {
    didSet {
      let value = framing
      UserDefaults.standard.set(value.index, forKey: "ratio")
      queue.async { self.crop = value }
    }
  }
  private var crop = Framing()
  func preset(_ beauty: Bool) {
    if beauty {
      look.beauty = 46
      look.light = 20
    } else {
      look = Style()
    }
  }
  func start(front: Bool, beauty: Bool) {
    lens = front ? .front : .back
    preset(beauty)
    open()
  }
  private var finder = Follower()
  private let queue = DispatchQueue(label: "studio.koubo.iphone.capture", qos: .userInitiated)
  private let session = AVCaptureSession()
  private let renderer = Portrait()
  private var settings = Style()
  private var take: Take?
  private var recognition: SFSpeechAudioBufferRecognitionRequest?
  private var task: SFSpeechRecognitionTask?
  private var generation = 0
  private var lens: AVCaptureDevice.Position = .front
  private var ticket = 0
  override init() {
    super.init()
    lines = Follower.split(script)
    let defaults = UserDefaults.standard
    if let data = defaults.data(forKey: "scripts.v5"),
      let entries = try? JSONDecoder().decode([Manuscript].self, from: data)
    {
      library = entries
      selected = UUID(uuidString: defaults.string(forKey: "selected") ?? "")
    } else if defaults.string(forKey: "script") != nil {
      save(script, id: nil)
    }
    let idx = defaults.integer(forKey: "ratio")
    if Framing.labels.indices.contains(idx) {
      framing.index = idx
      crop = framing
    }

  }
  static func destination(_ ext: String) -> URL {
    FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
      .appendingPathComponent("稿定-\(UUID().uuidString.prefix(10))").appendingPathExtension(ext)
  }
  func open(_ flip: Bool = false) {
    guard !recording, !working else { return }
    stopSpeech()
    if flip { lens = lens == .front ? .back : .front }
    let side = lens
    ticket += 1
    let version = ticket
    working = true
    Task { @MainActor in
      let video = await AVCaptureDevice.requestAccess(for: .video)
      let audio = await AVCaptureDevice.requestAccess(for: .audio)
      guard version == ticket else { return }
      guard video, audio else {
        status = "请在设置中允许相机和麦克风"
        working = false
        return
      }
      queue.async {
        do {
          try self.configure(side)
          self.session.startRunning()
          guard self.session.isRunning else { throw CameraError("相机无法启动") }
          DispatchQueue.main.async {
            guard version == self.ticket else { return }
            self.active = true
            self.working = false
            self.status = "红键录像 · 提词窗不会入镜"
          }
        } catch {
          DispatchQueue.main.async {
            self.active = false
            self.working = false
            self.status = error.localizedDescription
          }
        }
      }
    }
  }
  private func configure(_ side: AVCaptureDevice.Position) throws {
    if session.isRunning { session.stopRunning() }
    session.beginConfiguration()
    defer { session.commitConfiguration() }
    session.outputs.forEach { session.removeOutput($0) }
    session.inputs.forEach { session.removeInput($0) }
    if UserDefaults.standard.bool(forKey: "fullHD") && session.canSetSessionPreset(.hd1920x1080) {
      session.sessionPreset = .hd1920x1080
    } else if session.canSetSessionPreset(.hd1280x720) {
      session.sessionPreset = .hd1280x720
    }
    guard
      let camera = AVCaptureDevice.default(.builtInWideAngleCamera, for: .video, position: side),
      let mic = AVCaptureDevice.default(for: .audio)
    else { throw CameraError("未找到摄像头或麦克风") }
    for dev in [camera, mic] {
      let input = try AVCaptureDeviceInput(device: dev)
      guard session.canAddInput(input) else { throw CameraError("相机或麦克风正被占用") }
      session.addInput(input)
    }
    let picture = AVCaptureVideoDataOutput()
    let sound = AVCaptureAudioDataOutput()
    picture.alwaysDiscardsLateVideoFrames = true
    picture.videoSettings = [kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA]
    picture.setSampleBufferDelegate(self, queue: queue)
    sound.setSampleBufferDelegate(self, queue: queue)
    guard session.canAddOutput(picture) else { throw CameraError("无法读取画面") }
    session.addOutput(picture)
    guard session.canAddOutput(sound) else { throw CameraError("无法读取音轨") }
    session.addOutput(sound)
    if let c = picture.connection(with: .video) {
      if c.isVideoOrientationSupported { c.videoOrientation = .portrait }
      if c.isVideoMirroringSupported {
        c.automaticallyAdjustsVideoMirroring = false
        c.isVideoMirrored = side == .front
      }
    }
  }
  func voice() {
    if following {
      stopSpeech()
      return
    }
    guard active else {
      status = "请先打开镜头"
      return
    }
    generation += 1
    let id = generation
    Task { @MainActor in
      do {
        let service = try await DeviceSpeech.supported()
        guard id == generation, active else { return }
        let request = SFSpeechAudioBufferRecognitionRequest()
        request.requiresOnDeviceRecognition = true
        request.shouldReportPartialResults = true
        finder = Follower()
        queue.async { self.recognition = request }
        following = true
        status = "正在听 · 停顿时稿子会等你"
        task = service.recognitionTask(with: request) { [weak self] result, error in
          DispatchQueue.main.async {
            guard let self, id == self.generation else { return }
            if let result {
              self.line = self.finder.position(
                result.bestTranscription.formattedString, lines: self.lines, current: self.line)
            }
            if error != nil || result?.isFinal == true {
              self.stopSpeech()
              self.status = "跟读已结束，可以重新开启"
            }
          }
        }
      } catch { status = error.localizedDescription }
    }
  }
  func stopSpeech() {
    generation += 1
    task?.cancel()
    task = nil
    following = false
    queue.async {
      self.recognition?.endAudio()
      self.recognition = nil
    }
  }
  func record(limited: Bool = false) {
    guard active, !working else { return }
    working = true
    let ending = recording
    queue.async {
      if ending {
        self.finish()
        return
      }
      do {
        let file = try Take(url: Self.destination("mp4"), mic: true)
        self.take = file
        if limited {
          self.queue.asyncAfter(deadline: .now() + .seconds(FreePreview.duration)) { [weak self, weak file] in
            guard let self, let file, self.take === file else { return }
            self.finish("已到 3 分钟，录像保存在作品中")
          }
        }
        DispatchQueue.main.async {
          self.recording = true
          self.started = Date()
          self.working = false
          self.status = "录制中 · 保持应用在前台"
        }
      } catch {
        DispatchQueue.main.async {
          self.working = false
          self.status = error.localizedDescription
        }
      }
    }
  }
  private func finish(_ message: String? = nil) {
    guard let file = take else { return }
    take = nil
    DispatchQueue.main.async {
      self.working = true
      self.status = "正在保存…"
    }
    file.finish { problem in
      DispatchQueue.main.async {
        if file.writer.status == .completed { self.last = file.url }
        self.recording = false
        self.working = false
        self.stopSpeech()
        self.status = problem ?? message ?? "已保存，点剪辑查看"
      }
    }
  }
  func captureOutput(
    _ output: AVCaptureOutput, didOutput sampleBuffer: CMSampleBuffer,
    from connection: AVCaptureConnection
  ) {
    do {
      if output is AVCaptureAudioDataOutput {
        recognition?.appendAudioSampleBuffer(sampleBuffer)
        try take?.sound(sampleBuffer)
      } else if let image = sampleBuffer.imageBuffer {
        let result = try renderer.apply(crop.apply(CIImage(cvPixelBuffer: image)), style: settings)
        try take?.frame(result, sampleBuffer.presentationTimeStamp, using: renderer)
        if let picture = renderer.context.createCGImage(result, from: result.extent) {
          DispatchQueue.main.async { if self.active { self.frame = picture } }
        }
      }
    } catch {
      settings = Style()
      if take != nil { finish(error.localizedDescription) }
      DispatchQueue.main.async {
        self.status = error.localizedDescription
        self.look = Style()
      }
    }
  }
  func shut() {
    ticket += 1
    stopSpeech()
    active = false
    frame = nil
    if !recording { working = false }
    queue.async {
      if self.take != nil { self.finish() }
      if self.session.isRunning { self.session.stopRunning() }
    }
  }
}
