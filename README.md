# METS 电力拔刀剑 · SCEX 移植版

**原模组：More Electric Tools（METS），作者 LT_lrsoft。**

**原模组仓库：[lr8soft/MoreElectricTools](https://github.com/lr8soft/MoreElectricTools)。**

本项目将 METS 中的电力拔刀剑内容移植为独立附属，面向 **Minecraft 1.21.1 / NeoForge / Java 21**，与奇点迭代（Singularity Iteration）和 SlashBlade:Resharped 联动。它不是完整 METS 移植，也不是原作者官方发行版。

当前版本 **0.1.0-dev.11**（预发布），modid：`si_slashblade`。

**[下载 JAR 与源码](https://github.com/rianfalltwilight-lab/scex-mets-electric-slashblade/releases/tag/v0.1.0-dev.11)** · [更新记录](CHANGELOG.md)

## 模组内容

- 十把电力刀、升级配方与电量组件，使用奇点迭代 EU 能源体系。
- 移植对应的连段、7 项 SA、5 项 SE、剑气与次元效果，适配现代拔刀剑渲染和战斗接口。
- 支持充电、电量消耗、刀的计数继承及来源刀识别；伤害遵循事件取消、无敌及 PvP 规则。
- 提供配方开关；关闭配方不删除物品注册。

未实现旧 Minecraft 1.12 世界/NBT 自动导入、LastSmith 整体移植或所有第三方私有库存兼容。现代动作资源适配不等同于旧版动画逐帧复刻。

## 安装与兼容

客户端与服务端安装同一主 JAR。

| 前置 | 要求 | 实测版本 |
|---|---|---|
| Minecraft / NeoForge | 1.21.1 / 21.1 以上 | NeoForge 21.1.248 |
| 奇点迭代（Singularity Iteration） | **0.1.7.14 以上、0.2 以下** | 0.1.7.14、0.1.11.365、0.1.11.436 |
| SlashBlade:Resharped（重锋） | 推荐 **2.2.3** | 2.2.1、2.2.3 |
| [旧梦重铸](https://github.com/rianfalltwilight-lab/seac-slashblade-old-dream-reforged) | 可选 | 0.3.0-dev.12、dev.13 |

- 奇点迭代 0.1.7.12 及更早版本使用不同的接口包名，不能与本版同装；仍在用 0.1.7.10 的请留在 dev.6。
- 重锋没有设版本上限或下限，表中未列出的版本没有测试。重锋、奇点迭代各自的前置也须安装。
- 从 dev.6 升级：物品、组件、配方的 ID 和十把刀的数值都没有变。升级前仍请备份世界。
- acceptance、contracts 源集是测试用的，不进入主 JAR，不要放进玩家的 mods。

### 与旧梦重铸同装

不装旧梦重铸也能正常使用。同装且处于旧版模式时，连段、铁砧修理和耐久附魔按旧梦重铸的规则计算，修理与损耗仍换算成 EU，只结算一次。

已知差异：旧版模式下，如果别的保护类模组把一次近战伤害改成 0，这一刀仍可能触发命中效果并扣一次电；SA 不会因此放出剑阵。

## 源码与构建

源码与构建脚本公开供查阅、修改和复现。需要 Java 21 和 Python 3.11 以上（`check` 与游戏内契约使用）。将 `dependencies.sha256.json` 列出的四个依赖放入 `libs/`，文件名、大小和 SHA-256 必须完全匹配；构建自动检查，源码不内嵌这些第三方 JAR。

依赖项目分别为 [SlashBlade:Resharped](https://modrinth.com/mod/slashblade-resharped)、Singularity Iteration、mrqx's Slashblade Core、[Curios](https://modrinth.com/mod/curios)。请从各项目官方发行渠道获取清单中的精确版本，不能拿相似名称的文件代替。

Windows PowerShell：

```powershell
./gradlew.bat --no-daemon build
```

macOS / Linux：

```bash
java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain --no-daemon build -PvalidationPython=python3
```

构建锁定 Gradle 9.2.1、ModDevGradle 2.0.144、NeoForge 21.1.248。`check` 包含电量计算、资源和校验脚本自身的检查；`runContracts` 会启动一个测试服务端，`runAcceptance` 会启动客户端，两者都需要独立目录，不要指向正式世界。

## 来源、许可与署名

维护者已取得原作者对本移植公开源码与发布的同意。本仓库保留 [METS 原许可](LICENSE-METS.txt) 和 [来源说明](THIRD-PARTY-NOTICES.md)，原代码、模型及材质权利归各原作者所有。

本项目沿用上游自定义许可，不额外授予商业用途或任意再分发权利，也不冒称采用 MIT/LGPL 等标准开源许可证。SCEX 适配和验证由 AI 工具（OpenAI Codex；dev.11 另有 Claude）在维护者监督下辅助完成。

## 验证范围

dev.11 在独立服务端运行了游戏内契约，十把刀全部通过，没有失败项：

- 重锋 2.2.3 + 奇点迭代 0.1.7.14（本仓库锁定的构建输入）。
- 重锋 2.2.3 + 奇点迭代 0.1.11.365、0.1.11.436，分别测试单装、与旧梦重铸 dev.13 同装；0.1.11.436 另测了同装但关闭旧版战斗。
- 重锋 2.2.1 + 奇点迭代 0.1.11.365，分别测试单装、与旧梦重铸 dev.13 同装。

没有做的：本版没有重跑客户端画面与按键验收，没有测试多人联机、长期运行和完整整合包；Modrinth 上的奇点迭代 0.1.11.355 没有直接测试，用相近的 0.1.11.365 代替；没有拿 dev.6 的旧存档实际升级。
