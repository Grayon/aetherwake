# 逐鲸 · Aetherwake — 版权与第三方许可声明

## 1. 原创资产与开源代码（Original Assets & Code — MIT License）

以下代码与资产均由 **Grayon** 为《逐鲸 · Aetherwake》原创，随本仓库以 [MIT License](LICENSE) 开源发布。复制或分发本作的全部或实质性部分时，请保留版权与许可声明。第三方素材、测量数据及软件依赖的许可范围见下文。

| 内容 | 仓库中的对应文件 |
| :--- | :--- |
| Kotlin 与 Gradle 源码 | 应用、测试及项目构建脚本，含 [Game.kt](app/src/main/java/io/aetherwake/sky/Game.kt)、[根项目配置](build.gradle.kts)和[应用配置](app/build.gradle.kts) |
| **58 个原创 3D GLB 模型与配套贴图** | `app/src/main/assets/` 下的 `flight/`（15 个）、`air/`（32 个）、`abyss/`（11 个），包括[翼龙](app/src/main/assets/flight/dragon.glb)、[夜港栈桥](app/src/main/assets/air/jetty.glb)和[蚀日神鸟](app/src/main/assets/abyss/eclipse.glb) |
| **9 张原创 HDR 天空盒与环境贴图** | `app/src/main/assets/sky/*.exr`，包括[极光](app/src/main/assets/sky/aurora.exr)与[日冕](app/src/main/assets/sky/corona.exr)环境光照 |
| **20 首原创管弦乐章** | `app/src/main/res/raw/music_*.ogg`，两幕各十首，曲序见下表 |
| **原创玩法音效与飞行声场混音** | [音效设计](docs/SHOWCASE.md)保留了本作原版的锁定、发射及喷水声。其余 37 条来自 ChatGPT Sound 为本作生成的素材。`app/src/main/res/raw/fx_*.ogg` 共 51 份。[flight.awfx](app/src/main/assets/audio/flight.awfx) 收录 50 条运行时音效与环境声，另有 [fx_debris.ogg](app/src/main/res/raw/fx_debris.ogg) 供旧日志重混 |
| 三层空间启动图标 | 以本作画面为参考，使用 ChatGPT 图像生成绘制[云海](app/src/main/res/drawable/icon_3d_layer_0.png)、[巨鲲](app/src/main/res/drawable/icon_3d_layer_1.png)和[翼龙骑手](app/src/main/res/drawable/icon_3d_layer_2.png)。图层及对应的距离场顺序见 [drawables_3d.xml](app/src/main/res/values/drawables_3d.xml) |

### 配乐曲目 · Original Score

曲序取自 [FlightAudio.kt](app/src/main/java/io/aetherwake/sky/content/FlightAudio.kt) 的 `tracks`，进场时间由 [LockMusic.kt](app/src/main/java/io/aetherwake/sky/content/LockMusic.kt) 的 `starts()` 提供。

| 第一幕 · 捕鲸舰队 | 第二幕 · 蚀日 |
| :--- | :--- |
| 01　`music_port.ogg` | 11　`music_mirror.ogg` |
| 02　`music_sky.ogg` | 12　`music_frost.ogg` |
| 03　`music_storm.ogg` | 13　`music_tide.ogg` |
| 04　`music_winch.ogg` | 14　`music_city.ogg` |
| 05　`music_battery.ogg` | 15　`music_ray.ogg` |
| 06　`music_core.ogg` | 16　`music_caldera.ogg` |
| 07　`music_inferno.ogg` | 17　`music_ash.ogg` |
| 08　`music_dawn.ogg` | 18　`music_zenith.ogg` |
| 09　`music_pod.ogg` | 19　`music_eclipse.ogg` |
| 10　`music_memory.ogg` | 20　`music_home.ogg` |

## 2. 第三方开源素材与测量数据（Third-Party Open Assets & Measurements）

### MIT Media Lab · KEMAR HRTF Measurements

Bill Gardner and Keith Martin, [*HRTF Measurements of a KEMAR Dummy-Head Microphone*](https://sound.media.mit.edu/resources/KEMAR.html), MIT Media Lab, 1994.

Copyright 1994 by the MIT Media Laboratory.

MIT Media Laboratory 免费提供这组测量数据，要求在研究或商业应用中使用时引用两位作者。本作对扩散场均衡后的头相关传递函数（HRTF）进行重采样与镜像处理，生成最小相位滤波表 [flight.awhr](app/src/main/assets/audio/flight.awhr)，保留双耳时间差并加入低频校正，用于实时双耳定位。

### Versilian Studios Chamber Orchestra 2, Community Edition（VSCO 2 CE）

Versilian Studios 以 [CC0 1.0 Universal](https://github.com/sgossner/VSCO-2-CE/blob/440300901dfe9275fd84e0b7763af1f8443ae62e/LICENSE) 发布本作使用的 [VSCO 2 CE 乐器采样](https://github.com/sgossner/VSCO-2-CE/tree/440300901dfe9275fd84e0b7763af1f8443ae62e)。CC0 声明仅适用于乐器采样。乐曲与编曲、飞行声场、发射声、碎片声及舰体断裂声的混音均为本作原创。

测量数据与乐器采样的署名也随应用分发，见 [CREDITS.txt](app/src/main/assets/audio/CREDITS.txt)。

### 字体（Fonts）

应用只打包所需字形。下表两款字体按顺序裁剪并重命名为 `Aetherwake Brush`、`Aetherwake Serif`，字形子集仍遵循原字体许可。

| 字体 | 原始版权声明 | 随包许可全文 |
| :--- | :--- | :--- |
| [Ma Shan Zheng](app/src/main/res/font/brush.ttf) | Copyright 2018 The Ma Shan Zheng Project Authors | SIL OFL 1.1 · [MaShanZheng-OFL.txt](app/src/main/assets/notices/MaShanZheng-OFL.txt) |
| [Noto Serif SC](app/src/main/res/font/serif.ttf) | Copyright 2012 Google Inc. All Rights Reserved. | SIL OFL 1.1 · [NotoSerifSC-OFL.txt](app/src/main/assets/notices/NotoSerifSC-OFL.txt) |

## 3. 构建、运行与测试依赖（SDKs & Libraries）

各组件沿用其各自的许可条款。版本以 [gradle/libs.versions.toml](gradle/libs.versions.toml) 为准，依赖范围见 [app/build.gradle.kts](app/build.gradle.kts)。

| 用途 | 直接依赖与版本 |
| :--- | :--- |
| 空间运行时 | PICO Spatial SDK BOM `com.pico.spatial:bom:6.3.4`，管理 Core、SpatialUI Platform / Foundation / Design、Sense 与 Tracking |
| Android 支持库 | AndroidX `core-ktx` 1.13.0、`annotation` 1.7.0、`appcompat` 1.6.1 |
| 构建与调试 | [Gradle Wrapper 8.13](gradle/wrapper/gradle-wrapper.properties)、Android Gradle Plugin 8.13.2、Kotlin 与 Compose 编译器插件 2.1.20。Compose UI Tooling 与 Tooling Preview 仅用于 Debug |
| 测试 | JVM 单测使用 JUnit 4.13.2，Android 仪器测试依赖 AndroidX Test Ext JUnit 1.3.0 与 Espresso Core 3.7.0 |
