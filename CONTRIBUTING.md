# Contributing & Secondary Development · 贡献与二次开发指南

欢迎为 **逐鲸 · Aetherwake** 提交 Issue、Pull Request，或从现有航程出发，写一场新的遭遇。第一次改玩法，推荐从「云隘」的四架护卫入手。这里能很快验证准星、锁定音与齐射是否同步。

## 1. 快速开始与环境矩阵（任意本机环境）

在仓库根目录使用 Gradle Wrapper。下文命令适用于 macOS / Linux，Windows 可将 `./gradlew` 换成 `.\gradlew.bat`。首次构建需能访问 [settings.gradle.kts](settings.gradle.kts) 配置的依赖仓库，安装后游戏 **100% 离线运行**。

| 依赖 | 版本与配置 |
| :--- | :--- |
| JDK | **17**，将 `JAVA_HOME` 指向 JDK 根目录 |
| Android SDK | **Platform 35** 与 **Build-Tools 35.x**。设置 `ANDROID_HOME`，或在仓库根目录的 `local.properties` 中填写 `sdk.dir=/path/to/android-sdk` |
| Gradle / AGP | [Gradle Wrapper 8.13](gradle/wrapper/gradle-wrapper.properties) · Android Gradle Plugin **8.13.2** |
| Kotlin / JVM | [Kotlin 2.1.20](gradle/libs.versions.toml)，`jvmTarget = "11"`，Java 源码与目标兼容级别均为 11 |
| 空间运行时 | PICO OS 6 · PICO Spatial SDK BOM **6.3.4**（`com.pico.spatial:bom`） |
| 应用 | [io.aetherwake.sky](app/build.gradle.kts) · 仅 `arm64-v8a` · `minSdk`、`targetSdk`、`compileSdk` 均为 **35** |
| 测试与部署 | JUnit **4.13.2**。侧载时另需 `pico-cli` 和已连接的兼容头显或模拟器 |

`local.properties` 和密钥库已列入 [.gitignore](.gitignore)。仓库不提交本机 SDK 配置、签名私钥或 API 令牌。游戏资源随包交付，首次启动无需账号或联网下载。

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
./gradlew :app:assembleDemo
./gradlew :app:assembleRelease
```

**Debug** 提供「片段练习」。**Demo** 继承 Release 配置，用调试证书签名，适合评审侧载。**Release** 产物未签名，正式分发前需自行签名。

用 `pico-cli device list` 查看设备，将两处 `<serial>` 换成同一序列号。覆盖安装要求新旧签名一致。

```bash
pico-cli app install app/build/outputs/apk/debug/app-debug.apk --device '<serial>' --replace
pico-cli app launch io.aetherwake.sky --device '<serial>'
```

## 2. 目录结构与分层架构

Kotlin 主包位于 `app/src/main/java/io/aetherwake/sky/`。每帧由 `FlightSession.update()` 采集输入、推进模拟，再把同一个游戏状态交给场景与音频。

| 层 | 入口与边界 |
| :--- | :--- |
| Android 与 Stage | [SpatialApplication.kt](app/src/main/java/io/aetherwake/sky/platform/SpatialApplication.kt) 调用 `launch(::mainApp)`，[LaunchActivity.kt](app/src/main/java/io/aetherwake/sky/platform/LaunchActivity.kt) 承接启动。[Main.kt](app/src/main/java/io/aetherwake/sky/Main.kt) 在 `DefaultStage` 内应用 `PicoTheme`，[清单](app/src/main/AndroidManifest.xml)指定 Full Stage |
| 确定性模拟 | `Game*.kt` 只依赖游戏状态、输入与帧增量。[Game.kt](app/src/main/java/io/aetherwake/sky/Game.kt) 管理战役时钟、计分与检查点，[GameObject.kt](app/src/main/java/io/aetherwake/sky/GameObject.kt) 定义章节和对象。禁止引入 Android SDK 或读取系统时钟 |
| 空间呈现 | `content/` 下的 [FlightWorld.kt](app/src/main/java/io/aetherwake/sky/content/FlightWorld.kt) 管理 ECS 实体、共享模型和实例池，[Relighting.kt](app/src/main/java/io/aetherwake/sky/content/Relighting.kt) 更新材质与动态灯光，[Silk.kt](app/src/main/java/io/aetherwake/sky/content/Silk.kt) 以 96 Hz 固定步长模拟红巾 |
| 输入、界面与声音 | [HomeStage.kt](app/src/main/java/io/aetherwake/sky/content/HomeStage.kt) 管理生命周期和三块 SpatialUI 面板，[FlightSession.kt](app/src/main/java/io/aetherwake/sky/content/FlightSession.kt) 连接追踪、操控、存档与模拟，[FlightAudio.kt](app/src/main/java/io/aetherwake/sky/content/FlightAudio.kt) 调度配乐及实时 HRTF 声源 |
| 运行资源 | `app/src/main/assets/{flight,air,abyss,sky,audio,notices}/` 放模型、贴图、环境光、声库、双耳滤波表及许可。`app/src/main/res/raw/` 放 Ogg，字体与图标位于 `res/font/` 和 `res/drawable/` |
| JVM 回归 | `app/src/test/java/io/aetherwake/sky/` 中有 7 组模拟与航线测试，`content/` 中有 36 组表现层与输入输出测试，共 **43 组** |

**统一坐标系**　无界飞行空间以校准后的头显位置和水平朝向为基准。局部 `-Z` 向前、`+Y` 向上、`+X` 向右，**1 m = 1 m**。角度用弧度。侧倾与翻滚只作用于坐骑，保持地平线稳定。

## 3. 四个二次开发扩展配方 · Extension Recipes

### A. 新增章节、波次或敌群遭遇

1. **改一波护卫。** 在 [GameRoute.kt](app/src/main/java/io/aetherwake/sky/GameRoute.kt) 中找到 `Wing(50f, 4, Formation.VEE)`。它从全程第 50 秒起飞，位于「云隘」开头 5 秒处。可先把这波的队形改为 `Formation.CROSS`，保留时间和数量，观察 `formation()` 如何将队形投到飞行空间。
2. **安排时间与对象。** 第一幕由 `GameRoute.fly()` 按 `g.time` 调度，[GameOcean.sample()](app/src/main/java/io/aetherwake/sky/GameOcean.kt) 处理鲸群、锁链和鲸歌。自 `GameChapter.MIRROR.start` 起转入 [GameSecondAct.sample()](app/src/main/java/io/aetherwake/sky/GameSecondAct.kt)。第二幕按 `g.chapterTime` 编排，用 `crossed()` 触发一次性事件。新增章节须按起始秒数排列 `GameChapter`，检查选章、重试及 [FlightProgress.kt](app/src/main/java/io/aetherwake/sky/content/FlightProgress.kt) 按枚举序号保存的旧进度。
3. **接入战斗。** 在 [Game.kt](app/src/main/java/io/aetherwake/sky/Game.kt) 中按 `kind`、`slot` 和 `stamp` 复用 `actor()`。同一时间的同类对象要分配不同槽位，换波时更新标记。调用 `place()` 后，只在可攻击时段调用 `g.target()`。敌方开火用 `g.fire()`，追击鲸犊用 `g.torpedo()`。[GameCombat.kt](app/src/main/java/io/aetherwake/sky/GameCombat.kt) 的 `advance()` 统一处理瞄准、锁定与放手齐射。
4. **检查跨章连续性。** 若移动两幕分界，同步核对 `Panels.kt` 的 997 秒分组。若改变总长，同步检查 `Game.DURATION`、`FlightScore.kt` 的尾段长度与全程测试中的步数和预期得分。先解释分数变化，再更新基准。

[GameTest.kt](app/src/test/java/io/aetherwake/sky/GameTest.kt) 覆盖手动、观赏、选章与失败重试，[GameRouteTest.kt](app/src/test/java/io/aetherwake/sky/GameRouteTest.kt) 检查切镜和转场，[RouteBudgetTest.kt](app/src/test/java/io/aetherwake/sky/RouteBudgetTest.kt) 检查 72 / 90 Hz 全程模拟。

```bash
./gradlew :app:testDebugUnitTest \
  --tests 'io.aetherwake.sky.GameTest' \
  --tests 'io.aetherwake.sky.GameRouteTest' \
  --tests 'io.aetherwake.sky.RouteBudgetTest'
```

### B. 新增或替换 3D 生物、道具与天空光影

1. **准备模型。** 在 `app/src/main/assets/` 下，`flight/` 收录[翼龙](app/src/main/assets/flight/dragon.glb)与舰队，`air/` 收录[导弹](app/src/main/assets/air/missile.glb)、标记与天幕，`abyss/` 收录[水母](app/src/main/assets/abyss/jelly.glb)、机械鳐等。替换时保留模型原点、比例、关节名与挂点，核对 `GameObject.attach()`。**蒙皮网格的每个 `POSITION` 形变目标都必须带局部 `NORMAL` 增量**，只更新受影响顶点及相邻面的法线。
2. **注册与复用。** [FlightWorld.prepare()](app/src/main/java/io/aetherwake/sky/content/FlightWorld.kt) 将 GLB 加载进 `templates`。`instance()` 克隆原型，`createActor()` 按模型键放入 `pools`。新增种类时检查 `GameKind`、`modelNames` 和 `GameObject.model(far)`，远近切换由 [DetailLevel.kt](app/src/main/java/io/aetherwake/sky/DetailLevel.kt) 判定。避免在 `draw()` 中读取资源。
3. **让天色落到模型上。** 依照 [SkyPassage.horizons](app/src/main/java/io/aetherwake/sky/content/SkyPassage.kt) 成对准备天幕与探针，例如 [air/aurora.glb](app/src/main/assets/air/aurora.glb) 和 [sky/aurora.exr](app/src/main/assets/sky/aurora.exr)。新增天空时同步 [SkyIrradiance.kt](app/src/main/java/io/aetherwake/sky/content/SkyIrradiance.kt) 的 `exponents` 和切换索引。材质与局部灯光看 [Relighting.kt](app/src/main/java/io/aetherwake/sky/content/Relighting.kt) 的 `dress()`、`update()`，尾迹、火光和天气看 [LightField.kt](app/src/main/java/io/aetherwake/sky/content/LightField.kt)。

[MeshSubmissionTest.kt](app/src/test/java/io/aetherwake/sky/content/MeshSubmissionTest.kt)、[RenderStateTest.kt](app/src/test/java/io/aetherwake/sky/content/RenderStateTest.kt) 和 [JointPoseCacheTest.kt](app/src/test/java/io/aetherwake/sky/content/JointPoseCacheTest.kt) 分别覆盖网格提交、实体与光照状态、骨骼缓存。另请检查导出的 GLB 形变属性，并回看眨眼、松缰和张手时的高光，这三组测试不读取模型形变数据。

```bash
./gradlew :app:testDebugUnitTest \
  --tests '*MeshSubmissionTest' --tests '*RenderStateTest' --tests '*JointPoseCacheTest'
```

### C. 新增管弦乐章或 HRTF 空间音效

1. **乐章。** 参考 [music_dawn.ogg](app/src/main/res/raw/music_dawn.ogg)，将 44.1 kHz 双声道 Vorbis 文件放入 `app/src/main/res/raw/`。在 [FlightAudio.kt](app/src/main/java/io/aetherwake/sky/content/FlightAudio.kt) 的 `tracks` 中按进场顺序插入 `R.raw.music_*`，同时在 [LockMusic.kt](app/src/main/java/io/aetherwake/sky/content/LockMusic.kt) 的 `cues` 中插入对应的 `Cue`，让 `starts()`、调性和曲序一致。[ScoreDecoder.kt](app/src/main/java/io/aetherwake/sky/content/ScoreDecoder.kt) 解码并重采样，[FlightScore.kt](app/src/main/java/io/aetherwake/sky/content/FlightScore.kt) 预读下一段并在 1.6 秒内交接。增删乐章时同步 [LockMusicTest.kt](app/src/test/java/io/aetherwake/sky/content/LockMusicTest.kt) 的时间和根音断言。
2. **音效。** 参考 [fx_cannon.ogg](app/src/main/res/raw/fx_cannon.ogg)，添加 `fx_*.ogg` 及对应的 `FlightFx` 枚举项，按资源名同步更新 [flight.awfx](app/src/main/assets/audio/flight.awfx)。运行时直接读声库，单独替换 Ogg 不会改变播放结果。[FxBank.load()](app/src/main/java/io/aetherwake/sky/content/FxBank.kt) 校验名称集合、数量与采样率。当前 50 项不含 `fx_debris`，增加条目时也要改数量测试。命中、击破和连爆在 [LockMusic.kt](app/src/main/java/io/aetherwake/sky/content/LockMusic.kt) 中统一增加 2 dB，更新素材时避免重复加增益。
3. **定位与输出。** 需要空间位置的事件从 `FlightAudio.cue()` 或 `scenery()` 调用 `point()`，由 [FxMixer.kt](app/src/main/java/io/aetherwake/sky/content/FxMixer.kt) 和 [Hrtf.kt](app/src/main/java/io/aetherwake/sky/content/Hrtf.kt) 使用 [flight.awhr](app/src/main/assets/audio/flight.awhr) 实时定位。配乐和锁定提示保留立体声。[FlightEffects.kt](app/src/main/java/io/aetherwake/sky/content/FlightEffects.kt) 每 480 帧混合音效与配乐，经 [StereoBus.process()](app/src/main/java/io/aetherwake/sky/content/StereoBus.kt) 联动限幅，写入单个 48 kHz `AudioTrack`。保留[应用构建配置](app/build.gradle.kts)中的 `androidResources.noCompress += listOf("awfx", "awhr")`。

<details>
<summary>自建声库时的 AWFX v1 二进制布局</summary>

按 [FxBank.kt](app/src/main/java/io/aetherwake/sky/content/FxBank.kt) 的读取顺序写入。文件头依次为 ASCII `AWFX`、版本 `1`、采样率 `48000`、条目数，后三项为大端 32 位整数。每条记录依次为 1 字节名称长度、大端 32 位帧数、不带扩展名的 ASCII 资源名、左右交错的小端 PCM16。名称长 1–64 字节，每条 1–288,000 帧。保留未改动的 PCM，确保名称唯一且文件末尾没有多余字节。

</details>

用 [AudioBudgetTest.kt](app/src/test/java/io/aetherwake/sky/content/AudioBudgetTest.kt) 核对满载耗时和 PCM 摘要，用 [FxBankTest.kt](app/src/test/java/io/aetherwake/sky/content/FxBankTest.kt)、[HrtfTest.kt](app/src/test/java/io/aetherwake/sky/content/HrtfTest.kt)、[StereoBusTest.kt](app/src/test/java/io/aetherwake/sky/content/StereoBusTest.kt) 验证声库、双耳定位和跨块限幅。

```bash
./gradlew :app:testDebugUnitTest --tests '*LockMusicTest' --tests '*AudioBudgetTest' \
  --tests '*FxBankTest' --tests '*HrtfTest' --tests '*StereoBusTest'
```

### D. 自定义 SpatialUI 面板与操控映射

1. [Main.kt](app/src/main/java/io/aetherwake/sky/Main.kt) 保留 `DefaultStage` 与 `PicoTheme`。在 [HomeStage.kt](app/src/main/java/io/aetherwake/sky/content/HomeStage.kt) 的 `SpatialView` 注册 `AttachmentPanel`，再由 `FlightWorld.attachPanels()` 定位。现有 `hangar`、`instruments`、`controls` 分别对应 [Panels.kt](app/src/main/java/io/aetherwake/sky/content/Panels.kt) 中的 `Hangar`、`Instruments`、`Controls`。随包字体经过裁剪，新增中文标题时请检查字形覆盖。
2. 新增仪表读数时先改 [InstrumentView.kt](app/src/main/java/io/aetherwake/sky/content/InstrumentView.kt) 的 `instrumentView()`，只暴露当前画面需要的状态。布局或深度变化要同步检查 [SweepAim.kt](app/src/main/java/io/aetherwake/sky/content/SweepAim.kt) 的投影与 `MARK_DEPTH`。`ControllerButtons.offer()` 收集按键变化，[FlightSession.update()](app/src/main/java/io/aetherwake/sky/content/FlightSession.kt) 通过 `take()` 消费快照。保持手柄扳机优先，验证拖动释放后准星回到头显朝向。
3. 二维界面统一使用 **SpatialUI**（`com.pico.spatial.ui.*`）。[app/build.gradle.kts](app/build.gradle.kts) 的 `configurations.all` 排除标准 Compose 的 `ui`、`ui-graphics`、`ui-text` 与 `foundation` 模块。这四条规则未直接排除 Material。请勿引入 `androidx.compose.material*`，并检查 Release 依赖树与最终 DEX，确保 Material 和 Material3 均为零。

[SweepAimTest.kt](app/src/test/java/io/aetherwake/sky/content/SweepAimTest.kt) 覆盖投影与放手开火，[ControllerButtonsTest.kt](app/src/test/java/io/aetherwake/sky/content/ControllerButtonsTest.kt) 覆盖跨帧按键及追踪恢复，[InstrumentViewTest.kt](app/src/test/java/io/aetherwake/sky/content/InstrumentViewTest.kt) 覆盖暂停和仪表可见性。

```bash
./gradlew :app:testDebugUnitTest \
  --tests '*SweepAimTest' --tests '*ControllerButtonsTest' --tests '*InstrumentViewTest'
./gradlew :app:dependencies --configuration releaseRuntimeClasspath
```

## 4. 代码规范与 PR 检查清单

- [ ] `Game*.kt` 保持确定性，不调用 Android API 或系统时钟。相同起点、帧增量和输入序列可复现结果。
- [ ] 保持米制坐标与水平视野。新增蒙皮模型的每个 `POSITION` 形变均有局部 `NORMAL` 增量。
- [ ] 二维界面 100% 使用 SpatialUI 与 `PicoTheme`。Release DEX 中无 `androidx.compose.material*` 或 `PreviewActivity`。
- [ ] 未提交 `local.properties`、密钥库、令牌、机器路径或未声明的第三方资产。新增素材已在 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) 标明来源、许可及适用范围。
- [ ] `./gradlew :app:testDebugUnitTest` 与 `./gradlew :app:assembleDebug` 均通过。[v2.0.0 发版基线](docs/SHOWCASE.md)为 **43 组套件，180/180 通过**。新增行为请补回归测试。
- [ ] PR 写明变更目的、复现步骤和测试结果。涉及视听或输入时，注明设备类型、章节、游戏时间及驾驶方式，分别验证手动操控和观看接管。

感谢你把这段航程带得更远。原创代码与资产的授权见 [MIT License](LICENSE)。
