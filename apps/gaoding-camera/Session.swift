import AVFoundation
import AppKit
import Combine

final class MovieSource {
  let asset: AVURLAsset
  let track: AVAssetTrack
  var reader: AVAssetReader?
  var output: AVAssetReaderTrackOutput?
  var next: CMSampleBuffer?
  var start = CMTime.zero
  var base = CMTime.zero
  init(_ url: URL) throws {
    asset = AVURLAsset(url: url)
    guard let v = asset.tracks(withMediaType: .video).first else {
      throw CameraError("文件中没有可解码的视频轨道")
    }
    track = v
  }
  func reset() {
    reader?.cancelReading()
    output = nil
    reader = nil
    next = nil
  }
  func frame(_ point: CMTime) throws -> CIImage? {
    if reader == nil {
      let r = try AVAssetReader(asset: asset)
      let data = AVAssetReaderTrackOutput(
        track: track,
        outputSettings: [kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA])
      guard r.canAdd(data) else { throw CameraError("文件编码不受支持") }
      r.add(data)
      guard r.startReading(), let first = data.copyNextSampleBuffer() else {
        throw r.error ?? CameraError("读取视频失败")
      }
      reader = r
      output = data
      next = first
      start = point
      base = first.presentationTimeStamp
    }
    guard let current = next, current.presentationTimeStamp - base <= point - start else {
      return nil
    }
    var latest = current
    next = output?.copyNextSampleBuffer()
    while let pending = next, pending.presentationTimeStamp - base <= point - start {
      latest = pending
      next = output?.copyNextSampleBuffer()
    }
    if next == nil {
      if let error = reader?.error { throw error }
      reset()
    }
    guard let pixel = latest.imageBuffer else { return nil }
    return CIImage(cvPixelBuffer: pixel).transformed(by: track.preferredTransform).normalized()
  }
}

final class Studio: NSObject, ObservableObject, AVCaptureVideoDataOutputSampleBufferDelegate,
  AVCaptureAudioDataOutputSampleBufferDelegate
{
  @Published var frame: CGImage?
  @Published var message = "选择镜头，或用演示视频预览效果"
  @Published var sourceName = "选择镜头"
  @Published var cameras = [AVCaptureDevice]()
  @Published var recording = false
  @Published var waiting = false
  @Published var hardwareID: String?
  @Published var style = Style() {
    didSet {
      let value = style
      queue.async { self.look = value }
    }
  }
  @Published var last: URL?
  @Published var began = Date()
  let queue = DispatchQueue(label: "studio.koubo.camera.frames", qos: .userInitiated)
  let session = AVCaptureSession()
  let renderer = Portrait()
  var clip: MovieSource?
  var timer: DispatchSourceTimer?
  var take: Take?
  var look = Style()
  var audioIn: AVCaptureDeviceInput?
  var audioOut: AVCaptureAudioDataOutput?
  var lastPreview = 0.0
  var sentError = false

  func refresh() {
    var kinds: [AVCaptureDevice.DeviceType] = [.builtInWideAngleCamera]
    if #available(macOS 14.0, *) {
      kinds += [.external, .continuityCamera, .deskViewCamera]
    } else {
      kinds.append(.externalUnknown)
    }
    let devices = AVCaptureDevice.DiscoverySession(
      deviceTypes: kinds, mediaType: .video, position: .unspecified)
    cameras = devices.devices.filter { $0.isConnected }
    if let id = hardwareID, !cameras.contains(where: { $0.uniqueID == id }) {
      hardwareID = nil
      queue.async {
        self.stop("视频源已断开")
        self.clearCamera()
        DispatchQueue.main.async {
          self.frame = nil
          self.message = "相机已断开，请重新选择"
        }
      }
    }
  }
  func clearCamera() {
    timer?.cancel()
    timer = nil
    clip = nil
    session.stopRunning()
    for input in session.inputs { session.removeInput(input) }
    for output in session.outputs { session.removeOutput(output) }
    audioIn = nil
    audioOut = nil
    sentError = false
  }
  func select(_ device: AVCaptureDevice) {
    guard !waiting && !recording else { return }
    waiting = true
    AVCaptureDevice.requestAccess(for: .video) { granted in
      DispatchQueue.main.async {
        self.waiting = false
        if granted {
          self.open(device.localizedName, device, nil)
        } else {
          self.message = "请在系统设置中允许口播相机使用摄像头"
        }
      }
    }
  }
  func open(_ name: String, _ device: AVCaptureDevice?, _ file: URL?) {
    guard !waiting && !recording else { return }
    sourceName = name
    hardwareID = device?.uniqueID
    frame = nil
    waiting = true
    message = "正在打开视频源…"
    queue.async {
      self.clearCamera()
      do {
        if let url = file {
          self.clip = try MovieSource(url)
          let t = DispatchSource.makeTimerSource(queue: self.queue)
          t.schedule(deadline: .now(), repeating: .milliseconds(33))
          t.setEventHandler { [weak self] in
            autoreleasepool {
              guard let self = self, let clip = self.clip else { return }
              let pts = CMClockGetTime(CMClockGetHostTimeClock())
              do {
                if let image = try clip.frame(pts) { try self.render(image, pts) }
              } catch { self.failure(error) }
            }
          }
          self.timer = t
          t.resume()
        } else if let device = device {
          let input = try AVCaptureDeviceInput(device: device)
          let out = AVCaptureVideoDataOutput()
          out.videoSettings = [
            kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA
          ]
          out.alwaysDiscardsLateVideoFrames = true
          out.setSampleBufferDelegate(self, queue: self.queue)
          if self.session.canSetSessionPreset(.hd1280x720) {
            self.session.sessionPreset = .hd1280x720
          }
          guard self.session.canAddInput(input) else { throw CameraError("无法使用该镜头，请关闭其他占用相机的程序") }
          self.session.addInput(input)
          guard self.session.canAddOutput(out) else { throw CameraError("不支持该视频源") }
          self.session.addOutput(out)
          self.session.startRunning()
          guard self.session.isRunning else { throw CameraError("相机启动失败，请检查权限或虚拟相机") }
        }
        DispatchQueue.main.async {
          self.waiting = false
          self.message = file == nil ? "已连接 · 等待或预览相机画面" : "循环预览 · 开始录像时从头播放"
        }
      } catch {
        self.clearCamera()
        DispatchQueue.main.async {
          self.waiting = false
          self.message = error.localizedDescription
        }
      }
    }
  }
  func render(_ input: CIImage, _ pts: CMTime) throws {
    let scale = min(1, 1280 / max(input.extent.width, input.extent.height))
    let box = CGRect(
      x: 0, y: 0, width: floor(input.extent.width * scale / 2) * 2,
      height: floor(input.extent.height * scale / 2) * 2)
    let result = try renderer.apply(input.cover(box), style: look)
    try take?.frame(result, pts, using: renderer)
    let now = ProcessInfo.processInfo.systemUptime
    if now - lastPreview >= 1 / 30, let picture = renderer.context.createCGImage(result, from: box)
    {
      lastPreview = now
      let recovered = sentError
      sentError = false
      DispatchQueue.main.async {
        self.frame = picture
        if recovered { self.message = "画面已恢复" }
      }
    }
  }
  func failure(_ error: Error) {
    if take != nil { stop(error.localizedDescription) }
    if sentError { return }
    sentError = true
    DispatchQueue.main.async {
      self.frame = nil
      self.message = "画面处理失败，请还原或重选镜头 · " + error.localizedDescription
    }
  }
  func captureOutput(
    _ output: AVCaptureOutput, didOutput sample: CMSampleBuffer,
    from connection: AVCaptureConnection
  ) {
    do {
      if output === audioOut {
        try take?.sound(sample)
      } else if output is AVCaptureVideoDataOutput, let image = sample.imageBuffer, clip == nil {
        try render(CIImage(cvPixelBuffer: image), sample.presentationTimeStamp)
      }
    } catch { failure(error) }
  }
  func audioOn() throws {
    guard let mic = AVCaptureDevice.default(for: .audio) else { throw CameraError("未找到系统麦克风") }
    let input = try AVCaptureDeviceInput(device: mic)
    let out = AVCaptureAudioDataOutput()
    out.setSampleBufferDelegate(self, queue: queue)
    session.beginConfiguration()
    guard session.canAddInput(input) else {
      session.commitConfiguration()
      throw CameraError("麦克风不可用")
    }
    session.addInput(input)
    guard session.canAddOutput(out) else {
      session.removeInput(input)
      session.commitConfiguration()
      throw CameraError("麦克风无法输出声音")
    }
    session.addOutput(out)
    session.commitConfiguration()
    audioIn = input
    audioOut = out
    if !session.isRunning { session.startRunning() }
    guard session.isRunning else { throw CameraError("录音启动失败") }
  }
  func audioOff() {
    if clip != nil && session.isRunning { session.stopRunning() }
    session.beginConfiguration()
    if let out = audioOut { session.removeOutput(out) }
    if let mic = audioIn { session.removeInput(mic) }
    audioIn = nil
    audioOut = nil
    session.commitConfiguration()
  }
  func record() {
    guard !waiting else { return }
    waiting = true
    if recording {
      queue.async { self.stop(nil) }
      return
    }
    AVCaptureDevice.requestAccess(for: .audio) { granted in
      self.queue.async {
        do {
          guard granted else { throw CameraError("请在系统设置中允许使用麦克风") }
          guard self.clip != nil || self.session.isRunning else { throw CameraError("请重新选择视频源") }
          let folder = FileManager.default.homeDirectoryForCurrentUser.appendingPathComponent(
            "Movies/稿定")
          try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
          try self.audioOn()
          let url = folder.appendingPathComponent(
            "稿定-\(Int(Date().timeIntervalSince1970*1000)).mp4")
          self.clip?.reset()
          self.take = try Take(url: url, mic: true)
          DispatchQueue.main.async {
            self.began = Date()
            self.recording = true
            self.waiting = false
            self.message = "录制中 · 仅保存画面和麦克风声音"
          }
        } catch {
          self.audioOff()
          DispatchQueue.main.async {
            self.waiting = false
            self.message = error.localizedDescription
          }
        }
      }
    }
  }
  func stop(_ reason: String?) {
    guard let file = take else { return }
    take = nil
    DispatchQueue.main.async {
      self.waiting = true
      self.message = "正在保存…"
    }
    audioOff()
    file.finish { problem in
      DispatchQueue.main.async {
        self.waiting = false
        self.recording = false
        if file.writer.status == .completed { self.last = file.url }
        self.message = problem ?? reason ?? "已保存至「影片 / 稿定」"
      }
    }
  }
}
