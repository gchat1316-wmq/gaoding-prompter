import Foundation

@main enum DraftTest {
  static func main() async throws {
    precondition(LocalWriter.clean("当然可以！\n以下是一份样稿：\n---\n1. 先打开相机。然后看镜头。") == "先打开相机。\n然后看镜头。")
    let fixture = Data(#"{"choices":[{"message":{"content":"  我们先打开相机。  "}}]}"#.utf8)
    let text = try Draft.parse(fixture)
    precondition(text == "我们先打开相机。")
    precondition((try? Draft.parse(Data("{}".utf8))) == nil)
    do {
      _ = try await Draft.make(
        "录屏", style: "30 秒", online: true, endpoint: "http://invalid.invalid", model: "test",
        key: "")
      fatalError()
    } catch is CameraError {}
    print("PASS: API response and HTTP rejection")
    print("On-device availability:", Draft.available)
    if Draft.available && CommandLine.arguments.contains("--local") {
      let local = try await Draft.make(
        "如何让手机口播更自然", style: "15 秒", online: false, endpoint: "", model: "", key: "")
      precondition(!local.isEmpty)
      print(local)
    }
  }
}
