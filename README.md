# RopeCount v2 — 摄像头计数跳绳 APP（Android 原生）

用手机摄像头 + ML Kit 姿态识别统计跳绳次数，并用**手腕角速度辅助判断绳圈数**。Kotlin / Jetpack Compose / CameraX 实现，**全部推理与数据存储都在本机完成**。

> 本机没有 Android 构建工具，工程通过 GitHub Actions 云端出包。完整设计说明见 [DESIGN.md](DESIGN.md)。
> 可交互界面原型见 [ui-prototype.html](ui-prototype.html)。

## v2 新增能力

- **绳圈数**：左右手腕相对肘部的角度解缠绕累计，满 2π 记一圈，与跳跃次数互相校验。
- **动作质量**：按腾空高度比例与落地膝角评分，提示「跳得过高/过低」「蹲得过深/直腿落地」。
- **卡路里**：按速度分档 MET × 体重 × 时长估算，每 100 ms 累加，体重可 ±5 kg 调整。
- **历史记录**：DataStore Preferences 保存最近 50 次训练，可查看与清空。

## 目录结构

```text
RopeCount/
├── DESIGN.md                     # 设计方案（v1 算法 + v2 升级详解）
├── README.md
├── ui-prototype.html             # 四屏可交互 UI 原型
├── build.gradle.kts              # AGP 9.2.1 / Kotlin 2.2.10
├── settings.gradle.kts
├── gradle.properties
├── .github/workflows/build.yml   # 云端构建 + 单测 + APK 上传
└── app/
    ├── build.gradle.kts          # Compose BOM 2026.11.01 / CameraX 1.7.0 / ML Kit / DataStore
    ├── src/main/
    │   ├── AndroidManifest.xml
    │   └── java/com/example/ropecount/
    │       ├── MainActivity.kt
    │       ├── camera/
    │       │   ├── CameraPreview.kt      # PreviewView + 帧分析绑定
    │       │   └── PoseAnalyzer.kt       # 姿态关键点 / 膝角 / 身高代理 / 腕肘坐标
    │       ├── domain/                   # 纯 Kotlin，无 Android 依赖
    │       │   ├── JumpCounter.kt        # v1 跳跃状态机
    │       │   ├── RopeTurnDetector.kt   # 手腕角速度绳圈检测
    │       │   ├── FormAnalyzer.kt       # 动作质量评分
    │       │   ├── CalorieCalculator.kt  # MET 热量估算
    │       │   ├── HistoryRepository.kt
    │       │   └── Models.kt             # Point / SessionRecord
    │       ├── data/
    │       │   └── DataStoreHistoryRepository.kt
    │       └── ui/
    │           ├── MainViewModel.kt
    │           ├── RopeViewModelFactory.kt
    │           ├── RopeCountScreen.kt    # 训练页 / 报告弹窗 / 历史页
    │           └── PoseOverlay.kt
    └── src/test/.../                     # 4 组 JVM 单元测试
```

## 云端构建步骤

1. 在 GitHub 新建仓库，把本目录内容作为仓库根目录上传（保留 `.github` 隐藏目录）。
2. 触发方式：推送到 `main`/`master` 分支，或在 Actions 页面手动运行 **Build RopeCount APK**。
3. 工作流会依次执行：JDK 17 → Android SDK 37 → Gradle 9.4.1 → JVM 单元测试 → `assembleDebug`。
4. 在本次运行的 Artifacts 中下载：
   - `ropecount-debug-apk`：可直接安装的 `app-debug.apk`
   - `unit-test-report`：算法测试结果

> 工程刻意不包含 `gradle-wrapper.jar`。用 Android Studio 打开时会自动生成 wrapper；云端使用 setup-gradle 提供的 Gradle 9.4.1。
> 若你希望本机 `./gradlew` 构建，先在装有 Android SDK 的机器上执行 `gradle wrapper --gradle-version 9.4.1`。

## 真机使用

1. 安装 APK，允许摄像头权限。
2. 把手机横向或纵向固定好（靠墙/支架），摄像头对准全身，**头、脚、双手都要在画面内**，光线充足。
3. 按体重按钮调整到自己的实际体重（默认 60 kg）。
4. 点击「开始」后先静止站立约 0.5 秒（显示「校准中」），再开始跳绳。
5. HUD 显示次数、绳圈、时长、速度、热量、动作分数；绳圈与跳跃不同步时会给出提示。
6. 点击「结束」查看报告，可在报告里进入历史页；历史记录仅保存在本机。

## 算法速览

- 跳跃：髋部中点归一化 y → EMA → 动态基线 → 起跳/落地双阈值滞回 → 落地沿计数；不应期 220 ms。
- 绳圈：腕部相对肘部角度解缠绕，角速度 ≥ 3 rad/s 才累加，满约 2π 记一圈；左右手成圈事件按时间合并去重，单手或交替遮挡都能补全。
- 动作：跳起高度 / 身高 ∈ [0.040, 0.110]，膝角 ∈ [120°, 168°]，越界扣分并给建议。
- 热量：`MET × 3.5 × kg / 200 × 分钟`，MET 随速度为 9.0 / 11.8 / 14.0。
- 历史：DataStore Preferences + JSON，最多 50 条。

## 已知边界

- 仍只支持单人，要求全身入镜、脸部与手腕可见（ML Kit 姿态检测前提）。
- ML Kit Pose Detection 仍是 Beta API；升级依赖版本后请重跑全部单元测试。
- 热量是群体估算值，不是医疗级测量；两只手同时被长时间完全遮挡时绳圈数可能偏低，此时以跳跃次数为准。
