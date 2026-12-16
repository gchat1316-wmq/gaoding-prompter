import AVKit
import SwiftUI
import UniformTypeIdentifiers

struct ClipView: View {
  @ObservedObject var phone: Mobile
  @Environment(\.dismiss) var dismiss
  @State private var player = AVPlayer()
  @State private var original: URL?
  @State private var temp: URL?
  @State private var data: Transcript?
  @State private var lines = [Caption]()
  @State private var suggestions = [UUID: String]()
  @State private var video: URL?
  @State private var subtitle: URL?
  @State private var trim = true
  @State private var minimum = 900
  @State private var importing = false
  @State private var busy = false
  @State private var notice = "选择一段带声音的视频"
  func select(_ url: URL, temporary: Bool = false) {
    player.pause()
    player.replaceCurrentItem(with: AVPlayerItem(url: url))
    if let temp, temp != url { try? FileManager.default.removeItem(at: temp) }
    temp = temporary ? url : nil
    original = url
    data = nil
    lines = []
    suggestions = [:]
    video = nil
    subtitle = nil
    notice = "点生成字幕和分析静音，原片会保留"
  }
  func load(_ url: URL) {
    busy = true
    notice = "正在导入…"
    Task { @MainActor in
      defer { busy = false }
      do {
        let copy = try await Task.detached {
          let access = url.startAccessingSecurityScopedResource()
          defer { if access { url.stopAccessingSecurityScopedResource() } }
          guard ["mov", "mp4", "m4v"].contains(url.pathExtension.lowercased()),
            try url.resourceValues(forKeys: [.isRegularFileKey]).isRegularFile == true
          else { throw CameraError("请选择 MP4、M4V 或 MOV 视频") }
          let local = FileManager.default.temporaryDirectory.appendingPathComponent(
            UUID().uuidString
          ).appendingPathExtension(url.pathExtension)
          try FileManager.default.copyItem(at: url, to: local)
          return local
        }.value
        select(copy, temporary: true)
      } catch { notice = error.localizedDescription }
    }
  }
  func analyze(_ url: URL) {
    player.pause()
    busy = true
    notice = "正在本机识别普通话…"
    Task { @MainActor in
      defer { busy = false }
      let words: [Transcript.Word]
      var message = "没有识别出普通话"
      do { words = try await FileSpeech().words(url) } catch {
        words = []
        message = error.localizedDescription
      }
      do {
        let value = try await Task.detached { try Transcript.analyze(url, words: words) }.value
        data = value
        lines = value.cues
        suggestions = [:]
        notice = lines.isEmpty ? message + "。仍可剪静音。" : "请试听并核对字幕，点时间可以回放原片"
      } catch { notice = error.localizedDescription }
    }
  }
  func correct() {
    let script = Caption.plain(phone.script)
    suggestions = [:]
    for line in lines {
      let proposed = line.suggestion(script)
      if proposed != line.text { suggestions[line.id] = proposed }
    }
    notice = suggestions.isEmpty ? "未找到可确认的近似句，请手动核对" : "找到 \(suggestions.count) 处建议，点字幕下的建议逐条采用"
  }
  func export(_ value: Transcript, _ cuts: CutList) {
    player.pause()
    let file = Mobile.destination("mp4")
    let sub = file.deletingPathExtension().appendingPathExtension("srt")
    let text = cuts.srt(lines)
    busy = true
    notice = "正在导出，请保持应用在前台…"
    Task { @MainActor in
      defer { busy = false }
      do {
        try await Task.detached { try value.export(cuts, to: file) }.value
        video = file
        subtitle = nil
        if !text.isEmpty {
          try Data(text.utf8).write(to: sub, options: .withoutOverwriting)
          subtitle = sub
        }
        notice = "已保存到「文件 → 我的 iPhone → 稿定」"
      } catch { notice = error.localizedDescription }
    }
  }
  @ViewBuilder func options(_ value: Transcript) -> some View {
    let cuts = trim ? value.cuts(minimum: minimum, db: -40) : CutList(ranges: [])
    Section("成片") {
      Toggle("剪掉长静音", isOn: $trim)
      if trim { Stepper("静音至少 \(minimum) 毫秒", value: $minimum, in: 500...2500, step: 100) }
      Text(
        String(
          format: "原片 %.1f 秒 → 成片 %.1f 秒", Double(value.duration) / 1000,
          Double(cuts.map(value.duration)) / 1000))
      Button(lines.isEmpty ? "导出 MP4" : "导出 MP4 和 SRT") { export(value, cuts) }
      if let video {
        Text("上次导出 · 修改后请重新导出").font(.caption)
        ShareLink(item: video) { Label("分享成片", systemImage: "square.and.arrow.up") }
        if let subtitle {
          ShareLink(item: subtitle) { Label("分享字幕", systemImage: "captions.bubble") }
        }
      }
    }
    if !lines.isEmpty {
      Section("字幕 · \(lines.count) 条") {
        Button("按稿纠错") { correct() }
        ForEach($lines) { $line in
          VStack(alignment: .leading) {
            Button(Caption.time(line.start)) {
              player.seek(to: CMTime(value: Int64(line.start), timescale: 1000))
              player.play()
            }.font(.caption.monospacedDigit())
            TextField("留空以移除", text: $line.text, axis: .vertical)
              .onChange(of: line.text) { _, _ in suggestions[line.id] = nil }
            if let suggestion = suggestions[line.id] {
              Button("采用「\(suggestion)」") { line.text = suggestion }
            }
            if line.text != line.original {
              Button("恢复识别原文") { line.text = line.original }.font(.caption)
            }
          }.buttonStyle(.borderless)
        }
      }
    }
  }
  var body: some View {
    NavigationStack {
      Form {
        Section {
          if let last = phone.last { Button("最近录像") { select(last) } }
          Button("从文件导入") { importing = true }
          if let demo = Bundle.main.url(forResource: "input", withExtension: "mp4") {
            Button("试用样片") { select(demo) }
          }
          if let original {
            VideoPlayer(player: player).frame(height: 196)
            ShareLink(item: original) { Label("分享原片", systemImage: "square.and.arrow.up") }
            if data == nil || lines.isEmpty { Button("生成字幕和分析静音") { analyze(original) } }
          }
          HStack {
            if busy { ProgressView() }
            Text(notice).font(.callout)
          }
        }
        if let data { options(data) }
      }.disabled(busy).navigationTitle("字幕与剪辑")
        .toolbar {
          ToolbarItem(placement: .confirmationAction) { Button("完成") { dismiss() }.disabled(busy) }
        }
        .fileImporter(isPresented: $importing, allowedContentTypes: [.movie]) { result in
          do { load(try result.get()) } catch { notice = error.localizedDescription }
        }
    }.interactiveDismissDisabled(busy)
      .onAppear { if original == nil, let last = phone.last { select(last) } }
      .onDisappear { player.pause() }
  }
}
