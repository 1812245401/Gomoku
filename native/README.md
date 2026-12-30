# 智子 b24 安卓后端

常规 Gradle 构建直接使用已校验的 [移动权重](../app/src/main/assets/zhizi-b24.onnx) 和 [ARM64 程序](../app/src/main/jniLibs/arm64-v8a)。本目录记录重新生成这些文件的方法。脚本只读取本地准备好的上游文件，输出到新路径。

## 输入材料

| 材料 | 固定版本或 SHA-256 |
| --- | --- |
| [KataGomo 源码](https://github.com/hzyhhzy/KataGomo/tree/7f49ebf99b6b973f1f43dee451079d662d8de0f7) | `7f49ebf99b6b973f1f43dee451079d662d8de0f7` |
| [智子 b24 原始文件](https://github.com/hzyhhzy/KataGomo/releases/tag/gomoku20261004) 的 `katagomo_b24c256h8tflrs.onnx` | 88,412,874 字节，`92ec1e7cf101e41c128ec8b0093f6eec893ee5fa757730edeb619e5334c8147c` |
| [Microsoft ONNX Runtime Android 1.20.0](https://repo.maven.apache.org/maven2/com/microsoft/onnxruntime/onnxruntime-android/1.20.0/) 的 `onnxruntime-android-1.20.0.aar` | `07a8f71ef890afed8c6087a56220e6d558a492804276ee2dd7cb7f6262242027` |

转换程序会校验输入文件的 SHA-256。

## 转换权重

测试环境使用 Python 3.12.16 和 [固定工具版本](requirements.txt)。在独立虚拟环境内，从项目根目录运行下列命令。示例中的输入目录需要换成本机实际路径。

```sh
python -m pip install -r native/requirements.txt
python native/convert_b24.py /path/to/katagomo_b24c256h8tflrs.onnx ./zhizi-test.onnx
```

脚本校验源文件、模型结构和最终摘要，拒绝覆盖已有文件。本次生成 27,105,701 字节，SHA-256 为 `0654cddd8361315d524fd6e706cd0e7014ed4e2c22587d645229464afdcb45e0`。手机运行时 [EngineFiles](../app/src/main/java/com/gomoku/EngineFiles.java) 校验模型并以原子写入方式初始化私有副本。

- 模型版本 v102，单批次，完整 15 × 15 棋盘。输入为 `input_spatial[1,22,15,15]` 和 `input_global[1,39]`。特征生成及价值后处理沿用固定版本 KataGomo。
- 使用 `out_policy`、`out_value`、`out_miscvalue` 和 `out_moremiscvalue`。仅对常量权重的 MatMul 做按通道动态 QUInt8 量化。
- [转换脚本](convert_b24.py) 简化相邻布局变换。24 个注意力层使用自定义 `zhizi::Attention15`，利用 ARM64 NEON 处理旋转位置编码、注意力和归一化。完整棋盘无填充区域。运行该移动文件须注册 [对应算子](attention_op.h)。桌面转换依赖与安卓推理库分开固定版本。
- 原始浮点模型只作输入和对照，没有打包进 APK。量化会产生数值偏差，候选排序可能变化。见[平板测量记录](../qa/README.md)。

## ARM64 调度与精度

- [核分组](cluster.h)只考虑当前线程允许使用的 CPU。优先读取 CPU 容量，缺失时使用最高频率。若没有可靠的分组，保留系统调度，双路模式平分线程预算。这里的亲和性属于调度提示，设备可以恢复允许的 CPU 集合。
- 高性能档使用本机选出的单路推理参数。均衡档的 3 线程配置和极速档设置 `B24_POOL=fast`，将单路推理预算限制在性能核数量以内。满载档设置 `B24_POOL=split`，通过 KataGomo 的两个 NN 服务线程各建一个 ONNX 会话。两路最多合用 8 个推理线程，另有 4 个搜索线程。额外会话会增加内存占用，低内存时不启用满载。
- ONNX Runtime 使用顺序图执行和算子内并行。省电、均衡关闭线程池自旋。高性能使用校准结果，极速、满载开启短时间自旋。[搜索参数](../app/src/main/java/com/gomoku/SearchProfile.java)不调整温控、频率或系统电源设置。
- [注意力内核](attention.h)把 225 个查询分成 45 组，每组 5 行。前 224 列每次算 16 列，最后一列单独使用 4 个向量通道。保留 FP32 累加次序和 8 组并行的 softmax。
- 可用 C++17 编译 [cluster_test.cpp](cluster_test.cpp) 验证拓扑分类。在 ARM64 设备上可用 [attention_test.cpp](attention_test.cpp) 对照标量参考。测量方法和适用范围见[验证记录](../qa/README.md)。

## 重建原生程序

本次使用 Android NDK r27c、CMake 3.31.10、Ninja、Git 和 Python 3.12。确保本地 Git 仓库中存在指定提交。输出目录需尚未存在。

```sh
python native/build_android.py --katagomo /path/to/KataGomo --ort /path/to/onnxruntime-android-1.20.0.aar --ndk /path/to/android-ndk-r27c --output build/b24-arm64 --jobs 2
```

[重建脚本](build_android.py) 将指定提交的 cpp 目录导出到临时目录，检查并应用 [移动补丁](katagomo-mobile.patch)，从 AAR 读取头文件和原始运行库，然后编译、去符号并检查每个 ELF 的 LOAD 段对齐。没有改写上游工作树。验证结束后可比较生成目录与 APK 输入目录。移动补丁保留上游搜索与禁手逻辑，缩小 VCF 置换表，增加以下本地 GTP 操作。

| 指令 | 作用 |
| --- | --- |
| `gomoku-play` | 批量同步棋步，避免整局重放时每手都跨进程通信。摆子仍用 `set_position`。 |
| `gomoku-review W 64` | 以指定方和访问量开始复盘，先返回编号确认，再输出结果。下一条命令中断搜索并恢复参数。 |
| `gomoku-proof B` | 在棋盘副本上逐手核验短冲四路线、合法应手、对方直接胜手和最后成五。没有验证成功时返回空结果，继续常规搜索。 |

禁手 JNI 同时提供整盘标记和单点检查。试走检查尚未落子的位置，复盘检查已经放入的黑子。两种情况都在本地副本里把目标当作空点，Java 层的棋盘始终不变。[原生对照](rules_test.cpp)用相同的引擎源文件验证双三、双四、长连、五连和随机局面。

| 产物 | 作用 | 2.0 发布包中的 SHA-256 |
| --- | --- | --- |
| `libkatago.so` | 从 Android 只读原生库目录启动的 GTP 可执行程序 | `1a8a915c98af8d085130956f17cae99e07c048fdc32de4f4babf15208e3500af` |
| `libgomoku_rules.so` | 黑方禁手掩码与试走、复盘单点检查 JNI | `2cec860f1a8a7bb15ec3b342ddd859a7afae430fdd1ac15356004871955318a2` |
| `libonnxruntime.so` | 从固定 AAR 取出的推理库 | `52329b7c8e5fcd5c1aa88b01093215faaef362e3f3d0e374cb8b10d1e4704677` |

交付版本在独立构建目录编译，原生程序经过裁剪和 ELF 检查。重新构建时路径和 GNU build ID 可能不同。目标平台为 Android ARM64，链接时要求 16 KiB 段对齐。实际平板页大小为 4 KiB。

## 来源与许可

保留 [KataGomo 许可](LICENSE-KataGomo)、[上游与第三方声明](../app/src/main/assets/notices) 和 [模型来源记录](../app/src/main/assets/notices/model.txt)。项目代码、上游程序、第三方库、模型分别适用其自身条件。本项目经模型作者同意分发智子 b24 量化权重。
