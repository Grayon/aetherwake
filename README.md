<div align="center">

<img src="vibelab/assets/icon.png" width="104" alt="逐鲸 · Aetherwake 图标" />

# 逐鲸 · Aetherwake

**骑上翼龙，穿过一整场风暴，去一头鲸的眼里看日出**  
*Ride a wyvern across a storm and watch the sunrise in a sky-whale's eye — a native PICO OS 6 full-spatial flight adventure.*

![PICO Space Program 2026](https://img.shields.io/badge/PICO_Space_Program-2026-F59E0B)
![PICO Spatial SDK 6.3.4](https://img.shields.io/badge/PICO_Spatial_SDK-6.3.4-0EA5E9)
![Kotlin 2.1.20](https://img.shields.io/badge/Kotlin-2.1.20-7F52FF)
![Android API 35](https://img.shields.io/badge/Android-API_35_(arm64--v8a)-3DDC84)
![License: MIT](https://img.shields.io/badge/License-MIT-22C55E)

[宣传视频](#demo) · [特色画廊](#features) · [实机画面](#screenshots) · [快速上手](#first-flight) · [两幕十八章](#chapters) · [构建运行](#build) · [工程架构](#architecture) · [二次开发](CONTRIBUTING.md) · [项目展示报告](docs/SHOWCASE.md)

<br />

![逐鲸 · Aetherwake — 夜空云海中的巨鲲与翼龙少年](vibelab/assets/landscape.png)

</div>

> **云海尽头，有一座山在呼吸。**

夜港的油灯只照亮了脚下几块湿木板。四艘船越过山脊，山脊也在移动。直到一只琥珀色的眼睛从栈桥外缓缓游过，你才看清那是一头鲲。

《逐鲸 · Aetherwake》是 **PICO Space Program 2026** 参赛开源作品，一款取意于《逍遥游》的原生全空间单人飞行射击游戏。去时，你要追上捕鲸舰队。归途上，鲸犊就游在你的翼尖前，身后有一枚鱼雷正在转弯。

### 核心亮点 · Highlights

- **两幕十八章 · 35 分钟**　从夜港一路追至雷暴中心，随鲸群潜入青铜沉城，再从火山口攀上黑日当空的天穹。
- **504 米巨鲲 · 1∶1 空间尺度**　从鲸背飞到眼前，成年鲲始终保持同一尺寸。离得最近时，整副龙翼只占眼角一隅。
- **眼动追踪扫锁 · 自动齐射护航**　接入 PICO OS 6 原生眼动与手势追踪（凝视防抖 + 扫视零延迟 + 眨眼防掉锁 + 圆角胶囊凝视高亮），全视野导弹实时锁定，开启「自动齐射」可自动捕获并紧急拦截逼近弹体；支持坐站眼高平滑对齐与主菜单一键续飞存档章节。
- **20 首原创管弦乐章 · 50 条音效 · 实时双耳声场**　Sound R2 保留了原版锁定、发射和巨鲲喷水声，命中与击破反馈提高 2 dB。基于 MIT KEMAR 测量数据的 HRTF 随转头实时更新，让你听出炮火和来弹的方位。
- **地平线恒稳 · 随时接管**　翻滚留给翼龙，视野保持水平，尽量减轻晕动感。选「观看」随队巡航，按左手柄 **X** 就能接过缰绳。
- **原生 PICO Spatial · 100% 离线**　Kotlin 源码与精修 1024px PBR 原创资产一同开源，安装后无需账号或下载。当前源码验证覆盖 **47 组测试套件，213/213 全部通过**。

---

<a id="demo"></a>

## 🎬 宣传视频 · 68s Launch Trailer (v2.3.0)

<div align="center">

[![逐鲸 · Aetherwake 官方实机宣传片动图预览（点击观看或下载 1080p 有声完整版）](vibelab/assets/trailer_preview.gif)](https://github.com/Grayon/Aetherwake/releases/download/v2.3.0/Aetherwake-Trailer.mp4)

**▶ [观看 / 下载 68 秒 1080p CRF-18 官方实机宣传视频（帧级音画同步 · vH2 空间音效 · MP4）](https://github.com/Grayon/Aetherwake/releases/download/v2.3.0/Aetherwake-Trailer.mp4)** · **[直接下载 v2.3.0 侧载安装包（APK）](https://github.com/Grayon/Aetherwake/releases/download/v2.3.0/Aetherwake-v2.3.0.apk)**  
*（上方为宣传片精选镜头的压缩动图预览，点击动图或链接可打开 GitHub Release `v2.3.0` 中的 1080p 无 UI 实机有声视频与安装包）*

</div>

---

<a id="features"></a>

## ✨ 核心卖点画廊 · Feature Showcase

| 01 · 原生空间冒险 | 02 · 1:1 空间巨物美学 |
| :---: | :---: |
| ![夜港栈桥上，提灯照亮少年与翼龙](vibelab/assets/detail_01.jpg) | ![琥珀色鲸眼映出霞光，翼龙贴着眼睑掠过](vibelab/assets/detail_02.jpg) |
| **夜港启程 · 三十五分钟逐鲸诗篇**<br>握紧缰绳，跃入深蓝云海。整段单人航程都能离线体验。 | **504米巨鲲 · 咫尺相望**<br>飞到与巨鲲并肩的地方，看云隙里的朝霞落进它的眼睛。 |

| 03 · 直觉空间战斗 | 04 · 史诗空战与 3D 空间声场 |
| :---: | :---: |
| ![转头扫过护卫阵列，红色锁定菱形沿弧线亮起](vibelab/assets/detail_03.jpg) | ![雷暴中导弹绕过捕鲸舰，火光沿舰身炸开](vibelab/assets/detail_04.jpg) |
| **视线所及 · 八连音符齐射**<br>听清音一声声叠上去。扫得快慢，由你决定这句旋律的节奏。 | **穿雷暴 · 斩铁链 · 破捕鲸舰队**<br>循来弹声转头，沿鲸背上的铁索找到绞盘，打断牵引。 |

| 05 · 极光冰海护航 | 06 · 东方奇幻终局奇观 |
| :---: | :---: |
| ![冰峰与极光下，翼龙贴水追随蓝色鲸犊](vibelab/assets/detail_05.jpg) | ![日全食下，青铜神鸟展开羽轮，炽束横扫云海](vibelab/assets/detail_06.jpg) |
| **守望鲸犊 · 穿越翡翠极光冰原**<br>小鲸游在翼尖前。替它截住鱼雷，穿过冰隙，潜入沉城。 | **冲出炽浪 · 直面蚀日青铜神鸟**<br>从熔岩上空一路攀升。避开扫射，拆去羽腕，击穿日心。 |

<div align="center">

![晨光照亮粉金色云海，翼龙向前滑翔，左侧浮出鲸尾](vibelab/assets/detail_07.jpg)

**07 · 地平线恒稳 · 可飞可赏的云端电影**  
*坐看翼龙翻身穿云，或按 X 接过缰绳，陪鲸群飞回星海。*

</div>

---

<a id="screenshots"></a>

## 📸 实机画面与宣传视觉 · Screenshots & Key Art

<details>
<summary>展开查看六帧游戏原画面、方形海报与官方预告封面</summary>

<br />

下列六帧直接取自游戏运行画面，保留原有菜单与仪表，未另加宣传排版。时间取自[截图采样记录](docs/screens/timing.json)。

| 夜港 · 标题画面 | 鲸歌 · 09:59 |
| :---: | :---: |
| ![夜港主菜单与栈桥上的翼龙](docs/screens/title.jpg) | ![阳光映在鲸眼里，骑手在右下方与它并飞](docs/screens/whale.jpg) |
| **云隘 · 01:36** | **深渊 · 04:04** |
| ![翼龙正要穿过云隘石拱](docs/screens/arch.jpg) | ![光弧越过鲸背，追向绞盘舰](docs/screens/battle.jpg) |
| **镜海 · 17:16** | **蚀日 · 33:10** |
| ![极光下贴水飞过冰峰之间的航道](docs/screens/ice.jpg) | ![黑日下的青铜神鸟与横扫航道的光束](docs/screens/eclipse.jpg) |

| 方形海报 · Square Poster | 预告封面 · Trailer Cover |
| :---: | :---: |
| <img src="vibelab/assets/poster_square.png" width="360" alt="逐鲸 · AETHERWAKE 方形海报，暮色中的巨鲲与翼龙少年" /> | ![逐鲸 · AETHERWAKE 官方实机预告，鲸首迎向云隙里的阳光](vibelab/assets/video_cover.jpg) |

更多航程截图、逐章时间与发布包实测见 [docs/SHOWCASE.md](docs/SHOWCASE.md)。

</details>

---

<a id="first-flight"></a>

## 🐉 第一次飞行 · First Flight

1. **坐姿或站姿均可，选「开始」或先看主菜单「操作说明」。** 栈桥上先看少年和翼龙抬头，到 **00:24** 翼龙蹬地起飞；首次启动授权眼动与手势后，直接用眼睛瞄准即可（坐站切换会自动平滑对齐眼高）。
2. **在「云隘」试一次双锁。** 想直接练习，可暂停选「章节选择」→「云隘」。约 7 秒后，按住任一手柄的食指扳机，依次扫过两架护卫。金色角标代表瞄准，听见两声清音、看见[两个完整的红菱形](docs/screens/sweep.jpg)就松手。
3. **到「鲸歌」，松开扳机。** 跟着蓝光转头，让准星停留约 1.3 秒。一次共鸣得 500 分，恢复一格生命，最多五格。**09:59**，记得向右看。

| 想做什么 | 怎么操作 |
| :--- | :--- |
| 瞄准与齐射 | 按住扳机扫锁，松开发射。一锁即可，最多八锁，耐久目标可重复锁定。熔岩上方的锁定标记为冰蓝色 |
| 无手柄眼追 + 轻捏 | 授权后眼睛直接瞄准，任一手放松轻捏不放即可扫锁最多 8 个目标（重甲/Boss 可原地盯住连续叠锁），松手齐射；未授权时自动降级为悬停/拖动 |
| 拦截与护送 | 翼龙沿自动电影航线闪避与穿行，专注拦截来弹与追向鲸犊的鱼雷。金色菱形是你的生命，蓝色菱形是鲸犊的生命 |
| 观看与接管 | 主菜单选「观看」。途中按左手柄 **X** 或点「接管飞龙」。驾驶时 **X** 切换自动齐射，重新观看需回主菜单 |
| 暂停、回正与选章 | 飞行中按右手柄 **A** 或微低头下看展开悬浮控制栏（栏面实时显示发光眼追光标与亮金注视高亮，膝上轻捏即可直点暂停/自动齐射/回正/主菜单）；主菜单支持一键「继续航程」 |

**挑战本机纪录**　从「夜航」亲自驾驶到终点。观看、途中接管或直接从后续章节出发的航程不计入全程最高分。

---

<a id="chapters"></a>

## 🗺️ 两幕十八章完整航程 · Campaign Map

**00:00 → 35:00**　全程 2,100 秒，按[战役时钟](app/src/main/java/io/aetherwake/sky/GameObject.kt)计时，暂停与重试另计。两幕在 **16:37** 交接。

| 幕 | 游戏时间 | 章节 | 沿途所见与所做 |
| :--- | :--- | :--- | :--- |
| 捕鲸舰队 | 00:00–02:42 | 01 夜航 · 02 云隘 | 蹬离栈桥，扫锁楔形护卫，穿过悬在云间的石拱 |
| 捕鲸舰队 | 02:42–06:40 | 03 深渊 · 04 铁幕 | 沿铁索追上绞盘舰，在雨里贴近鲸眼，随后转向旗舰右舷 |
| 捕鲸舰队 | 06:40–10:20 | 05 熔心 · 06 鲸歌 | 先破炉盖再毁核心。随巨鲲冲出雷暴，循四次蓝光回应鲸歌 |
| 捕鲸舰队 | 10:20–16:37 | 07 归墟 · 08 北溟 | 随自由鲸群向北迁徙，突破极地冰哨雷链与双舷猎舰夹击，在极光下击破四旋锁「北溟天闸」 |
| 蚀日 | 16:37–20:00 | 09 镜海 · 10 冰庭 | 避开冰隙间的电弧，护住鲸犊，截下追踪鱼雷 |
| 蚀日 | 20:00–25:50 | 11 潮门 · 12 沉城 · 13 逆流 | 穿行水母群与水雷阵，击破机械巨鳐的双翼、背甲与心核 |
| 蚀日 | 25:50–29:30 | 14 赤渊 · 15 烬雨 | 压制火山喷口，迎着灰烬拦截来弹，护送鲸犊重回母鲸身旁 |
| 蚀日 | 29:30–35:00 | 16 天枢 · 17 蚀日 · 18 星归 | 解开五道天锁，迎战青铜神鸟。34:40 起，目送鲸群升向星海 |

日出时，乐队奏出 **A–D–E**。到了极光海面，鲸犊把这三个音倒过来，唱成 **E–D–A**。[星海亮起](docs/screens/ending.jpg)，母鲸的大提琴与它合唱。最后，钢琴轻轻落在 D 上。

---

<a id="build"></a>

## 🛠️ 运行与测试 · Build & Run

### 构建依赖矩阵 · Build Dependency Matrix

| 组件 | 版本与配置 |
| :--- | :--- |
| JDK | **17**，配置 `JAVA_HOME` |
| Android SDK | Platform **35** + Build-Tools **35.x**，配置 `ANDROID_HOME` 或本机 `local.properties` 的 `sdk.dir` |
| 平台与包名 | PICO OS 6 · `arm64-v8a` · 编译、最低与目标 API 均为 **35** · `io.aetherwake.sky` |
| 构建工具 | [Gradle Wrapper 8.13](gradle/wrapper/gradle-wrapper.properties) · AGP **8.13.2** · Kotlin **2.1.20**（JVM 11） |
| 空间 SDK | [PICO Spatial SDK BOM 6.3.4](gradle/libs.versions.toml) · `com.pico.spatial:bom` |
| 离线与隐私 | 安装后 **100% 离线运行**。仓库不提交 `local.properties`、签名密钥或 API Key |

首次构建需可访问 [Gradle 依赖仓库](settings.gradle.kts)。在项目根目录执行以下命令。Windows 使用 `gradlew.bat`。将两处 `<serial>` 换成同一台设备或模拟器的序列号。

```bash
# 可选，将 ANDROID_HOME 写入本机配置，保留已有文件
if [ ! -f local.properties ] && [ -n "$ANDROID_HOME" ]; then
  printf 'sdk.dir=%s\n' "$ANDROID_HOME" > local.properties
fi

./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug

pico-cli device list
pico-cli app install app/build/outputs/apk/debug/app-debug.apk --device '<serial>' --replace
pico-cli app launch io.aetherwake.sky --device '<serial>'

./gradlew :app:assembleDemo
./gradlew :app:assembleRelease
```

[构建配置](app/build.gradle.kts)中，Demo 继承 Release 配置并使用调试证书签名，可供侧载。Release 默认未签名。覆盖安装时请确保新旧签名一致。

### 实测工程与性能指标 · Verified Quality Metrics

| v2.3.0 发版记录 | 实测结果 |
| :--- | :--- |
| JVM 自动化 | **47 组测试套件 / 213/213 全部通过**（含全视野导弹锁定、自动齐射零受击拦截、原创第 8 章北溟、全 18 章平滑现身与低头眼追光标去重测试）。在 24、72、90 Hz 三种步长下均[飞完十八章](app/src/test/java/io/aetherwake/sky/GameTest.kt) |
| [满载双耳音频](app/src/test/java/io/aetherwake/sky/content/AudioBudgetTest.kt) | 48 kHz，24 路移动 HRTF 声部与 2 路变速配乐，连续 1,536 块。每块 480 帧，渲染 p99 **`1.72 ms`**，0 块超出 10 ms 预算 |
| [全程飞行模拟](app/src/test/java/io/aetherwake/sky/RouteBudgetTest.kt) | 90 Hz 步长，189,000 步，平均每步 **`3.999 µs`**，仅计输入读取与模拟 |
| [Release APK 审计](docs/SHOWCASE.md) | **零 Material / 零 `PreviewActivity` / 3 DEX**，Material3 同为零，`flight.awfx` 与 `flight.awhr` 均未压缩 |

以上计时来自 JVM 基准。持续帧率、双眼舒适度和手柄时延仍需在实体头显上验证。

---

<a id="architecture"></a>

## 🏛️ 工程架构与视听工艺 · Architecture

| 模块 | 实现与设计 |
| :--- | :--- |
| 全空间舞台 | [Main.kt](app/src/main/java/io/aetherwake/sky/Main.kt) 用 `DefaultStage` 与 `PicoTheme` 承载主场景。[HomeStage.kt](app/src/main/java/io/aetherwake/sky/content/HomeStage.kt) 管理生命周期，[Panels.kt](app/src/main/java/io/aetherwake/sky/content/Panels.kt) 将菜单、仪表、控制栏分置于三块 SpatialUI 面板 |
| 飞行与输入 | [FlightSession.kt](app/src/main/java/io/aetherwake/sky/content/FlightSession.kt) 采集头显与手柄快照，[SweepAim.kt](app/src/main/java/io/aetherwake/sky/content/SweepAim.kt) 把拖动投影到瞄准平面。[Game.step()](app/src/main/java/io/aetherwake/sky/Game.kt) 只依赖输入与时间增量，可在 JVM 中重演整场飞行 |
| 战役与战斗 | [GameRoute.kt](app/src/main/java/io/aetherwake/sky/GameRoute.kt) 调度舰队，[GameOcean.kt](app/src/main/java/io/aetherwake/sky/GameOcean.kt) 安排鲸群近遇，[GameSecondAct.kt](app/src/main/java/io/aetherwake/sky/GameSecondAct.kt) 以章内时间推进后十章。[GameCombat.kt](app/src/main/java/io/aetherwake/sky/GameCombat.kt) 让每枚导弹相隔 36 毫秒离翼 |
| 模型与动作 | [FlightWorld.kt](app/src/main/java/io/aetherwake/sky/content/FlightWorld.kt) 预载 58 个 GLB，按模型复用 ECS 实例。[GameKun.kt](app/src/main/java/io/aetherwake/sky/GameKun.kt) 以角膜表面定位近景，[Silk.kt](app/src/main/java/io/aetherwake/sky/content/Silk.kt) 每秒计算 96 次红巾的风力与约束 |
| 天空与光影 | [SkyIrradiance.kt](app/src/main/java/io/aetherwake/sky/content/SkyIrradiance.kt) 预载 9 张 HDR 环境贴图。[Relighting.kt](app/src/main/java/io/aetherwake/sky/content/Relighting.kt) 切换角膜倒影与局部灯光，[LightField.kt](app/src/main/java/io/aetherwake/sky/content/LightField.kt) 描绘尾迹、雨幕与舰身火光 |
| 乐章与声场 | [FlightAudio.kt](app/src/main/java/io/aetherwake/sky/content/FlightAudio.kt) 按航程调度配乐，[LockMusic.kt](app/src/main/java/io/aetherwake/sky/content/LockMusic.kt) 让锁定音跟随调性。[FlightEffects.kt](app/src/main/java/io/aetherwake/sky/content/FlightEffects.kt) 将乐章与空间音效交给 [StereoBus.kt](app/src/main/java/io/aetherwake/sky/content/StereoBus.kt) 联动限幅，经单个 48 kHz `AudioTrack` 输出 |

### 🧩 二次开发与扩展 · Extending & Secondary Development

从 [CONTRIBUTING.md](CONTRIBUTING.md) 的四个配方开始，每个入口都附带可单独运行的回归测试。

| 想改动的内容 | 推荐从这里开始 |
| :--- | :--- |
| 章节与遭遇 | 在 [GameRoute.kt](app/src/main/java/io/aetherwake/sky/GameRoute.kt) 找到 `Wing(50f, 4, Formation.VEE)`，先改「云隘」第一波护卫的队形 |
| GLB 与天空光影 | 对照 [FlightWorld.prepare()](app/src/main/java/io/aetherwake/sky/content/FlightWorld.kt) 注册模型，按 [SkyPassage.horizons](app/src/main/java/io/aetherwake/sky/content/SkyPassage.kt) 配对天空与 EXR。蒙皮形变的每个 `POSITION` 目标都须带局部 `NORMAL` 增量 |
| 管弦乐与 HRTF 音效 | 让乐章顺序与 [LockMusic.starts()](app/src/main/java/io/aetherwake/sky/content/LockMusic.kt) 对齐。新增空间声源时，按 [FxBank.kt](app/src/main/java/io/aetherwake/sky/content/FxBank.kt) 校验声库名称与采样率 |
| SpatialUI 与操控 | 从 [InstrumentView.kt](app/src/main/java/io/aetherwake/sky/content/InstrumentView.kt) 添加仪表读数，用 [SweepAimTest.kt](app/src/test/java/io/aetherwake/sky/content/SweepAimTest.kt) 验证准星和放手时机 |

原创代码与资产按 [MIT License](LICENSE) 开放。复用乐器采样、双耳测量数据或字体前，请查阅[第三方许可与署名](THIRD_PARTY_NOTICES.md)。

## 📄 开源许可 · License

Copyright (c) 2026 Grayon. Released under the [MIT License](LICENSE). See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for third-party audio, HRTF, font, and SDK attributions, and [CONTRIBUTING.md](CONTRIBUTING.md) for secondary development guidelines.
