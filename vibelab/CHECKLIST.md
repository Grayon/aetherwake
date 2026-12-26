# Vibe Lab 上架与 GitHub 单快照核对清单

**逐鲸 · Aetherwake**　｜　Grayon　｜　中国区首发　｜　`io.aetherwake.sky`　｜　`2.0.0`

> **版本已对齐。** [应用构建配置](../app/build.gradle.kts)声明 `versionName = "2.0.0"`、`versionCode = 2`。已从 Demo 和 Release 的 APK 清单读回相同的包名、版本名与版本码。

[商店文案](STORE_COPY.md) · [作品展示与包摘要](../docs/SHOWCASE.md) · [构建指南](../README.md) · [第三方开源许可声明](../THIRD_PARTY_NOTICES.md)

勾选项对应本次候选版本已核对的内容。设备体验、远端源码和平台回执分别验收。私有发布记录留存包摘要、验收日期、设备类型和异常发生的游戏时间。

## 01　商店文案与元数据

- [x] [vibelab.yaml](../vibelab.yaml) 中的六项正文与 [STORE_COPY.md](STORE_COPY.md) 对应的 `FIELD` 文本块逐字一致。三个长文本使用 `|-` 保留段落，末尾无额外换行。
- [x] `app.description` 从索引 0 开始就是 `【PICO Space Program 参赛作品】`。主推标语为单行。以下字符数按 YAML 解析值用 `len(list(text))` 计算，计入正文标点、空格与换行。

| 字段 | 字符数 | 核对结果 |
| --- | ---: | --- |
| `app.name` | 15 / 50 | 逐鲸 · Aetherwake，与启动器名称一致 |
| `app.slogan` | 24 / 80 | 骑上翼龙，穿过一整场风暴，去一头鲸的眼里看日出。 |
| `app.description` | 742 / 1,000 | 参赛前缀、段落与空行一致 |
| `version.name` | 5 / 50 | `2.0.0` |
| `version.notes` | 313 / 1,000 | 玩家更新说明 |
| `version.review_notes` | 584 / 1,000 | 四站评审路线 |

- [x] 分类 `game`，唯一标签 `vibelab_server_vibe_app_tag_action_shooter`。技术栈为 `android_spatial`，设备能力为 `[controller_support]`，开发工具与模型为 `Codex` 和 `GPT-6.3-Astra`，`teammates` 为空数组。
- [x] 可见性为 `public`，未填写 `version.contact_email` 和 `build.commit_sha`。首发时 CLI 从当前 Git HEAD 读取源码版本。
- [ ] 发布者确认 `build.repo_url` 的预填值 `https://github.com/Grayon/Aetherwake` 指向实际 GitHub 仓库。如需更改，在生成公开快照前更新并重新校验。
- [ ] 用 `pico-cli tool list --format json` 确认中国区发布命令为 `pico-release-cli-cn`，用 `pico-cli auth status --format json` 确认同区发布身份。凭据与原始回执仅留本机。

## 02　视觉与宣传物料

- [x] **应用图标**　[方形图标](assets/icon.png)与应用的标准图标使用同一份 1024 × 1024 PNG。圆形入口与 PICO 图标共用[云海、巨鲲、骑手三张图层](assets/icon_layers/)，[方形海报](assets/poster_square.png)另存。提交前核对当前工作流的上传格式，若要求 JPEG，从应用的方形图标另存经授权的送审副本。
- [x] **横版封面**　[landscape.png](assets/landscape.png) 为 2560 × 1440，符合 JPEG 或 PNG、最多 5 MB 的要求。
- [x] **详情宣传图**　`vibelab/assets/` 下 [01 启程夜港](assets/detail_01.jpg)、[02 巨鲲相望](assets/detail_02.jpg)、[03 八连齐射](assets/detail_03.jpg)、[04 雷暴舰战](assets/detail_04.jpg)、[05 极光护航](assets/detail_05.jpg)、[06 蚀日神鸟](assets/detail_06.jpg)、[07 晨曦恒稳](assets/detail_07.jpg) 已按序写入 `app.detail_images`。共 7 张，采用统一版式，以真实游戏画面配简短中文文案介绍游戏特色。均为 2560 × 1440 JPEG，每张不超过 5 MB。
- [x] **预告片**　`vibelab/media/Aetherwake-Trailer.mp4` 为 69.5 秒、1920 × 1080 的 H.264 / AAC 成片，72,202,076 字节，MP4 文件头有效，低于 500 MB。配套 [video_cover.jpg](assets/video_cover.jpg) 为 2560 × 1440，低于 5 MB。视频仅供本地上传，公开快照保留封面。
- [x] 对 `vibelab/assets/` 下全部 14 张图片及预告片核查文件大小、格式和隐私字节模式。图片可解码，PNG 无文本或 EXIF 块，JPEG 无 APP1、APP13 或 COM 段，未检出禁用标记。
- [ ] 在头显启动器和商店预览中复核图标分层、遮罩、透明边缘、封面裁切及详情宣传图顺序。全片回看锁定清音、弹道和断舰时的音画同步，检查左右声道及画面中的个人信息。

## 03　构建、离线包与自动化校验

按[构建指南](../README.md)准备 JDK 17、Android SDK 35 和 Build Tools 35.0.0。在项目根目录可复跑以下检查。

```bash
./gradlew testDebugUnitTest assembleRelease assembleDemo
./gradlew assembleDebug lintVitalRelease lintVitalDemo
```

- [x] **自动化测试**　43 组 JUnit 套件，**180 / 180** 通过，0 失败、0 错误、0 跳过。包含原有 123 项、32 项稳定性与生命周期回归测试，以及 25 项性能与基准测试。
- [x] **战役与专项回归**　[全程测试](../app/src/test/java/io/aetherwake/sky/GameTest.kt)在 24、72、90 Hz 模拟步长下均走完 18 章，在 2,100 秒胜利。扫锁、锁定音、双耳混音、生命周期、[音频负载](../app/src/test/java/io/aetherwake/sky/content/AudioBudgetTest.kt)与[全程模拟基准](../app/src/test/java/io/aetherwake/sky/RouteBudgetTest.kt)均通过。模拟步长不代表头显实测帧率。
- [x] **构建与签名**　按本次发版记录，Release、Demo、Debug 和 `lintVital` 通过。评审侧载包 `Aetherwake.apk` 使用测试证书，`apksigner v2` 验证通过。商店候选包 `Aetherwake-release-unsigned.apk` 未签名。两包的大小与 SHA-256 见[发布包审计](../docs/SHOWCASE.md)。
- [x] **双包审计**　两包均为 `io.aetherwake.sky`、`2.0.0`、`versionCode=2`、`arm64-v8a`、`debuggable=false`，各含 3 DEX。`ui-tooling=0`、`PreviewActivity=0`、`compose.material=0 / material3=0`。音频资源 `flight.awfx`、`flight.awhr` 均未压缩，随包音频署名和两份字体许可均与源文件逐字节一致。
- [ ] 核对正式分发签名与证书归属。代码或资源改动后重建，重读最终 APK 清单并复验签名、哈希和包内容。
- [ ] 在干净安装环境断网冷启动，确认无登录或在线下载提示。进入「云隘」「鲸歌」「沉城」「蚀日」「星归」，检查模型、音乐、音效和选章，再离线重启检查本机进度。

## 04　头显实机与模拟器空间体验

### 安装与启动

- [ ] 用 `pico-cli device list` 确认目标，模拟器和头显分别执行一次。把下列两处 `<device-serial>` 换成同一台目标设备的序列号。示例安装评审包，覆盖安装仅用于签名相同的旧包。签名冲突时先保护存档，不直接卸载。

```bash
pico-cli app install app/build/outputs/apk/demo/app-demo.apk --device '<device-serial>' --replace
pico-cli app launch io.aetherwake.sky --device '<device-serial>'
```

- [ ] 等夜港场景与「开始」「观看」「退出」可用。确认无黑屏、丢模型、跟踪等待卡死或崩溃。评审版走「章节选择」，「片段练习」只在调试版开放。

### 关键操作与通过条件

- [ ] **地平线与对焦**　坐稳后面向正前方启动。看「夜航」约 00:28–00:33 的翻滚，确认只有翼龙翻转。小幅转头，准星先移、翼龙随后侧飞。低头展开操作栏，试「回正」。在「深渊」与「鲸歌」复核双眼对焦、鲸眼尺度及近景舒适度，出现不适即停并记录时段。
- [ ] **手柄与拖拽**　选「开始」→ 暂停 →「章节选择」→「云隘」。约 7 秒后按住扳机扫过两处标记，检查金色瞄准、完整红菱形、清音及 `锁定 2 / 8`，松开后观察两发分别追踪。左右手柄分开测试，模拟器眼手模式另用鼠标左键拖动复测。
- [ ] **射击边界**　试单锁松手、八锁上限、耐久目标重复加锁和轻点空白直射。「赤渊」核对冰蓝锁定标记。「冰庭」或「烬雨」拦截追踪鱼雷，观察鲸犊独立的五格蓝色生命。
- [ ] **观影与接管**　主菜单选「观看」。分别试左手柄 X、低头操作栏及暂停菜单中的「接管飞龙」，核对接管时位置、敌情、分数与时钟连续。驾驶后 X 仅切换自动齐射。要重新观影，回主菜单再选「观看」。
- [ ] **暂停与选章**　右手柄 A 和画面下方暂停符号均可暂停。核对「继续飞行」、静音、回正、追踪中断后暂停与恢复。按[航程地图](../docs/SHOWCASE.md)走完上篇 8 章、下篇 10 章的入口，核对章名、起始时间、配乐和模式。选章从章首重开，失败后「从本关重试」恢复章首检查点。
- [ ] **鲸歌与声场**　手动进入「鲸歌」，用头向跟随蓝光，核对共鸣、加分和生命恢复上限。戴左右声道正确的耳机，小幅转头分辨来弹、断链与巨鲲呼吸。核对配乐和锁定音仍清楚，另听头显外放，检查断舰低频、暂停恢复和跨章处有无爆音、吞音或重复播放。
- [ ] **实机长测**　用最终候选版从「夜航」连续飞至 35:00 结算，再做反复选章、失败重试和前后台切换。记录持续帧率、帧时间峰值、温升、内存与音频中断。重点看旗舰断裂、密集鱼雷、熔岩和日轮，确认无崩溃、卡死或持续掉帧。异常记下章名、游戏秒、操作与复测结果。
- [ ] 实体头显和模拟器分开记录，注明版本、设备类型与操作方式。模拟器可验证流程与画面，双眼舒适度、手柄释放时延、持续性能和外放听感由实体头显验收。保留个体反馈，避免作出「零晕眩」承诺。

### 评委路线复演　·　3–5 分钟

- [ ] 全新安装评审包，按 `version.review_notes` 走一遍，连同菜单操作计时。依次「观看」夜航约 30 秒 → 鲸歌约 75 秒 → 星归至 34:46 → 结算前暂停切回上篇 → 云隘按 X 接管，完成双锁齐射。读秒取游戏时钟，全程不依赖存档或调试入口。

## 05　隐私脱敏与 GitHub 单快照

- [x] **忽略规则**　[.gitignore](../.gitignore) 排除本机配置、凭据、密钥、构建产物、性能记录、原始画稿、预告片和质检文件。`app/src/main/assets/`、`vibelab/assets/` 和 `vibelab.yaml` 均可跟踪。
- [x] **许可与署名**　[第三方开源许可声明](../THIRD_PARTY_NOTICES.md) 已对照[音频署名](../app/src/main/assets/audio/CREDITS.txt)、[Ma Shan Zheng OFL](../app/src/main/assets/notices/MaShanZheng-OFL.txt) 与 [Noto Serif SC OFL](../app/src/main/assets/notices/NotoSerifSC-OFL.txt) 核对。保留 KEMAR 测量与派生说明、VSCO 2 CE 的 CC0 1.0 来源和字体原署名。
- [x] **公开快照准备**　已准备公开版 README、路径白名单、历史清理与单根提交脚本，作者及提交者均指定为 **Grayon**。按白名单预检候选文件的文本、二进制、图片元数据及五份 Markdown，未授权命中 0，失效相对链接 0。
- [x] **本地历史**　核对本地 Git 作者与提交者为 Grayon。完成历史脱敏，核对每个提交的树、父子关系、时间与时区。确认全部候选源码、资源和文档已进入本地源提交。
- [x] **生成并复验分支**　从已核准的源提交生成 `github-release`。核对下方第一条命令仅返回 `1`，第二条仅返回提交自身，作者与提交者均为 Grayon。对最终分支全部 Git 对象中的文件重新扫描，要求未授权命中和失效相对链接均为 0，单文件小于 50 MB。

```bash
git rev-list --count github-release
git rev-list --parents -n 1 github-release
git log -1 --format='%an / %cn' github-release
git rev-parse github-release
```

- [ ] **只推送公开分支**　确认 GitHub 目标、可见性和权限后，仅推送 `github-release`。核对远端该分支与本地的完整 SHA 一致，确保没有额外分支或标签携带历史。用干净检出验证构建。
- [ ] **准备提审目录**　在独立的 `github-release` 检出中确认 HEAD 等于已推送的 SHA。将本地预告片放回 `vibelab/media/Aetherwake-Trailer.mp4`，复核 YAML 路径、文件摘要和跟踪状态。不要在开发分支上解析首发 HEAD。

## 06　提审与发布后验收

### 草稿预览、协议与提交

- [ ] 首次发布在核准的目录运行 `pico-release-cli-cn --json add`。此步骤会上传物料并创建云端草稿。核对 `data.valid`、`data.created_draft` 和回写的 `app.id`。已有应用先核实 ID，避免重复建档。
- [ ] 运行 `pico-release-cli-cn --json state <app-id>`，核对配置、本机状态和云端指向同一应用与可编辑版本。复核远端 SHA、工作区、最终 APK 和物料均未改变。
- [ ] 运行 `pico-release-cli-cn --json commit` 保存云端草稿。核对 `app_id`、`version_id`、仓库与版本。首次由 `add` 创建的草稿应返回 `data.mode = version_update`。若提示将替换其他草稿，先核对影响并取得明确批准，不预加 `--yes`。
- [ ] 使用本次回执中完整的 `data.preview_url` 打开预览，保留所有参数。逐屏核对参赛前缀、主推标语、换行、图序、视频封面、分类、能力和版本。由发布者亲自确认页面协议并明确同意提审。网页编辑后不要再次执行 `commit` 覆盖修改。
- [ ] 再查 `state`，确认仍是同一可编辑版本。仅在确认提审后，执行下方两种方式中的一种，核对提交回执与版本 ID。草稿已保存、提审已受理、构建通过和正式上架须分别记录。

| 目的 | 命令 |
| --- | --- |
| 仅提交一次 | `pico-release-cli-cn --json push` |
| 提交一次并等待，最长 30 分钟 | `pico-release-cli-cn --json push --wait --interval 10s --timeout 30m` |
| 只读续查，已提交后使用 | `pico-release-cli-cn --json state <app-id> --watch` |

- [ ] 超时或写入结果不明时先查 `state`。若首次分配未拿到 ID，先在平台核实是否已建草稿。切勿盲目重复 `add`、`commit` 或 `push`。构建失败或驳回时查看 `rejection_issues` 与 `next_action`，按原因修复并重新验收受影响的环节。

### 商店回归

- [ ] 待平台明确显示已上架后，在目标地区的商店重新查找「逐鲸 · Aetherwake」。核对 Grayon 署名、图标裁切、横幅、详情宣传图顺序、视频播放和音画同步。逐字检查文案、参赛前缀及 `2.0.0` 版本说明。
- [ ] 从商店新下载并安装，核对包名、版本和启动器图标。下载完成后断网首启，重走四站评审路线。若有可升级的旧版，再复核覆盖升级、存档、音量与辅助偏好。
- [ ] 对照已验收的候选包复测齐射、接管、选章、鲸歌和结算。归档脱敏后的商店链接、版本、快照 SHA、审核结论和回归结果。出现差异时保留复现步骤与游戏秒，修复后用同一路线复测。
