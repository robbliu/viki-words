# 内置 TTS 引擎（sherpa-onnx + Kokoro）搭建与恢复

> 2026-12-05 起，sherpa-onnx AAR 与 Kokoro 模型**已用 git-lfs 进仓库**，正常 clone 就能拿到，不用再单独下载。本文档记录怎么校验、怎么重新获取、怎么接进构建。

## 一、仓库里都托管了什么

| 路径 | 内容 | 体积 | 角色 |
|---|---|---|---|
| `AnkiDroid/libs/sherpa-onnx.aar` | sherpa-onnx Java/Kotlin API + native so（arm64-v8a / armeabi-v7a / x86_64） | 50.0 MB | 推理框架（`OfflineTts`、`OfflineTtsKokoroModelConfig`） |
| `AnkiDroid/src/main/assets/tts/kokoro/model.int8.onnx` | Kokoro int8 声学模型 | 114.2 MB | 真正出声的模型 |
| `AnkiDroid/src/main/assets/tts/kokoro/voices.bin` | 音色向量表 | 28.2 MB | 取 sid：美音 `af_heart`=3、英音 `bf_emma`=21 |
| `AnkiDroid/src/main/assets/tts/kokoro/tokens.txt` | token 表 | 687 B | 模型配套 |
| `AnkiDroid/src/main/assets/tts/kokoro/lexicon-us-en.txt` / `lexicon-gb-en.txt` | 美/英音词典 | 5.9 MB / 6.4 MB | 音素化 |
| `AnkiDroid/src/main/assets/tts/kokoro/espeak-ng-data/` | espeak-ng 资源 | — | 音素化兜底 |

合计 assets 约 **165 MB**，APK 因为它是 323 MB 左右（arm64 单 abi）。

校验值（SHA-256，重下后先对一下）：

```
75635ea3b85a32d00094dcdd61a258aba87c160f7c264c304a7b3ae9d734195e  model.int8.onnx
1c5a5b983d3d50d8586d437a51f3faa2da7919ce76a013c081e65671a3447c29  voices.bin
4c766e2e74c9d33d595338c21fe3b305c73ba45d47e96a235675c33142a2ec50  sherpa-onnx.aar
```

## 二、新机器 / 换电脑怎么恢复

1. 装 git-lfs 并拉取真实文件（否则拿到的只是几十字节的指针文件）：

   ```bash
   git lfs install
   git clone git@github.com:robbliu/viki-words.git
   cd viki-words && git lfs pull
   ```

   只想补大文件：`git lfs pull --include "AnkiDroid/libs/*.aar,AnkiDroid/src/main/assets/tts/**"`

2. 确认 `AnkiDroid/libs/sherpa-onnx.aar` 是 50 MB 而不是 130 字节；`model.int8.onnx` 是 114 MB。
3. 按第三节出包。

> LFS 配额：GitHub 免费账号 1 GB 存储 / 1 GB 月流量，这套二进制约 215 MB，一次 clone 就吃掉 ~215 MB 流量，别有第二台机器反复 clone 就行。

## 三、构建

AAR 由 `AnkiDroid/build.gradle.kts` 直接引用：

```kotlin
// Viki Words：App 内置 TTS 引擎（sherpa-onnx，见 VikiKokoro.kt）
implementation(files("libs/sherpa-onnx.aar"))
```

出可覆盖安装的包（PowerShell 7，签名是 `CN=Screen Lock Release`，和手机上已装的同一条）：

```powershell
$env:JAVA_HOME='C:\Users\robb\opt\jdk-21.0.13.1+2'
$env:ANDROID_HOME='C:\Users\robb\AppData\Local\Android\Sdk'
$env:Path='C:\Users\robb\opt\mingit\cmd;'+$env:Path
cd C:\Users\robb\viki\anki-fork
& .\scripts\build-pc.ps1        # 产物拷到 C:\Users\robb\viki-build\out\，并打印签名 SHA-256
```

只做编译检查：`gradle :AnkiDroid:compileFullDebugKotlin -PabiFilter=arm64-v8a --console=plain`

> `scripts/build-pc.ps1` 里有中文注释，Windows PowerShell 5.1 会报 parser error，**必须用 pwsh 7 跑**。

## 四、运行时行为（对应代码）

- `VikiKokoro.kt`：`ASSET_ROOT="tts/kokoro"`、`ASSET_VERSION="kokoro-int8-v1_0"`。首次启动把 assets 拷到 `files/tts/kokoro-int8-v1_0/`，拷完写 `.ready`；改了模型就把 `ASSET_VERSION` 改掉，老目录会重解。
- 构造引擎时 **`assetManager` 必须传 `null`**：sherpa native 层拿到绝对路径却又有非空 assetManager 时，会去 assets 里找不到文件然后直接 `exit(-1)`，`try/catch` 拦不住（真机踩过，见提交 `17d0237ace`）。
- 文件完整性双保险：`model.int8.onnx` / `voices.bin` 任一 < 1 MB 就标记 `failed`，直接回退系统 TTS，不再尝试加载。
- 加载耗时参考（24031PN0DC / 骁龙 8 Gen 3，Android 16）：引擎 ready ≈ 2.4 s，首帧预热 ≈ 1.3 s，都在工作线程，不挡 UI。
- 朗读策略：所有单词/音节优先走包内预生成 mp3；**整句**走 Kokoro（音色和词音同源）。合成实测量级 RTF≈1.35（3.5 s 的句子要 4.7 s），所以学习卡一进来就 `VikiSpeaker.prefetchSentence()` 预合成前两句放 LRU（12 条，纯内存，随页面销毁），点喇叭 ≈ 0.14 s 出声。

## 五、真机自检

```powershell
$adb='C:\Users\robb\WorkBuddy\2026-10-30-00-08-27\adb-tools\platform-tools\adb.exe'
& $adb connect 192.168.31.84:32987
& $adb logcat -c
& $adb shell am start -n com.robb.vikiwords.debug/com.ichi2.anki.viki.VikiHomeActivity
& $adb logcat -d | Select-String 'VikiKokoro|VikiSpeech'
```

正常应看到：

```
VikiKokoro: engine ready in 2359ms
VikiKokoro: warm-up inference 1323ms
VikiKokoro: synth 'That roller coaster ride' 84690 samples in 4765ms (speed=0.9 sid=3)
VikiSpeech: prefetch done 'That roller coaster ride' cached=true
VikiSpeech: sentence via kokoro 'That roller coaster ride' speed=0.9 sid=3
```

若看到 `bind engine=com.xiaomi.mibrain.speech` 且没有 `sentence via kokoro`，说明引擎没起来走了系统 TTS 兜底——先查 `files/tts/kokoro-int8-v1_0/` 下文件是否完整（`run-as com.robb.vikiwords.debug ls -la files/tts/kokoro-int8-v1_0`）。

## 六、不想要这套引擎怎么办

1. 删 `AnkiDroid/src/main/assets/tts/`、`AnkiDroid/libs/sherpa-onnx.aar`；
2. 删掉 `build.gradle.kts` 里的 `implementation(files("libs/sherpa-onnx.aar"))`；
3. `VikiKokoro.isBroken()` 会一直是 true，`VikiSpeaker` 自动全程走系统 TTS，不需要改别的代码（代价是音色和不读中文）。
