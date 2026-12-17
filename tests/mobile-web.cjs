// Run from the repository root with Playwright and its WebKit browser installed.
const { webkit } = require("playwright");
const assert = require("node:assert/strict");
const path = require("node:path");
const root = path.resolve("docs/iphone");
async function test() {
  const browser = await webkit.launch();
  try {
    const p = await browser.newPage({
      viewport: { width: 390, height: 844 },
      isMobile: true,
      hasTouch: true,
      serviceWorkers: "block",
    });
    await p.route("https://localhost/**", (route) => {
      const url = new URL(route.request().url());
      const file = path.resolve(
        root,
        "." + (url.pathname === "/" ? "/index.html" : url.pathname),
      );
      if (
        url.origin !== "https://localhost" ||
        !file.startsWith(root + path.sep)
      )
        return route.abort();
      return route.fulfill({ path: file });
    });
    await p.goto("https://localhost/");
    const click = (s) => p.locator(s).first().click();
    await click("#nav4");
    assert(!(await p.isChecked("#preview")));
    await click("#preview");
    await click("#membership");
    assert.equal(await p.locator("#plans label").count(), 3);
    await click("#plans .primary");
    await click("#nav0");
    async function add(i) {
      await click("#create");
      await p.fill("#script", "稿件 " + i + "\n这是一篇测试稿。");
      await click("#saveText");
    }
    for (let i = 1; i <= 5; i++) await add(i);
    await click("#create");
    await p.waitForSelector("#plans[open]");
    await click("#plans .primary");
    await click("article button");
    await click("#change");
    await p.fill("#script", "改稿\n现在开始提词。");
    await click("#saveText");
    await p.reload();
    assert.equal(await p.locator("article").count(), 5);
    assert.equal(await p.locator("article strong").first().innerText(), "改稿");
    await click("article button:last-child");
    await click("#rehearse");
    await click("#goHome");
    await click("#nav1");
    await p.setInputFiles("#picker", path.join(root, "demo.mp4"));
    await p.waitForSelector("#editor[open]");
    await p.waitForSelector("#shelf video", { state: "attached" });
    await p.reload();
    await click("#nav1");
    await click("#shelf button");
    await p.locator("#review").evaluate((v) => v.play());
    await p.waitForFunction(
      () => document.querySelector("#review").currentTime > 0,
    );
    await click("#editor [data-close]");
    await click("#nav4");
    await click("#preview");
    await click("#nav0");
    await add(6);
    await click("#nav4");
    await click("#preview");
    await click("#nav0");
    await click("article button:nth-of-type(2)");
    await click("#saveText");
    assert.equal(await p.locator("article").count(), 6);
    console.log("PASS · 预览开关、5 篇上限、保留与编辑旧稿、视频持久化与回放");
  } finally {
    await browser.close();
  }
}
test().catch((error) => {
  console.error(error);
  process.exitCode = 1;
});
