import AVKit
import SwiftUI
import UniformTypeIdentifiers

let accent = Color(red: 0.46, green: 0.95, blue: 0.8)

@main struct GaodingApp: App {
  var body: some Scene { WindowGroup { StudioView().tint(accent).preferredColorScheme(.dark) } }
}

struct StudioView: View {
  @StateObject private var phone = Mobile()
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
  func tools(_ title: String, _ icon: String, action: @escaping () -> Void) -> some View {
    Button(action: action) {
      VStack(spacing: 5) {
        Image(systemName: icon).font(.title3)
        Text(title).font(.caption)
      }.frame(maxWidth: .infinity, minHeight: 47)
    }
  }
  var body: some View {
    VStack(spacing: 10) {
      HStack {
        Label("稿定", systemImage: "waveform").font(.title2.bold()).foregroundStyle(accent)
        Spacer()
        if phone.recording {
          Text(phone.started, style: .timer).monospacedDigit().foregroundStyle(.red)
        }
        if phone.working { ProgressView() }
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
          prompter(g.size)
        }.clipShape(RoundedRectangle(cornerRadius: 22))
      }
      Text(phone.status).font(.caption).foregroundStyle(.secondary).lineLimit(2)
      HStack {
        tools("写稿", "square.and.pencil") {
          pace = false
          phone.stopSpeech()
          sheet = 1
        }.disabled(phone.recording)
        tools(phone.following ? "停止跟读" : "语音跟读", "waveform") {
          pace = false
          phone.voice()
        }
        tools("样式", "textformat.size") { sheet = 2 }
        tools("画面", "camera.filters") { sheet = 3 }
        tools("回开头", "backward.end") { phone.line = 0 }
      }.disabled(phone.working)
      HStack {
        Button(pace ? "暂停滚动" : "匀速排练") {
          phone.stopSpeech()
          pace.toggle()
        }.frame(maxWidth: .infinity)
        Button(action: phone.record) {
          ZStack {
            Circle().stroke(.white, lineWidth: 3).frame(width: 68, height: 68)
            RoundedRectangle(cornerRadius: phone.recording ? 6 : 29).fill(.red).frame(
              width: phone.recording ? 28 : 56, height: phone.recording ? 28 : 56)
          }
        }.accessibilityLabel(phone.recording ? "停止录像" : "开始录像").disabled(
          !phone.active || phone.working)
        Button("剪辑") {
          pace = false
          phone.shut()
          sheet = 4
        }.frame(maxWidth: .infinity).disabled(phone.working || phone.recording)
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
          WriteView(phone: phone)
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
  @ObservedObject var phone: Mobile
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
        Section("AI 写稿") {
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
              phone.script = String(text.prefix(10000))
              dismiss()
            }.disabled(Caption.plain(text).isEmpty || text.count > 10000)
          }
        }
    }.onAppear { text = phone.script }
  }
}
