import AVFoundation
import SwiftUI
import UniformTypeIdentifiers

struct CameraWindow: View {
  @ObservedObject var studio: Studio
  @ObservedObject var desk: Desk
  @State private var showDesk = false
  let accents = Color(red: 0.44, green: 0.94, blue: 0.78)
  var locked: Bool { studio.waiting || studio.recording }
  func pick(_ isImage: Bool) {
    let panel = NSOpenPanel()
    panel.allowedContentTypes = isImage ? [.image] : [.movie]
    panel.allowsMultipleSelection = false
    guard panel.runModal() == .OK, let url = panel.url else { return }
    if isImage {
      let opts =
        [
          kCGImageSourceCreateThumbnailWithTransform: true,
          kCGImageSourceCreateThumbnailFromImageAlways: true,
          kCGImageSourceThumbnailMaxPixelSize: 2048,
        ] as CFDictionary
      guard let src = CGImageSourceCreateWithURL(url as CFURL, nil),
        let img = CGImageSourceCreateThumbnailAtIndex(src, 0, opts)
      else {
        studio.message = "照片无法解码，请换一张"
        return
      }
      studio.style.photo = CIImage(cgImage: img)
      studio.style.scene = 4
    } else {
      studio.open(url.lastPathComponent, nil, url)
    }
  }
  func slider(_ name: String, _ value: Binding<Double>) -> some View {
    VStack(spacing: 4) {
      HStack {
        Text(name)
        Spacer()
        Text("\(Int(value.wrappedValue))").monospacedDigit().foregroundColor(accents)
      }
      Slider(value: value, in: 0...100, step: 1)
    }
  }
  func heading(_ name: String, _ icon: String) -> some View {
    Label(name, systemImage: icon).font(.headline).foregroundColor(accents)
  }
  var controls: some View {
    VStack(alignment: .leading, spacing: 14) {
      HStack {
        heading("镜头与视频源", "video")
        Spacer()
        Button(action: studio.refresh) { Image(systemName: "arrow.clockwise") }.help("重新查找系统相机")
      }
      Menu {
        ForEach(studio.cameras, id: \.uniqueID) { camera in
          Button(camera.localizedName) { studio.select(camera) }
        }
        Divider()
        Button("选择本地视频…") { pick(false) }
        Button("演示镜头") {
          if let sample = Bundle.main.url(forResource: "demo", withExtension: "mp4") {
            studio.open("演示镜头", nil, sample)
          }
        }
      } label: {
        Text(studio.sourceName).lineLimit(1)
      }.controlSize(.large)
      Toggle("镜像画面", isOn: $studio.style.mirror).toggleStyle(.switch)
      Divider()
      heading("美颜", "sparkles")
      slider("磨皮", $studio.style.beauty)
      slider("提亮", $studio.style.light)
      Divider()
      heading("滤镜", "camera.filters")
      Picker("", selection: $studio.style.tone) {
        ForEach(Style.tones.indices, id: \.self) { idx in Text(Style.tones[idx]).tag(idx) }
      }.labelsHidden().pickerStyle(.segmented)
      slider("强度", $studio.style.amount).disabled(studio.style.tone == 0)
      Divider()
      heading("虚拟背景", "person.crop.rectangle")
      Picker("", selection: $studio.style.scene) {
        ForEach(0..<4, id: \.self) { idx in Text(Style.scenes[idx]).tag(idx) }
        if studio.style.photo != nil { Text("照片").tag(4) }
      }.labelsHidden().pickerStyle(.segmented)
      HStack {
        Button("选择照片…") { pick(true) }
        Spacer()
        Button("还原画面") { studio.style = Style() }
      }
      Spacer(minLength: 0)
    }.padding(20).frame(width: 316).background(Color.white.opacity(0.04))
  }
  var body: some View {
    HStack(spacing: 0) {
      VStack(spacing: 14) {
        HStack {
          Image(systemName: "circle.inset.filled").foregroundColor(
            studio.recording ? .red : accents)
          Text(studio.recording ? "正在录制" : "口播预览").font(.headline)
          Spacer()
          if studio.recording {
            Text(studio.began, style: .timer).monospacedDigit()
          } else {
            Button("AI 写稿") {
              desk.tab = 0
              desk.message = ""
              showDesk = true
            }.disabled(locked)
            Button("字幕与剪辑") {
              desk.tab = 1
              desk.message = ""
              showDesk = true
            }.disabled(locked)
          }
        }
        ZStack {
          Color.black.opacity(0.65)
          if let image = studio.frame {
            Image(decorative: image, scale: 1).resizable().scaledToFit()
          } else {
            VStack(spacing: 12) {
              Image(systemName: "video").font(.system(size: 35)).foregroundColor(accents)
              Text("在右侧选择镜头").font(.title3.bold())
              Text("支持系统相机、虚拟摄像头和本地视频").foregroundColor(.secondary)
            }
          }
        }.clipShape(RoundedRectangle(cornerRadius: 15))
        Text(studio.message).font(.callout).foregroundColor(.secondary).lineLimit(2).frame(
          minHeight: 32)
        HStack {
          Button(action: studio.record) {
            Label(
              studio.recording ? "停止录像" : "开始录像",
              systemImage: studio.recording ? "stop.fill" : "record.circle.fill"
            )
            .font(.headline).padding(.horizontal, 14).padding(.vertical, 5)
          }.controlSize(.large).buttonStyle(.borderedProminent).tint(.red)
            .disabled(studio.waiting || (studio.frame == nil && !studio.recording))
          Spacer()
          Button("查看文件") {
            if let url = studio.last { NSWorkspace.shared.activateFileViewerSelecting([url]) }
          }.disabled(studio.last == nil)
        }
      }.padding(20).frame(minWidth: 406, maxWidth: .infinity)
      controls.disabled(locked)
    }
    .frame(minHeight: 608)
    .background(Color(red: 0.047, green: 0.075, blue: 0.093))
    .preferredColorScheme(.dark).tint(accents)
    .sheet(isPresented: $showDesk) { WorkshopPanel(desk: desk, recent: studio.last) }
    .onAppear { studio.refresh() }
    .onReceive(
      NotificationCenter.default.publisher(for: .AVCaptureDeviceWasConnected).receive(
        on: DispatchQueue.main)
    ) { _ in studio.refresh() }
    .onReceive(
      NotificationCenter.default.publisher(for: .AVCaptureDeviceWasDisconnected).receive(
        on: DispatchQueue.main)
    ) { _ in studio.refresh() }
  }
}

final class AppDelegate: NSObject, NSApplicationDelegate, NSWindowDelegate {
  let studio = Studio()
  let desk = Desk()
  var window: NSWindow!
  func applicationDidFinishLaunching(_ notification: Notification) {
    let view = CameraWindow(studio: studio, desk: desk)
    window = NSWindow(
      contentRect: NSRect(x: 0, y: 0, width: 920, height: 660),
      styleMask: [.titled, .closable, .miniaturizable, .resizable], backing: .buffered, defer: false
    )
    window.delegate = self
    window.isReleasedWhenClosed = false
    window.title = "稿定  ·  口播相机  0.4"
    window.appearance = NSAppearance(named: .darkAqua)
    window.contentView = NSHostingView(rootView: view)
    window.center()
    window.makeKeyAndOrderFront(nil)
    NSApp.activate(ignoringOtherApps: true)
    let menu = NSMenu()
    let appMenu = NSMenu()
    appMenu.addItem(
      withTitle: "退出稿定口播相机", action: #selector(NSApplication.terminate(_:)), keyEquivalent: "q")
    let item = NSMenuItem()
    item.submenu = appMenu
    menu.addItem(item)
    let edit = NSMenu(title: "编辑")
    edit.addItem(withTitle: "撤销", action: Selector(("undo:")), keyEquivalent: "z")
    edit.addItem(withTitle: "剪切", action: #selector(NSText.cut(_:)), keyEquivalent: "x")
    edit.addItem(withTitle: "复制", action: #selector(NSText.copy(_:)), keyEquivalent: "c")
    edit.addItem(withTitle: "粘贴", action: #selector(NSText.paste(_:)), keyEquivalent: "v")
    edit.addItem(withTitle: "全选", action: #selector(NSText.selectAll(_:)), keyEquivalent: "a")
    let editItem = NSMenuItem()
    editItem.submenu = edit
    menu.addItem(editItem)
    NSApp.mainMenu = menu
  }
  func canClose() -> Bool {
    if desk.busy { return false }
    if studio.recording || studio.waiting {
      studio.message = "请先停止录像并等待视频保存"
      return false
    }
    return true
  }
  func windowShouldClose(_ sender: NSWindow) -> Bool { canClose() }
  func applicationShouldTerminate(_ sender: NSApplication) -> NSApplication.TerminateReply {
    canClose() ? .terminateNow : .terminateCancel
  }
  func applicationShouldTerminateAfterLastWindowClosed(_ sender: NSApplication) -> Bool { true }
}

@main enum Launch {
  static func main() {
    if CommandLine.arguments.count == 4 && CommandLine.arguments[1] == "--verify" {
      do {
        try verify(
          URL(fileURLWithPath: CommandLine.arguments[2]),
          URL(fileURLWithPath: CommandLine.arguments[3]))
      } catch {
        print("FAIL", error)
        exit(1)
      }
      return
    }
    if CommandLine.arguments.count == 4 && CommandLine.arguments[1] == "--verify-edit" {
      do {
        var data = try Transcript.analyze(URL(fileURLWithPath: CommandLine.arguments[2]))
        let url = URL(fileURLWithPath: CommandLine.arguments[3])
        let script = Caption.plain("大家好，欢迎来到稿定。今天介绍录屏编辑。首先打开录制窗口。然后选择屏幕区域。最后保存视频文件。")
        for i in data.cues.indices {
          let c = data.cues[i]
          data.cues[i].text = c.suggestion(script)
          print(c.original, "→", data.cues[i].text)
        }
        let list = data.cuts(minimum: 900, db: -40)
        print(data.duration, list.ranges, list.map(data.duration))
        try data.export(list, to: url)
        try Data(list.srt(data.cues).utf8).write(
          to: url.deletingPathExtension().appendingPathExtension("srt"),
          options: .withoutOverwriting)
        print("PASS")
      } catch {
        print("FAIL", error)
        exit(1)
      }
      return
    }
    if CommandLine.arguments.count == 2 && CommandLine.arguments[1] == "--verify-draft" {
      do {
        print(
          try LocalWriter.generate("如何让手机口播更自然。手机镜头与眼睛齐平，提词分短句，每句读完停一下。", style: "给新手，30 秒，轻松自然"))
      } catch {
        print(error)
        exit(1)
      }
      return
    }
    let app = NSApplication.shared
    let delegate = AppDelegate()
    app.setActivationPolicy(.regular)
    app.delegate = delegate
    withExtendedLifetime(delegate) { app.run() }
  }
  static func verify(_ input: URL, _ output: URL) throws {
    let processor = Portrait()
    let clip = try MovieSource(input)
    var audioReader: AVAssetReader?
    var audioSource: AVAssetReaderTrackOutput?
    if let audioTrack = clip.asset.tracks(withMediaType: .audio).first {
      let reader = try AVAssetReader(asset: clip.asset)
      let track = AVAssetReaderTrackOutput(
        track: audioTrack, outputSettings: [AVFormatIDKey: kAudioFormatLinearPCM])
      guard reader.canAdd(track) else { throw CameraError("无法添加测试音频") }
      reader.add(track)
      guard reader.startReading() else { throw CameraError("无法读取测试音频") }
      audioReader = reader
      audioSource = track
    }
    let writer = try Take(url: output, mic: audioSource != nil)
    var sound = audioSource?.copyNextSampleBuffer()
    var style = Style()
    style.light = 35
    style.beauty = 65
    style.tone = 1
    style.scene = 2
    for i in 0..<48 {
      try autoreleasepool {
        let pts = CMTime(value: Int64(i), timescale: 24)
        guard let frame = try clip.frame(pts) else { return }
        if i == 0 {
          for k in 0...5 {
            var test = style
            test.tone = k
            test.scene = k % 5
            test.photo = frame
            let image = try processor.apply(frame, style: test)
            guard processor.context.createCGImage(image, from: image.extent) != nil else {
              throw CameraError("滤镜无法输出")
            }
          }
        }
        try writer.frame(processor.apply(frame, style: style), pts, using: processor)
        while let buffer = sound,
          buffer.presentationTimeStamp < CMTime(value: Int64(i + 1), timescale: 24)
        {
          try writer.sound(buffer)
          sound = audioSource?.copyNextSampleBuffer()
        }
      }
    }
    if audioReader != nil && !writer.wroteAudio { throw CameraError("没有写入测试音频") }
    let done = DispatchSemaphore(value: 0)
    writer.finish { err in
      if let err = err { print(err) }
      done.signal()
    }
    guard done.wait(timeout: .now() + 10) == .success, writer.writer.status == .completed else {
      throw CameraError("测试片生成失败")
    }
    print("PASS")
  }
}
