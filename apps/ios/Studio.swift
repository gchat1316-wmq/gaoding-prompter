import AVKit
import SwiftUI
import UniformTypeIdentifiers
import Vision

let accent = Color(red: 0.46, green: 0.95, blue: 0.8)

@main struct GaodingApp: App {
  var body: some Scene { WindowGroup { DeskView() } }
}

struct StudioView: View {
  @AppStorage("previewLimits") var limited = false
  @ObservedObject var phone: Mobile
  var exit: () -> Void
  @AppStorage("hidden") private var hidden = false
  @AppStorage("fullHD") private var fullHD = false
  @Environment(\.scenePhase) var phase
  @State private var sheet = 0
  @State private var pace = false
  @AppStorage("font") private var font = 24.0
  @AppStorage("shade") private var shade = 0.56
  @AppStorage("speed") private var speed = 190.0
  @State private var pos = CGSize(width: 12, height: 12)
  @State private var size = CGSize.zero
  @GestureState private var moving = CGSize.zero
  @GestureState private var resizing = CGSize.zero

  func prompter(_ bounds: CGSize) -> some View {
    let w = min(
      bounds.width, max(170, (size.width == 0 ? bounds.width - 24 : size.width) + resizing.width))
    let h = min(bounds.height, max(95, (size.height == 0 ? 192 : size.height) + resizing.height))
    let x = max(0, min(bounds.width - w, pos.width + moving.width))
    let y = max(0, min(bounds.height - h, pos.height + moving.height))
    return VStack(spacing: 0) {
      HStack {
        Text(phone.following ? "语音跟读" : pace ? "匀速滚动" : "手动提词").foregroundStyle(accent)
        Spacer()
        Capsule().fill(.white.opacity(0.6)).frame(width: 38, height: 4)
        Spacer()
        Text("\(phone.line+1) / \(phone.lines.count)")
      }.font(.caption).padding(.horizontal, 14).frame(height: 33).contentShape(Rectangle())
        .gesture(
          DragGesture(coordinateSpace: .global).updating($moving) { v, s, _ in s = v.translation }
            .onEnded { v in
              pos = CGSize(
                width: max(0, min(bounds.width - w, pos.width + v.translation.width)),
                height: max(0, min(bounds.height - h, pos.height + v.translation.height)))
            })
      ScrollViewReader { proxy in
        ScrollView {
          VStack(alignment: .leading, spacing: 8) {
            ForEach(phone.lines.indices, id: \.self) { i in
              Text(phone.lines[i]).font(.system(size: font, weight: .semibold)).foregroundStyle(
                phone.line == i ? accent : .white
              )
              .frame(maxWidth: .infinity, alignment: .leading).id(i).onTapGesture { phone.line = i }
            }
            Color.clear.frame(height: h)
          }.padding(.horizontal, 12).shadow(radius: 3)
        }.onChange(of: phone.line) { _, i in
          withAnimation(.easeOut(duration: 0.22)) { proxy.scrollTo(i, anchor: .top) }
        }
      }
    }.frame(width: w, height: h).background(
      .black.opacity(shade), in: RoundedRectangle(cornerRadius: 16)
    )
    .clipShape(RoundedRectangle(cornerRadius: 16))
    .overlay(alignment: .bottomTrailing) {
      Image(systemName: "arrow.down.right").frame(width: 44, height: 44).background(
        .black.opacity(0.25), in: Circle()
      )
      .gesture(
        DragGesture(coordinateSpace: .global).updating($resizing) { v, s, _ in s = v.translation }
          .onEnded { v in
            size = CGSize(
              width: min(
                bounds.width,
                max(170, (size.width == 0 ? bounds.width - 24 : size.width) + v.translation.width)),
              height: min(
                bounds.height,
                max(95, (size.height == 0 ? 192 : size.height) + v.translation.height)))
            pos = CGSize(
              width: max(0, min(pos.width, bounds.width - size.width)),
              height: max(0, min(pos.height, bounds.height - size.height)))
          })
    }.offset(x: x, y: y)
  }
  var body: some View {
    VStack(spacing: 10) {
      HStack {
        Button {
          pace = false
          phone.shut()
          exit()
        } label: {
          Label("首页", systemImage: "chevron.left")
        }.disabled(phone.recording || phone.working)
        Menu {
          ForEach(Framing.labels.indices, id: \.self) { i in
            Button(Framing.labels[i]) { phone.framing.index = i }
          }
          Divider()
          Button(fullHD ? "改用 720p 源" : "优先使用 1080p 源") {
            fullHD.toggle()
            if phone.active { phone.open() }
          }
        } label: {
          Text(Framing.labels[phone.framing.index] + " ▾").padding(8).background(
            .thinMaterial, in: Capsule())
        }.disabled(phone.recording || phone.working)
        Spacer()
        if phone.recording {
          Text(phone.started, style: .timer).monospacedDigit().foregroundStyle(.red)
        } else if limited {
          Text("限 3 分钟").font(.caption)
        }
        if phone.working { ProgressView() }
        Menu {
          Button("编辑台词") {
            pace = false
            phone.stopSpeech()
            sheet = 1
          }.disabled(phone.recording)
          Button("提词样式") { sheet = 2 }
          Button("美颜与滤镜") { sheet = 3 }
          Button("回到开头") { phone.line = 0 }
          Button("剪辑") {
            pace = false
            phone.shut()
            sheet = 4
          }.disabled(phone.recording)
        } label: {
          Image(systemName: "ellipsis.circle").frame(width: 44, height: 44).accessibilityLabel("更多")
        }.disabled(phone.working)
        Button(phone.active ? "切换镜头" : "打开镜头") { phone.open(phone.active) }.disabled(
          phone.working || phone.recording)
      }
      GeometryReader { g in
        ZStack(alignment: .topLeading) {
          Color(red: 0.1, green: 0.17, blue: 0.17)
          if let frame = phone.frame {
            Image(decorative: frame, scale: 1).resizable().scaledToFit().frame(
              width: g.size.width, height: g.size.height)
          } else {
            VStack {
              Spacer()
              Image(systemName: "video").font(.largeTitle)
              Text("点右上角打开镜头").font(.callout)
              Spacer().frame(height: 48)
            }.foregroundStyle(.secondary).frame(maxWidth: .infinity)
          }
          prompter(g.size).opacity(hidden ? 0 : 1).allowsHitTesting(!hidden).accessibilityHidden(
            hidden)
        }.clipShape(RoundedRectangle(cornerRadius: 22))
      }
      HStack {
        Button(hidden ? "显示提词" : "隐藏提词") { hidden.toggle() }
        Spacer()
        Button("原生") { phone.preset(false) }.foregroundStyle(
          phone.look.beauty + phone.look.light == 0 ? accent : .white)
        Button("美颜") { phone.preset(true) }.foregroundStyle(
          phone.look.beauty + phone.look.light > 0 ? accent : .white)
        Button(phone.framing.zoom == 1 ? "1×" : phone.framing.zoom == 1.5 ? "1.5×" : "2×") {
          phone.framing.zoom = phone.framing.zoom == 1 ? 1.5 : phone.framing.zoom == 1.5 ? 2 : 1
        }
      }.font(.subheadline).buttonStyle(.bordered)
      Text(phone.status).font(.caption).foregroundStyle(.secondary).lineLimit(2)
      HStack {
        Button(pace ? "暂停滚动" : "匀速排练") {
          phone.stopSpeech()
          pace.toggle()
        }.frame(maxWidth: .infinity)
        Button {
          phone.record(limited: limited)
        } label: {
          ZStack {
            Circle().stroke(.white, lineWidth: 3).frame(width: 68, height: 68)
            RoundedRectangle(cornerRadius: phone.recording ? 6 : 29).fill(.red).frame(
              width: phone.recording ? 28 : 56, height: phone.recording ? 28 : 56)
          }
        }.accessibilityLabel(phone.recording ? "停止录像" : "开始录像").disabled(
          !phone.active || phone.working)
        Button(phone.following ? "停止跟读" : "语音跟读") {
          pace = false
          phone.voice()
        }.frame(maxWidth: .infinity).disabled(phone.working)
      }.padding(.vertical, 5)
    }.padding(.horizontal, 14).background(Color(red: 0.06, green: 0.085, blue: 0.09))
      .task(id: pace) {
        while pace && !Task.isCancelled {
          let ms = Int(Double(phone.lines[phone.line].count) * 60000 / speed)
          do { try await Task.sleep(for: .milliseconds(max(700, ms))) } catch { return }
          guard phone.line + 1 < phone.lines.count else {
            pace = false
            return
          }
          phone.line += 1
        }
      }
      .onChange(of: phase) { _, p in
        if p == .background {
          phone.shut()
          pace = false
        }
      }
      .sheet(isPresented: Binding(get: { sheet > 0 }, set: { if !$0 { sheet = 0 } })) {
        if sheet == 1 {
          WriteView(
            phone: phone, entry: Manuscript(id: phone.selected ?? UUID(), text: phone.script))
        } else if sheet == 4 {
          ClipView(phone: phone)
        } else if sheet == 2 {
          VStack {
            Text("提词样式").font(.headline)
            Text("字号 \(Int(font))")
            Slider(value: $font, in: 16...44)
            Text("背景不透明度 \(Int(shade*100))%")
            Slider(value: $shade, in: 0...0.94)
            Text("每分钟 \(Int(speed)) 字")
            Slider(value: $speed, in: 60...420)
            Button("完成") { sheet = 0 }
          }.padding().presentationDetents([.medium])
        } else {
          VStack {
            Text("画面").font(.headline)
            Text("磨皮")
            Slider(value: $phone.look.beauty, in: 0...100)
            Text("提亮")
            Slider(value: $phone.look.light, in: 0...100)
            Picker("滤镜", selection: $phone.look.tone) {
              ForEach(Style.tones.indices, id: \.self) { i in Text(Style.tones[i]).tag(i) }
            }.pickerStyle(.segmented)
            Picker("背景", selection: $phone.look.scene) {
              ForEach(0..<4, id: \.self) { i in Text(Style.scenes[i]).tag(i) }
            }.pickerStyle(.segmented)
            HStack {
              Button("还原画面") { phone.look = Style() }
              Spacer()
              Button("完成") { sheet = 0 }
            }
          }.padding().presentationDetents([.medium])
        }
      }
  }
}

struct WriteView: View {
  @AppStorage("previewLimits") var limited = false
  @State private var plans = false
  @ObservedObject var phone: Mobile
  let entry: Manuscript
  @Environment(\.dismiss) var dismiss
  @State var text = ""
  @State var theme = ""
  @State var model = ""
  @State var url = ""
  @State var token = ""
  @State var draft = ""
  @State var notice = ""
  @State var online = !Draft.available
  @State var busy = false
  var body: some View {
    NavigationStack {
      Form {
        Section("口播稿") { TextEditor(text: $text).frame(minHeight: 170) }
        DisclosureGroup("AI 写稿") {
          TextField("主题、听众和要点", text: $theme, axis: .vertical)
          if Draft.available { Toggle("使用自选接口", isOn: $online) }
          if online {
            TextField("https://…/v1/chat/completions", text: $url).autocorrectionDisabled()
            TextField("模型名", text: $model).autocorrectionDisabled()
            SecureField("API Key（可选）", text: $token)
            Text("只向上述接口发送主题、要求和写稿提示词。密钥不会保存。").font(.caption)
          }
          Button(busy ? "正在生成…" : online ? "发送生成" : "本机生成") {
            busy = true
            Task { @MainActor in
              defer { busy = false }
              do {
                draft = try await Draft.make(
                  theme, style: "给新手，60 秒，口语自然", online: online, endpoint: url, model: model,
                  key: token)
                notice = "请核对事实再采用"
              } catch { notice = error.localizedDescription }
            }
          }.disabled(busy || theme.isEmpty)
          Text(notice)
          if !draft.isEmpty {
            TextEditor(text: $draft).frame(minHeight: 120)
            Button("采用草稿") {
              text = draft
              draft = ""
            }
          }
        }
      }.navigationTitle("写稿")
        .toolbar {
          ToolbarItem(placement: .cancellationAction) { Button("返回") { dismiss() } }
          ToolbarItem(placement: .confirmationAction) {
            Button("保存") {
              guard
                FreePreview.permits(phone.library, limited: limited, id: entry.id)
              else {
                plans = true
                return
              }
              phone.save(text, id: entry.id)
              dismiss()
            }.disabled(Caption.plain(text).isEmpty || text.count > 10000)
          }
        }
    }.onAppear { text = entry.text }.sheet(isPresented: $plans) { PlanView(full: true) }
  }
}

struct DeskView: View {
  @StateObject private var phone = Mobile()
  @State private var tab = 0
  @State private var camera = false
  @State private var chooser = false
  @AppStorage("previewLimits") var limited = false
  @State private var reading: Manuscript?
  @State private var afterReading: (() -> Void)?
  @State private var plans = false
  @State private var addingVideo = false
  @State private var editor: Manuscript?
  @State private var clip = false
  @State private var search = ""
  @State private var pasted = ""
  @State private var files = [URL]()
  @State private var importing = false
  @State private var types: [UTType] = [.plainText]
  @State private var pending = false
  @State private var notice = ""
  @State private var deletion: Manuscript?
  @AppStorage("front") var front = true
  @AppStorage("hidden") var hidden = false
  let brand = Color.blue
  var body: some View {
    Group {
      if camera {
        StudioView(phone: phone) {
          camera = false
          tab = 0
        }.tint(accent).preferredColorScheme(.dark)
      } else {
        NavigationStack {
          Group {
            switch tab {
            case 1: works
            case 3: copyPage
            case 4: profile
            default: home
            }
          }.navigationTitle(["台词库", "视频库", "拍摄", "文案", "我的"][tab])
            .safeAreaInset(edge: .bottom) {
              HStack {
                nav(0, "首页", "house.fill")
                nav(1, "作品", "film")
                nav(2, "拍摄", "plus.circle.fill")
                nav(3, "文案", "doc.text")
                nav(4, "我的", "person.fill")
              }.padding(.horizontal, 10).padding(.vertical, 8).background(.bar)
            }
        }.tint(brand).preferredColorScheme(.light)
      }
    }
    .sheet(isPresented: $chooser) {
      NavigationStack {
        VStack(spacing: 18) {
          Picker("镜头", selection: $front) {
            Text("前置").tag(true)
            Text("后置").tag(false)
          }.pickerStyle(.segmented)
          start("原生相机", "原色拍摄，关闭美颜、滤镜和背景", "camera", false)
          start("美颜相机", "自然磨皮与提亮，强度可调", "sparkles", true)
          Button("仅排练，不开镜头") {
            chooser = false
            camera = true
            hidden = false
          }
          Spacer(minLength: 0)
        }.padding().navigationTitle("选择相机")
          .toolbar {
            ToolbarItem(placement: .cancellationAction) { Button("返回首页") { chooser = false } }
          }
      }.tint(brand).presentationDetents([.height(450), .large]).presentationDragIndicator(.visible)
    }
    .sheet(isPresented: $plans) {
      PlanView(full: tab != 4 && phone.library.count >= FreePreview.capacity)
    }
    .sheet(
      item: $reading,
      onDismiss: {
        afterReading?()
        afterReading = nil
      }
    ) { m in
      NavigationStack {
        ScrollView {
          Text(m.text).font(.title3).lineSpacing(8).frame(maxWidth: .infinity, alignment: .leading)
            .padding().textSelection(.enabled)
        }
        .navigationTitle("台词全文").navigationBarTitleDisplayMode(.inline)
        .toolbar {
          ToolbarItem(placement: .cancellationAction) { Button("返回") { reading = nil } }
          ToolbarItem(placement: .confirmationAction) {
            Button("编辑") {
              afterReading = { editor = m }
              reading = nil
            }
          }
        }
        .safeAreaInset(edge: .bottom) {
          Button("开始提词") {
            afterReading = {
              phone.select(m)
              hidden = false
              chooser = true
            }
            reading = nil
          }.buttonStyle(.borderedProminent).padding()
        }
      }
    }
    .sheet(item: $editor) { m in
      WriteView(phone: phone, entry: m).tint(brand).onDisappear {
        if phone.library.contains(where: { $0.id == m.id }) {
          tab = 0
          search = ""
        }
      }
    }
    .sheet(isPresented: $clip, onDismiss: reload) { ClipView(phone: phone).tint(brand) }
    .fileImporter(isPresented: $importing, allowedContentTypes: types) { result in
      do {
        let url = try result.get()
        extract(url)
      } catch { notice = error.localizedDescription }
    }
    .alert(
      "删除这篇台词？", isPresented: Binding(get: { deletion != nil }, set: { if !$0 { deletion = nil } }),
      presenting: deletion
    ) { item in
      Button("删除", role: .destructive) { phone.remove(item) }
      Button("取消", role: .cancel) {}
    }
  }
  func start(_ title: String, _ hint: String, _ icon: String, _ beauty: Bool) -> some View {
    Button {
      chooser = false
      camera = true
      phone.start(front: front, beauty: beauty)
    } label: {
      HStack(spacing: 16) {
        Image(systemName: icon).font(.title2).frame(width: 36)
        VStack(alignment: .leading, spacing: 5) {
          Text(title).font(.headline)
          Text(hint).font(.caption).foregroundStyle(.secondary)
        }
        Spacer()
        Image(systemName: "chevron.right").font(.caption)
      }.padding().background(brand.opacity(0.08), in: RoundedRectangle(cornerRadius: 18))
    }
  }
  func nav(_ n: Int, _ name: String, _ image: String) -> some View {
    Button {
      if n == 2 { chooser = true } else { tab = n }
    } label: {
      VStack(spacing: 3) {
        Image(systemName: image).font(n == 2 ? .title : .title3)
        Text(name).font(.caption)
      }
      .foregroundStyle(n == 2 ? Color.pink : n == tab ? brand : Color.primary).frame(
        maxWidth: .infinity, minHeight: 50
      )
      .background(n == tab ? brand.opacity(0.09) : .clear, in: Capsule())
    }
  }
  var home: some View {
    List {
      Button {
        if !FreePreview.permits(phone.library, limited: limited) {
          plans = true
        } else {
          editor = Manuscript(text: "")
        }
      } label: {
        Label("新建台词", systemImage: "square.and.pencil").font(.headline).padding(.vertical, 8)
      }
      if phone.library.isEmpty && search.isEmpty {
        Button("示例台词　·　轻点查看全文") { reading = Manuscript(text: Mobile.example) }.foregroundStyle(
          .secondary)
      }
      ForEach(
        phone.library.filter { search.isEmpty || $0.text.localizedCaseInsensitiveContains(search) }
      ) { m in
        VStack(alignment: .leading, spacing: 8) {
          Button {
            reading = m
          } label: {
            VStack(alignment: .leading, spacing: 6) {
              let title = m.text.prefix(while: { !$0.isNewline }).prefix(16)
              let body = String(m.text.dropFirst(title.count)).trimmingCharacters(
                in: .whitespacesAndNewlines)
              Text(title).font(.headline).lineLimit(1)
              if !body.isEmpty {
                Text(body).font(.subheadline).foregroundStyle(.secondary).lineLimit(2)
              }
            }.frame(maxWidth: .infinity, alignment: .leading)
          }.buttonStyle(.plain)
          HStack {
            Text("\(m.text.count) 字 · " + m.date.formatted(.dateTime.month().day().hour().minute()))
              .lineLimit(1).font(
                .caption
              ).foregroundStyle(.secondary)
            Spacer()
            Button("编辑") { editor = m }.buttonStyle(.borderless)
            Button("开始提词") {
              phone.select(m)
              hidden = false
              chooser = true
            }.buttonStyle(.bordered).controlSize(.small)
          }
        }.padding(.vertical, 6).swipeActions { Button("删除", role: .destructive) { deletion = m } }
      }
    }.listStyle(.plain).searchable(text: $search, prompt: "搜索标题或正文")
      .toolbar {
        ToolbarItem(placement: .primaryAction) {
          Button("导入") {
            tab = 3
            pick(.plainText)
          }
        }
      }
  }
  func reload() {
    let fm = FileManager.default
    let folder = fm.urls(for: .documentDirectory, in: .userDomainMask)[0]
    let contents =
      (try? fm.contentsOfDirectory(
        at: folder, includingPropertiesForKeys: [.contentModificationDateKey],
        options: .skipsHiddenFiles)) ?? []
    func date(_ url: URL) -> Date {
      (try? url.resourceValues(forKeys: [.contentModificationDateKey]).contentModificationDate)
        ?? .distantPast
    }
    files = contents.filter { ["mov", "mp4", "m4v"].contains($0.pathExtension.lowercased()) }.sorted
    { date($0) > date($1) }
  }
  var works: some View {
    ScrollView {
      if pending { ProgressView("正在导入…") }
      if !notice.isEmpty { Text(notice).foregroundStyle(.secondary) }
      if files.isEmpty {
        ContentUnavailableView(
          "暂无作品", systemImage: "film", description: Text("拍摄完成后会自动保存到这里，也可以从文件导入视频。"))
      }
      LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 18) {
        ForEach(files, id: \.self) { url in
          VStack(alignment: .leading, spacing: 6) {
            Button {
              phone.last = url
              clip = true
            } label: {
              MovieCover(url: url)
            }.buttonStyle(.plain)
            HStack {
              Text(url.lastPathComponent).lineLimit(1).truncationMode(.middle).font(.caption)
              Spacer()
              let sub = url.deletingPathExtension().appendingPathExtension("srt")
              if FileManager.default.fileExists(atPath: sub.path) {
                ShareLink(item: sub) { Text("字幕").font(.caption) }
              }
              ShareLink(item: url) { Image(systemName: "square.and.arrow.up") }
            }
          }
        }
      }.padding(.horizontal)
    }
    .toolbar { Button("导入视频") { addingVideo = true }.disabled(pending) }
    .fileImporter(isPresented: $addingVideo, allowedContentTypes: [.movie]) { result in
      pending = true
      notice = ""
      Task { @MainActor in
        defer { pending = false }
        do {
          let url = try result.get()
          let imported = try await Task.detached {
            let access = url.startAccessingSecurityScopedResource()
            defer { if access { url.stopAccessingSecurityScopedResource() } }
            let ext = url.pathExtension.lowercased()
            guard ["mp4", "mov", "m4v"].contains(ext),
              try url.resourceValues(forKeys: [.isRegularFileKey]).isRegularFile == true,
              try await AVURLAsset(url: url).load(.isPlayable)
            else { throw CameraError("请选择可播放的 MP4、MOV 或 M4V 视频") }
            let dest = Mobile.destination(ext)
            try FileManager.default.copyItem(at: url, to: dest)
            return dest
          }.value
          phone.last = imported
          reload()
        } catch { notice = error.localizedDescription }
      }
    }
    .onAppear {
      notice = ""
      reload()
    }
  }
  var copyPage: some View {
    Form {
      Section("粘贴分享文案") {
        TextField("粘贴分享内容，自动移除网址", text: $pasted, axis: .vertical).lineLimit(3...6)
        Button("整理成台词") {
          draft(
            pasted.replacingOccurrences(of: "https?://\\S+", with: "", options: .regularExpression))
        }
      }
      Section("从文件提取") {
        Button {
          pick(.audio)
        } label: {
          Label("音频提取文案", systemImage: "waveform")
        }
        Button {
          pick(.movie)
        } label: {
          Label("视频提取文案", systemImage: "film")
        }
        Button {
          pick(.image)
        } label: {
          Label("图片识别文字", systemImage: "text.viewfinder")
        }
        Button {
          pick(.plainText)
        } label: {
          Label("导入纯文本文档", systemImage: "doc.text")
        }
      }
      if pending { ProgressView("正在本机提取…") }
      if !notice.isEmpty { Text(notice).foregroundStyle(.secondary) }
    }.disabled(pending)
  }
  var profile: some View {
    Form {
      Section {
        Toggle("收费预览", isOn: $limited)
        if limited { Button("稿定会员 ›") { plans = true } }
      } footer: {
        Text(limited ? "预览中 · 单次录像 3 分钟，最多 5 篇台词。不会扣费。" : "关闭时不限录像时长和台词数量。")
      }
      Section("拍摄设置") {
        Toggle("默认使用前置镜头", isOn: $front)
        Toggle("隐藏提词窗", isOn: $hidden)
      }
      Section("使用指南") {
        Text("新建台词，保存后点「开始提词」。向左滑动可以删除台词。")
        Text("选好镜头后，点比例切换构图。拖提词窗顶部移动，右下角缩放。红键录像，随时可以隐藏或显示台词。")
        Button("查看本机作品") { tab = 1 }
      }
      Section("稿定 0.6.0 · 开源免费") {
        Link(
          "电脑版与源代码", destination: URL(string: "https://github.com/gchat1316-wmq/gaoding-prompter")!)
      }
    }
  }
  func draft(_ source: String) {
    let text = source.trimmingCharacters(in: .whitespacesAndNewlines)
    guard !text.isEmpty, text.count <= 10000 else {
      notice = "请提供包含文字、长度不超过一万字的内容"
      return
    }
    notice = ""
    if !FreePreview.permits(phone.library, limited: limited) {
      plans = true
      return
    }
    editor = Manuscript(text: text)
  }
  func pick(_ type: UTType) {
    types = [type]
    importing = true
  }
  func extract(_ url: URL) {
    let type = types[0]
    pending = true
    notice = ""
    Task { @MainActor in
      defer { pending = false }
      do {
        let source = try await Task.detached { () -> String in
          let access = url.startAccessingSecurityScopedResource()
          defer { if access { url.stopAccessingSecurityScopedResource() } }
          if type == .plainText {
            guard (try url.resourceValues(forKeys: [.fileSizeKey]).fileSize ?? 0) < 100000 else {
              throw CameraError("请选择小于 100 KB 的纯文本")
            }
            return try String(contentsOf: url, encoding: .utf8)
          }
          if type == .image {
            let request = VNRecognizeTextRequest()
            request.recognitionLanguages = ["zh-Hans", "en-US"]
            try VNImageRequestHandler(url: url, options: [:]).perform([request])
            return (request.results ?? []).compactMap { $0.topCandidates(1).first?.string }.joined(
              separator: "\n")
          }
          return try await FileSpeech().words(url).map { $0.word }.joined()
        }.value
        draft(source)
      } catch { notice = error.localizedDescription }
    }
  }
}

struct MovieCover: View {
  let url: URL
  @State private var frame: CGImage?
  @State private var duration = ""
  var body: some View {
    Color.black.aspectRatio(0.85, contentMode: .fit)
      .overlay { if let frame { Image(decorative: frame, scale: 1).resizable().scaledToFill() } }
      .clipped()
      .overlay {
        Image(systemName: "play.circle.fill").font(.largeTitle).foregroundStyle(.white).shadow(
          radius: 4)
      }
      .overlay(alignment: .bottomTrailing) {
        Text(duration).font(.caption.monospacedDigit()).foregroundStyle(.white).padding(5)
          .background(.black.opacity(0.5), in: Capsule()).padding(6)
      }
      .clipShape(RoundedRectangle(cornerRadius: 16))
      .accessibilityLabel("播放与剪辑 " + duration)
      .task(id: url) {
        let asset = AVURLAsset(url: url)
        let generator = AVAssetImageGenerator(asset: asset)
        generator.appliesPreferredTrackTransform = true
        generator.maximumSize = CGSize(width: 540, height: 540)
        if let seconds = try? await asset.load(.duration).seconds, seconds.isFinite {
          duration = String(format: "%02d:%02d", Int(seconds) / 60, Int(seconds) % 60)
        }
        frame = try? await generator.image(at: .zero).image
      }
  }
}

struct PlanView: View {
  let full: Bool
  @Environment(\.dismiss) var dismiss
  @State private var selected = 1
  let prices = ["¥38 / 周", "¥188 / 年", "¥398 一次性"]
  var body: some View {
    ScrollView {
      VStack(spacing: 16) {
        HStack {
          Button("关闭") { dismiss() }
          Spacer()
          Text("收费预览").foregroundStyle(.secondary)
        }
        Image(systemName: "crown.fill").foregroundStyle(.blue).font(.largeTitle).padding(.top, 32)
        Text(full ? "已达到 5 篇台词上限" : "稿定会员").font(.title.bold())
        Text("会员不限录制时长和台词数量").foregroundStyle(.secondary)
        Text("免费版每次录制 3 分钟，最多保存 5 篇台词。").font(.footnote).padding(.bottom, 24)
        ForEach(prices.indices, id: \.self) { i in
          Button {
            selected = i
          } label: {
            HStack {
              Image(systemName: selected == i ? "checkmark.circle.fill" : "circle")
              Text(["周会员", "年会员", "终身买断"][i])
              Spacer()
              Text(prices[i]).bold()
            }.padding().background(.background, in: RoundedRectangle(cornerRadius: 16))
              .overlay(
                RoundedRectangle(cornerRadius: 16).stroke(
                  selected == i ? Color.blue : .secondary.opacity(0.2), lineWidth: 2))
          }.foregroundStyle(selected == i ? Color.blue : Color.primary)
        }
        Text(selected == 2 ? "一次性购买，不自动续费。" : "按所选周期自动续费，可在商店取消。").font(.footnote)
        Button {
          dismiss()
        } label: {
          Text("完成预览").frame(maxWidth: .infinity).padding(6)
        }.buttonStyle(.borderedProminent).buttonBorderShape(.capsule)
        Text("仅供预览，不会扣费或开通会员。").font(.caption).foregroundStyle(.secondary)
      }.padding(22)
    }.background(
      LinearGradient(colors: [.blue.opacity(0.09), .clear], startPoint: .top, endPoint: .bottom)
    ).preferredColorScheme(.light).tint(.blue)
  }
}
