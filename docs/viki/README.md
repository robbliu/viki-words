# Viki Words

基于 AnkiDroid（GPL-3.0）二次开发的家庭自用背词 App：小学一年级至初三，内置北京版小学 + 北师大版初中词库，学习数据上报到考核平台。

## 目录

```
docs/
  SPEC.md                  需求与口径的单一事实来源（判定规则 / 评分 / 事件 / 接口）
  M0-build.md              编译验证步骤（含 CI 出包方案）
  schema/events.schema.json  上报事件 JSON Schema
  wordbank/schema.json       教材词包 JSON Schema
wordbank/
  registry.json            18 册教材登记表（BJ-1A…BJ-6B、BS-7A…BS-9B）
  BJ-1A.json               结构示例词包（SAMPLE，非教材原文）
templates/wordorder/       note type 模板：front.html / back.html / styling.css
preview/
  card-preview.html         浏览器直接打开看效果
  card-preview.png          渲染快照
tools/
  validate_wordbank.py      词包校验（纯标准库）
  build_apkg.py             词包 → apkg（genanki）
  requirements.txt
dist/                     生成产物：<书码>.apkg + manifest.json
anki-overlay/.github/workflows/build-debug.yml   云端出 APK
anki-src/                 上游源码（sparse clone，仅供核版本）
```

## 常用命令

```bash
# 校验词包（有 error 即退出码 1）
python3 tools/validate_wordbank.py wordbank/

# 生成 apkg
pip3 install -r tools/requirements.txt
python3 tools/build_apkg.py --wordbank wordbank --templates templates/wordorder --out dist

# 看卡片效果（浏览器打开）
preview/card-preview.html

# 刷新预览快照（需要 chromium + playwright）
python3 -c "import os;from playwright.sync_api import sync_playwright as s;b=s().start().chromium.launch(executable_path='/usr/local/bin/chromium',args=['--no-sandbox']);p=b.new_page(viewport={'width':1360,'height':900},device_scale_factor=2);p.goto('file://'+os.path.abspath('preview/card-preview.html'));p.wait_for_timeout(500);p.screenshot(path='preview/card-preview.png',full_page=True);b.close()"
```

## 当前状态

| 项 | 状态 |
|---|---|
| 需求口径（判定/评分/事件/接口） | ✅ v0.1 定稿，待 Q-02、Q-03 |
| 词库骨架（18 册登记 + schema + 校验） | ✅ 可运行 |
| note type 模板（单栏 / 夜间模式） | ✅ 已出预览 |
| apkg 生成链路 | ✅ 已产出 `dist/BJ-1A.apkg`（示例 5 词） |
| 真机（小米 14 Ultra）编译安装 | ⏳ 待设备接入 + CI 首次出包 |
| 真实教材词条录入 | ⏳ 需按教材目录逐单元校对，禁止凭记忆填充 |

## 约定

- 包名 `com.robb.vikiwords`（首个对外版本后不可再改）；仓库 `git@github.com:robbliu/viki-words.git`，提交署名 robb <robbliu@gmail.com>。

- 词条 `id` 一经确定永不修改（学习进度挂在它上面）。
- 例句一律自写或取开放语料，不摘抄教材原文。
- 卡片两栏布局不做在模板层（CSS `@media` 判的是 WebView 视口，桌面预览会误触发），M3 由 Compose 学习页按设备方向切换。

## fork 仓库状态（2026-11-28）

- 已 fork 并 clone：`git@github.com:robbliu/Anki-Android.git` → `anki-fork/`（shallow，131MB，基线 `639fb1a`）
- 已推首个改造提交 `e434c62`：`applicationId` 改 `com.robb.vikiwords`、加入 `.github/workflows/build-debug.yml`、新增 `VIKI.md`（改了什么/待做什么）
- CI：push 即触发 `build-debug`（`runs/46040800727`），产物是 Actions artifact（**下载需登录 GitHub**）
- 注意：fork 默认也跑了上游 8 个 workflow（单测/模拟器/截图/CodeQL），会抢时间，建议只留 `build-debug`


## 首个可运行包（2026-11-28）

- CI：`36f1ffa` 触发的 `build-debug`（`runs/46042397158`）**成功**，用上游 full/play 两 flavor × 4 ABI 出包
- artifact 里是**按 ABI 拆的 8 个 APK**，14 Ultra 取 `full/debug/AnkiDroid-full-arm64-v8a-debug.apk`（73 MB）
- 实机事实（`aapt2 dump badging`）：`com.robb.vikiwords.debug`、`versionCode=22600116`、`versionName=2.26.0alpha16-debug`、`minSdk=24`、`targetSdk=36`、`compileSdk=37`、仅 `arm64-v8a`
- 已装 14 Ultra 并成功启动（首启进 `IntroductionActivity`，中文界面正常）
- 待改：`application-label` 仍是 `AnkiDroid`，图标/启动页待换；workflow 产物路径已修正为 `AnkiDroid/build/outputs/apk/*/debug/*.apk`
- fork 上已 disable 6 个噪声 workflow（单测/模拟器/截图×2/CodeQL/lint），只留 `build-debug`
