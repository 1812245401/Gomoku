# 弈研 2.0 · 验证记录

## 发布构建

- [62 项重点回归](release-2.0.txt)全部通过，无跳过。覆盖草稿与进度、棋谱库与备份、SGF 分支、截图与导出、试走与复盘、禁手防点、手机与平板布局。包含两项使用本机桌面引擎的集成检查。此次没有重复运行全量测试。
- Android Lint 无错误，有 19 条警告，分类见上面的记录。包含触摸可访问性、自定义布局和 ABI 范围。
- 在小米平板 7 上安装签名包并从桌面入口冷启动。另用独立测试包验证落子、保存、打开棋谱和分析。两个包的 DEX、模型、配置和三个 ARM64 文件逐字节相同。
- APK 签名通过 v1、v2、v3 校验。原生 ELF 的 LOAD 段满足 16 KiB 对齐，实测设备为 4 KiB 页。未在 16 KiB 页设备或全部 Android 版本上验证。

## 智子 b24

- [平板成对数据](b24-tablet.csv)包含无禁手和有禁手各 52 组。每种棋规有 20 组开局和 32 组其他局面。固定 4 推理线程，使用相同设备、处理器集合和输入条件，通过 `kata-raw-nn` 记录响应，含通信开销。浮点与移动版中位耗时分别为 93.8843 和 41.8311 毫秒，约 2.24 倍。白方预计得分率的平均绝对差 0.1765 个百分点，最高 3.3494 个百分点。
- 104 组中 101 组策略头第一坐标相同，另外 3 组在原模型输出精度下并列最高。完整搜索与策略头输出有差别，这组对照不能证明量化前后棋力相同。

## 复核

从仓库根目录运行以下命令。第一项使用 Python 3.9 或更新版本，核对 APK 资源、权重、原生文件与 ELF 对齐，并重新计算上述数据。签名另用 Android SDK 的 apksigner 核验。

```sh
python qa/VerifyRelease.py /path/to/Yiyan-2.0-arm64-v8a.apk
apksigner verify --verbose --print-certs /path/to/Yiyan-2.0-arm64-v8a.apk
./gradlew :app:lintRelease
./gradlew :app:testDebugUnitTest --tests com.gomoku.StudyTest --tests com.gomoku.GameShelfTest
```

[棋谱与棋盘样本](samples)可在应用内打开。截图回归还使用 [screenshots](../screenshots) 下的合成棋局，检查编号、候选点和禁手标记不会被误读成额外棋子。屏幕尺寸示例包含平板的独立显示窗口及 Android 布局渲染测试。
