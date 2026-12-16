import AVKit
import SwiftUI
import UniformTypeIdentifiers

final class Desk: ObservableObject {
  @Published var script = ""
  @Published var draft = ""
  @Published var topic = ""
  @Published var style = "60 秒，给新手，轻松自然"
  @Published var online = !Draft.available
  @Published var endpoint = ""
  @Published var model = ""
  @Published var tab = 0
  @Published var media: Transcript?
  @Published var lines = [Caption]()
  @Published var busy = false
  @Published var message = ""
  @Published var trim = true
  @Published var minimum = 900
  @Published var level = -40
  @Published var cuts = CutList(ranges: [])
  @Published var player = AVPlayer()
  @Published var trimmed = false
  let mint = Color(red: 0.44, green: 0.94, blue: 0.78)
  func recompute() {
    guard let media else { return }
    cuts = trim ? media.cuts(minimum: minimum, db: level) : CutList(ranges: [])
    if trimmed { preview(false) }
  }
  func preview(_ cut: Bool, at: Int? = nil) {
    guard let media else { return }
    do {
      if cut {
        player.replaceCurrentItem(with: AVPlayerItem(asset: try media.composition(cuts)))
      } else if trimmed || player.currentItem == nil || at == nil {
        player.replaceCurrentItem(with: AVPlayerItem(url: media.source))
      }
      trimmed = cut
      if let at {
        player.seek(
          to: CMTime(value: Int64(at), timescale: 1000), toleranceBefore: .zero,
          toleranceAfter: .zero)
        player.play()
      }
    } catch { message = error.localizedDescription }
  }
  func analyze(_ url: URL) {
    player.pause()
    message = "正在本机识别普通话和静音…"
    busy = true
    DispatchQueue.global(qos: .userInitiated).async {
      let result = Result { try Transcript.analyze(url) }
      DispatchQueue.main.async {
        self.busy = false
        switch result {
        case .success(let media):
          self.media = media
          self.lines = media.cues
          self.recompute()
          self.preview(false)
          self.message = media.cues.isEmpty ? "没有识别到普通话，仍可剪静音" : "点击时间试听原片，双击文字修改"
        case .failure(let e): self.message = e.localizedDescription
        }
      }
    }
  }
  func export(movie: Bool) {
    guard let media else { return }
    let panel = NSOpenPanel()
    panel.canChooseFiles = false
    panel.canChooseDirectories = true
    panel.allowsMultipleSelection = false
    panel.canCreateDirectories = true
    panel.prompt = "导出到这里"
    guard panel.runModal() == .OK, let folder = panel.url else { return }
    let base = folder.appendingPathComponent("稿定-\(Int(Date().timeIntervalSince1970*1000))")
    let video = base.appendingPathExtension("mp4")
    let subtitle = base.appendingPathExtension("srt")
    let list = movie ? cuts : CutList(ranges: [])
    let text = list.srt(lines)
    guard movie || !text.isEmpty else {
      message = "没有可导出的字幕"
      return
    }
    player.pause()
    busy = true
    message = "另存中，原片将保留…"
    DispatchQueue.global(qos: .userInitiated).async {
      let result = Result { () throws -> [URL] in
        var files = [URL]()
        if movie {
          try media.export(list, to: video)
          files.append(video)
        }
        if !text.isEmpty {
          do {
            try Data(text.utf8).write(to: subtitle, options: .withoutOverwriting)
            files.append(subtitle)
          } catch { throw CameraError(movie ? "视频已保存，字幕写入失败" : "字幕写入失败") }
        }
        return files
      }
      DispatchQueue.main.async {
        self.busy = false
        switch result {
        case .success(let files):
          self.message = "已导出 " + files.map(\.lastPathComponent).joined(separator: " 和 ")
          NSWorkspace.shared.activateFileViewerSelecting(files)
        case .failure(let e): self.message = e.localizedDescription
        }
      }
    }
  }
}

struct WorkshopPanel: View {
  @ObservedObject var desk: Desk
  let recent: URL?
  @Environment(\.dismiss) var dismiss
  @State private var key = ""
  @State private var find = ""
  @State private var replacement = ""
  @State private var suggestions = [Caption]()
  @State private var confirming = false
  @State private var replaceSource: URL?
  @State private var choosing = false
  func offer(_ url: URL) {
    if let media = desk.media, desk.lines != media.cues {
      replaceSource = url
      choosing = true
    } else {
      desk.analyze(url)
    }
  }
  func pick() {
    let panel = NSOpenPanel()
    panel.allowedContentTypes = [.movie]
    panel.allowsMultipleSelection = false
    if panel.runModal() == .OK, let url = panel.url { offer(url) }
  }
  func generate() {
    desk.busy = true
    desk.message = desk.online ? "正在请求指定服务…" : "本机正在写稿…"
    Task { @MainActor in
      defer { desk.busy = false }
      do {
        let output = try await Draft.make(
          desk.topic, style: desk.style, online: desk.online, endpoint: desk.endpoint,
          model: desk.model, key: key)
        guard !output.isEmpty else { throw CameraError("未生成文字，请调整主题") }
        desk.draft = output
        desk.message = "请核对事实，确认后点「采用草稿」"
      } catch { desk.message = error.localizedDescription }
    }
  }
  func editor(_ text: Binding<String>) -> some View {
    TextEditor(text: text).font(.system(size: 16)).lineSpacing(5).scrollContentBackground(.hidden)
      .padding(9).background(.white.opacity(0.065), in: RoundedRectangle(cornerRadius: 9))
  }
  var writing: some View {
    HStack(alignment: .top, spacing: 22) {
      VStack(alignment: .leading, spacing: 10) {
        Text("主题与要点").font(.headline)
        editor($desk.topic).frame(minHeight: 90)
        TextField("时长、听众和语气", text: $desk.style)
        Picker("生成方式", selection: $desk.online) {
          Text("本机模型").tag(false)
          Text("自选接口").tag(true)
        }.labelsHidden().pickerStyle(.segmented)
        if desk.online {
          TextField("https://…/v1/chat/completions", text: $desk.endpoint)
          TextField("模型名", text: $desk.model)
          SecureField("API Key（可选）", text: $key)
          Text("仅在发送时将主题和要求交给该接口。密钥不写入磁盘。").font(.callout).foregroundStyle(.secondary)
        } else {
          Text(
            Draft.apple
              ? "使用 Apple 智能在本机写稿。"
              : LocalWriter.ready
                ? "使用内置的千问 0.5B。建议提供两三个具体要点，生成后请核对事实。" : "本机模型需要 macOS 14 以上，可切换到自选接口。"
          )
          .foregroundStyle(.secondary)
        }
        Button(desk.online ? "发送生成" : "本机生成", action: generate).buttonStyle(.borderedProminent)
          .disabled(desk.topic.isEmpty || (!desk.online && !Draft.available))
      }.frame(width: 282)
      Divider()
      VStack(alignment: .leading, spacing: 10) {
        HStack {
          Text("口播稿").font(.headline)
          Spacer()
          Button("复制到剪贴板") {
            NSPasteboard.general.clearContents()
            NSPasteboard.general.setString(desk.script, forType: .string)
            desk.message = "已复制，请到「提词器」编辑页粘贴"
          }.disabled(desk.script.isEmpty)
        }
        editor($desk.script)
        Text("可粘贴现有稿件。按稿纠错使用此处的正文。").font(.callout).foregroundStyle(.secondary)
        if !desk.draft.isEmpty {
          HStack {
            Text("AI 草稿").foregroundStyle(desk.mint)
            Spacer()
            Button("舍弃") { desk.draft = "" }
            Button("采用草稿") {
              desk.script = desk.draft
              desk.draft = ""
              desk.message = "正文已更新"
            }.buttonStyle(.borderedProminent)
          }
          editor($desk.draft)
        }
      }
    }.textFieldStyle(.roundedBorder)
  }
  func suggest() {
    let plain = Caption.plain(String(desk.script.prefix(20000)))
    guard !plain.isEmpty else {
      desk.message = "请先在「AI 写稿」中填入口播稿"
      return
    }
    let lines = desk.lines
    desk.busy = true
    desk.message = "正在比对原稿…"
    DispatchQueue.global(qos: .userInitiated).async {
      let changes = lines.compactMap { c -> Caption? in
        let t = c.suggestion(plain)
        guard t != c.text else { return nil }
        var fixed = c
        fixed.text = t
        return fixed
      }
      DispatchQueue.main.async {
        desk.busy = false
        suggestions = changes
        confirming = !changes.isEmpty
        desk.message = changes.isEmpty ? "没有明确的近似句，可逐句修改或批量替换" : "请核对建议"
      }
    }
  }
  var editing: some View {
    VStack(alignment: .leading, spacing: 12) {
      HStack {
        Button("导入视频…", action: pick)
        Button("最近录像") { if let recent { offer(recent) } }.disabled(recent == nil)
        Text(desk.media?.source.lastPathComponent ?? "").lineLimit(1).truncationMode(.middle)
        Spacer()
        if desk.media != nil {
          Button("原片 SRT") { desk.export(movie: false) }.disabled(desk.lines.isEmpty)
          Button("导出 MP4 + SRT") { desk.export(movie: true) }.buttonStyle(.borderedProminent)
        }
      }
      if let media = desk.media {
        HStack(alignment: .top, spacing: 18) {
          VStack(alignment: .leading, spacing: 10) {
            VideoPlayer(player: desk.player).clipShape(RoundedRectangle(cornerRadius: 10))
            HStack {
              Button(desk.trimmed ? "回到原片" : "预览剪后视频") { desk.preview(!desk.trimmed, at: 0) }
                .disabled(desk.cuts.ranges.isEmpty)
              Spacer()
              Text(
                String(
                  format: "%.1f → %.1f 秒", Double(media.duration) / 1000,
                  Double(desk.cuts.map(media.duration)) / 1000)
              ).monospacedDigit().foregroundStyle(desk.mint)
            }
            Toggle("剪掉长静音  ·  \(desk.cuts.ranges.count) 处", isOn: $desk.trim)
            HStack {
              Picker("最短", selection: $desk.minimum) {
                ForEach([600, 900, 1500, 2000], id: \.self) { n in
                  Text(String(format: "%.1f 秒", Double(n) / 1000)).tag(n)
                }
              }
              Picker("阈值", selection: $desk.level) {
                ForEach([-48, -40, -32], id: \.self) { n in Text("\(n) dB").tag(n) }
              }
            }.disabled(!desk.trim)
            Text("保护字幕区间，两侧各保留 0.2 秒。").foregroundStyle(.secondary).font(.callout)
          }.frame(width: 315)
          Divider()
          VStack(alignment: .leading, spacing: 12) {
            HStack {
              Text("字幕  ·  \(desk.lines.count) 句").font(.headline)
              Spacer()
              Button("按稿纠错", action: suggest)
            }
            HStack {
              TextField("查找", text: $find)
              TextField("替换为", text: $replacement)
              Button("全部替换") {
                for i in desk.lines.indices {
                  desk.lines[i].text = desk.lines[i].text.replacingOccurrences(
                    of: find, with: replacement)
                }
              }.disabled(find.isEmpty)
            }.textFieldStyle(.roundedBorder)
            ScrollView {
              LazyVStack(spacing: 12) {
                ForEach($desk.lines) { $line in
                  HStack(alignment: .firstTextBaseline) {
                    Button(String(Caption.time(line.start).prefix(8))) {
                      desk.preview(false, at: line.start)
                    }.monospacedDigit().buttonStyle(.borderless).foregroundStyle(desk.mint)
                    TextField("留空跳过", text: $line.text, axis: .vertical).textFieldStyle(
                      .roundedBorder)
                    Button {
                      line.text = line.original
                    } label: {
                      Image(systemName: "arrow.uturn.backward")
                    }.help("还原为 " + line.original).disabled(line.original == line.text)
                  }
                }
              }
            }
          }
        }
      } else {
        VStack(spacing: 14) {
          Image(systemName: "captions.bubble").font(.system(size: 42)).foregroundStyle(desk.mint)
          Text("选择一段有声音的口播录像").font(.title3.bold())
          Text("在本机识别普通话、核对字幕和剪掉停顿，导出时保留原片。").foregroundStyle(.secondary)
        }.frame(maxWidth: .infinity, maxHeight: .infinity)
      }
    }
    .onChange(of: desk.trim) { _ in desk.recompute() }
    .onChange(of: desk.level) { _ in desk.recompute() }
    .onChange(of: desk.minimum) { _ in desk.recompute() }
  }
  var body: some View {
    VStack(alignment: .leading, spacing: 16) {
      HStack {
        Text("稿定  ·  创作").font(.title3.bold())
        Spacer()
        Picker("", selection: $desk.tab) {
          Text("AI 写稿").tag(0)
          Text("字幕与剪辑").tag(1)
        }.labelsHidden().pickerStyle(.segmented).frame(width: 260)
        Spacer()
        Button("完成") { dismiss() }
      }
      Divider()
      if desk.tab == 0 { writing } else { editing }
      Divider()
      HStack {
        if desk.busy { ProgressView().controlSize(.small) }
        Text(desk.message).foregroundStyle(.secondary).lineLimit(2)
      }.frame(minHeight: 24)
    }.padding(22).frame(width: 798, height: 548).background(
      Color(red: 0.055, green: 0.079, blue: 0.097)
    ).tint(desk.mint).preferredColorScheme(.dark)
      .disabled(desk.busy).interactiveDismissDisabled(desk.busy)
      .onChange(of: desk.tab) { _ in
        desk.player.pause()
        desk.message = ""
      }
      .onDisappear {
        desk.player.pause()
        key = ""
      }
      .alert("替换当前字幕？", isPresented: $choosing) {
        Button("取消", role: .cancel) {}
        Button("继续", role: .destructive) { if let url = replaceSource { desk.analyze(url) } }
      } message: {
        Text("新视频识别完成后，当前修改会被替换。")
      }
      .sheet(isPresented: $confirming) {
        VStack(alignment: .leading, spacing: 14) {
          Text("核对 \(suggestions.count) 处修改").font(.headline)
          List(suggestions) { c in
            if let old = desk.lines.first(where: { $0.id == c.id }) {
              Text(old.text).foregroundStyle(.secondary)
              Text("→ " + c.text).foregroundStyle(desk.mint)
            }
          }
          HStack {
            Spacer()
            Button("取消") { confirming = false }
            Button("应用修改") {
              let edits = Dictionary(uniqueKeysWithValues: suggestions.map { ($0.id, $0.text) })
              for i in desk.lines.indices {
                if let t = edits[desk.lines[i].id] { desk.lines[i].text = t }
              }
              confirming = false
              desk.message = "已按口播稿纠错"
            }.buttonStyle(.borderedProminent)
          }
        }.padding(18).frame(width: 450, height: 330)
      }
  }
}
