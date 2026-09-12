# METS 电力拔刀剑 · SCEX 移植版

**原模组：More Electric Tools（METS），作者 LT_lrsoft。**

**原模组仓库：[lr8soft/MoreElectricTools](https://github.com/lr8soft/MoreElectricTools)。**

本项目将 METS 中的电力拔刀剑内容移植为独立附属，面向 **Minecraft 1.21.1 / NeoForge / Java 21**，与奇点迭代（Singularity Iteration）和 SlashBlade:Resharped 联动。它不是完整 METS 移植，也不是原作者官方发行版。

当前版本 **0.1.0-dev.6**，modid：`si_slashblade`。

**[下载 JAR 与源码](https://github.com/rianfalltwilight-lab/scex-mets-electric-slashblade/releases/tag/v0.1.0-dev.6)**

## 模组内容

- 十把电力刀、升级配方与电量组件，使用奇点迭代 EU 能源体系。
- 移植对应的连段、7 项 SA、5 项 SE、剑气与次元效果，适配现代拔刀剑渲染和战斗接口。
- 支持充电、电量消耗、刀的计数继承及来源刀识别；伤害遵循事件取消、无敌及 PvP 规则。
- 提供配方开关；关闭配方不删除物品注册。

未实现旧 Minecraft 1.12 世界/NBT 自动导入、LastSmith 整体移植或所有第三方私有库存兼容。现代动作资源适配不等同于旧版动画逐帧复刻。

## 安装与兼容

客户端与服务端安装同一主 JAR。必需前置为 **奇点迭代 0.1.7.10** 和 **SlashBlade:Resharped**。实际构建与已有验证使用 NeoForge 21.1.248、重锋 2.0.5；声明允许的版本范围不等于所有版本均已测试。依赖模组自身的前置也须满足。

本版采用 NeoForge `[21.1,)` 与 SlashBlade `[0,)` 的运行声明；奇点迭代仍锁定 `[0.1.7.10]`。测试探针与 acceptance/contracts 源集不进入主 JAR，不要放入玩家 mods。

## 源码与构建

源码与构建脚本公开供查阅、修改和复现。使用 Java 21，将 `dependencies.sha256.json` 列出的四个依赖放入 `libs/`，文件名、大小和 SHA-256 必须完全匹配；构建自动检查，源码不内嵌这些第三方 JAR。

依赖项目分别为 [SlashBlade:Resharped](https://modrinth.com/mod/slashblade-resharped)、Singularity Iteration、mrqx's Slashblade Core、[Curios](https://modrinth.com/mod/curios)。请从各项目官方发行渠道获取清单中的精确版本，不能拿相似名称的文件代替。

Windows PowerShell：

```powershell
./gradlew.bat --no-daemon build
```

已有完整 Gradle 缓存时可增加 `--offline`。构建锁定 Gradle 9.2.1、ModDevGradle 2.0.144、NeoForge 21.1.248。`check` 包含能源数学合同；`runContracts` 和 `runAcceptance` 需要独立测试环境，不要指向生产世界。

## 来源、许可与署名

维护者已取得原作者对本移植公开源码与发布的同意。本仓库保留 [METS 原许可](LICENSE-METS.txt) 和 [来源说明](THIRD-PARTY-NOTICES.md)，原代码、模型及材质权利归各原作者所有。

本项目沿用上游自定义许可，不额外授予商业用途或任意再分发权利，也不冒称采用 MIT/LGPL 等标准开源许可证。SCEX 适配和验证由 OpenAI Codex 在维护者监督下辅助完成。

## 验证范围

本次发布已核对当前 dev.6 主 Java 源码与对应 sources JAR，一共 23 个文件一致；公开运行 JAR 的程序与游戏资源保持不变，仅更新公开发行身份和许可说明。dev.6 已出现在既有 2.7.0 联合交付记录中。本次没有重新执行客户端、多人或长期性能测试，不将早期 dev.4/4.1 测试计数直接冒认为 dev.6 的新验收。

本次 GitHub 发布不修改生产服或玩家更新源。
