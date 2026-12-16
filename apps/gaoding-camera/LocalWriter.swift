import Foundation

enum LocalWriter {
  static var root: URL? { Bundle.main.resourceURL?.appendingPathComponent("Writer") }
  static var ready: Bool {
    guard #available(macOS 14, *), let root else { return false }
    return FileManager.default.isExecutableFile(
      atPath: root.appendingPathComponent("llama-cli").path)
      && FileManager.default.fileExists(atPath: root.appendingPathComponent("qwen.gguf").path)
  }
  static func generate(_ notes: String, style: String) throws -> String {
    guard ready, let root else { throw CameraError("请使用 macOS 14 以上或自选接口") }
    guard notes.utf8.count + style.utf8.count <= 3000 else {
      throw CameraError("本机模型适合短口播，请把要点缩短到约 900 字以内")
    }
    let privateDir = FileManager.default.temporaryDirectory.appendingPathComponent(
      UUID().uuidString)
    try FileManager.default.createDirectory(
      at: privateDir, withIntermediateDirectories: false, attributes: [.posixPermissions: 0o700])
    defer { try? FileManager.default.removeItem(at: privateDir) }
    let prompt = privateDir.appendingPathComponent("input.txt")
    let user = "主题与要点：\(notes)\n要求：\(style)".replacingOccurrences(of: "<|", with: "＜｜")
    let text = """
      <|im_start|>system
      根据要点写中文口播稿，直接用第二人称和听众说话。只说用户提供的内容，开头提问，然后分步骤说清楚做法，每句换行。不要自我介绍、标题、说明或编号。<|im_end|>
      <|im_start|>user
      主题与要点：早上不想运动。睡前把运动服放床头。醒来先穿上，走五分钟。
      要求：给新手，15 秒，轻松自然。<|im_end|>
      <|im_start|>assistant
      早上想多睡一会儿，一想到要运动就犯懒？
      试试今晚睡觉前，把运动服放在床头。
      明早睁眼就穿上，先出门走五分钟。
      从这五分钟开始，给自己一个轻松的早晨。<|im_end|>
      <|im_start|>user
      \(user)<|im_end|>
      <|im_start|>assistant

      """
    try Data(text.utf8).write(to: prompt)
    let process = Process()
    let output = Pipe()
    process.executableURL = root.appendingPathComponent("llama-cli")
    process.currentDirectoryURL = root
    process.environment = [
      "HOME": privateDir.path, "TMPDIR": privateDir.path, "LANG": "zh_CN.UTF-8",
    ]
    process.arguments = [
      "-m", root.appendingPathComponent("qwen.gguf").path, "-f", prompt.path, "--no-escape",
      "--no-conversation", "--no-display-prompt", "--no-warmup", "--simple-io",
      "-c", "4096", "-n", "680", "-t", "4", "--temp", "0.49", "--repeat-penalty", "1.08",
    ]
    process.standardInput = FileHandle.nullDevice
    process.standardOutput = output
    process.standardError = FileHandle.nullDevice
    try process.run()
    let timeout = DispatchWorkItem { if process.isRunning { process.terminate() } }
    DispatchQueue.global().asyncAfter(deadline: .now() + 120, execute: timeout)
    defer { timeout.cancel() }
    let bytes = output.fileHandleForReading.readDataToEndOfFile()
    process.waitUntilExit()
    let draft = String(decoding: bytes, as: UTF8.self).replacingOccurrences(
      of: "[end of text]", with: ""
    ).replacingOccurrences(of: "<|im_end|>", with: "").trimmingCharacters(
      in: .whitespacesAndNewlines)
    guard process.terminationStatus == 0, !draft.isEmpty else {
      throw CameraError("本机生成失败，请缩短要点或改用自选接口")
    }
    let cleaned = clean(draft)
    guard !cleaned.isEmpty else { throw CameraError("请补充要点后重新生成") }
    return cleaned
  }
  static func clean(_ draft: String) -> String {
    var lines = [String]()
    for part in draft.components(separatedBy: .newlines) {
      let line = part.trimmingCharacters(in: .whitespaces).replacingOccurrences(of: "**", with: "")
        .replacingOccurrences(of: #"^\d{1,2}[.、]\s+"#, with: "", options: .regularExpression)
      if line.isEmpty || line == "---" || line.hasPrefix("###") { continue }
      if lines.isEmpty
        && (["当然可以！", "当然可以。", "好的！", "好的。"].contains(line)
          || (line.hasPrefix("以下是") && (line.hasSuffix("：") || line.hasSuffix(":"))))
      {
        continue
      }
      lines.append(line)
    }
    return lines.joined(separator: "\n").replacingOccurrences(
      of: #"([。！？])([^”’」\s])"#, with: "$1\n$2", options: .regularExpression)
  }
}
