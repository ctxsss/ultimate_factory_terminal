# SFM 4.34.0 对接清单

[官方源码标签 4.34.0-1.21.1](https://github.com/TeamDman/SuperFactoryManager/tree/4.34.0-1.21.1) · `f5366c79c823ff52712130e69dd9c8166c70bd14` · [Modrinth 发行版](https://modrinth.com/mod/super-factory-manager/version/HWz24fIm)

该版本已从公开仓库取得，无需重复复制。若实际使用其他构建，请提供对应标签或提交号。私有修改版请附下列路径中有变化的文件及修改过的语法样例。无需提供存档、生成的 ANTLR 源码或服务器配置。

## Phase 1 核对结果

以下是后续实现计划。本阶段的客户端 Mixin 列表为空。

| 位置 | 已确认的行为 | 后续处理 |
| --- | --- | --- |
| `ManagerScreen.onEditButtonClicked()V` | 创建带程序、磁盘标签和保存回调的上下文 | 识别管理器来源并沿用原版可编辑性判断。手持磁盘经 `DiskItem.use` 另行打开。 |
| `SFMTextEditScreenV1.init()V` | 默认编辑器，创建文本框并从 `initialValue()` 初始化 | 候选注入点为 `TAIL`，添加图形化、导入、导出按钮。当前稿取自 `textarea.getValue()`，回写走 `setValue`。重建和缩放时保留草稿且避免按钮重复。 |
| `SFMTextEditScreenV1.saveAndClose()V` | 将实时值传给打开上下文的 `onSaveAndClose` | 仅显式保存才进入原链路。切换不关闭原编辑器，不提交程序。 |
| `SFMTextEditScreenV2.init()V` | 另一个可选编辑器，打开策略为 `Replace` | 可在 `TAIL` 注册按钮。读取 `textEditContext.getContent()`。该类没有 V1 的 `saveAndClose`，需单独验证回写、光标和返回行为。 |
| `ISFMTextEditScreenOpenContext.labelPositionHolder()` | 返回标签及坐标映射 | 只读提取 `labels()` 中已绑定的名称，过滤空位置集。无需新增网络协议。 |

仅凭磁盘上下文类型会误命中 TOML 编辑器和世界列表工具。应限定程序编辑来源，排除配置、示例、无保存回调的预览。未识别的编辑器保留原有行为。

## 双向转换的边界

1. SFML 原文是唯一事实来源。未编辑区间逐字复用，只格式化新建或修改的节点。空白与行注释在隐藏通道中，必须覆盖首尾、节点之间、嵌套块内和行尾。边界不确定时扩大 `RawCodeBlock` 至完整语句或整段原文，保留顺序。范例脚本见仓库根目录的 [examples](https://github.com/TeamDman/SuperFactoryManager/tree/4.34.0-1.21.1/examples)。
2. 使用 Minecraft 子工程中的语法文件。ANTLR 4.13.1 生成的 `ca.teamdman.langs.SFMLLexer` 和 `SFMLParser` 已在 SFM JAR 中。纯 Java 层可在不启动游戏的条件下验证语法。游戏内的 `ProgramBuilder` 还读取 SFM 配置与注册表，不能替代独立的文本往返测试。
3. 不按换行分句。表示标签分发的 `EACH` 在 `FROM` 或 `TO` 之后、标签之前，数量也有单独的 `EACH`。轮询位于标签之后、面与槽位之前。生成器以语法文件为准。语法错误时保存完整草稿与诊断位置，禁止以错误恢复产生的残缺语法树覆盖原文。
4. 本地文件往返与原版磁盘持久化分别验证。V2 的字符串分行可丢失末尾空行，`DiskItem.setProgram` 会移除回车。保留文件换行信息，原版缓冲区有差异时提示。ANTLR 码点位置与 Java UTF-16 偏移需转换，测试包含中文和非 BMP 字符。
5. 管理器的 `sendProgram` 会调用 `SFMPacketDaddy.truncate`，手持磁盘的写包也有长度限制。进入保存回调前检查 `Program.MAX_PROGRAM_LENGTH`，超限时保留草稿并允许导出，禁止静默截断。布局不写入 SFML。

## 官方文件路径

以下路径相对于仓库中的 `platform/minecraft/`。点击文件名即可打开对应标签下的源码。

### 构建与语法

- [`gradle.properties`](https://github.com/TeamDman/SuperFactoryManager/blob/4.34.0-1.21.1/platform/minecraft/gradle.properties)
- [`build.gradle`](https://github.com/TeamDman/SuperFactoryManager/blob/4.34.0-1.21.1/platform/minecraft/build.gradle)
- [`gradle/dependencies/1.21.1/dependencies.gradle`](https://github.com/TeamDman/SuperFactoryManager/blob/4.34.0-1.21.1/platform/minecraft/gradle/dependencies/1.21.1/dependencies.gradle)
- [`gradle/generate-grammar-source.gradle`](https://github.com/TeamDman/SuperFactoryManager/blob/4.34.0-1.21.1/platform/minecraft/gradle/generate-grammar-source.gradle)
- [`src/main/resources/META-INF/neoforge.mods.toml`](https://github.com/TeamDman/SuperFactoryManager/blob/4.34.0-1.21.1/platform/minecraft/src/main/resources/META-INF/neoforge.mods.toml)
- [`src/main/antlr/sfml/SFML.g4`](https://github.com/TeamDman/SuperFactoryManager/blob/4.34.0-1.21.1/platform/minecraft/src/main/antlr/sfml/SFML.g4)

### 语法树、诊断与长度限制

- [`src/main/java/ca/teamdman/sfml/program_builder/ProgramBuilder.java`](https://github.com/TeamDman/SuperFactoryManager/blob/4.34.0-1.21.1/platform/minecraft/src/main/java/ca/teamdman/sfml/program_builder/ProgramBuilder.java)
- [`src/main/java/ca/teamdman/sfml/program_builder/ProgramBuildResult.java`](https://github.com/TeamDman/SuperFactoryManager/blob/4.34.0-1.21.1/platform/minecraft/src/main/java/ca/teamdman/sfml/program_builder/ProgramBuildResult.java)
- [`src/main/java/ca/teamdman/sfml/program_builder/ProgramMetadata.java`](https://github.com/TeamDman/SuperFactoryManager/blob/4.34.0-1.21.1/platform/minecraft/src/main/java/ca/teamdman/sfml/program_builder/ProgramMetadata.java)
- [`src/main/java/ca/teamdman/sfml/program_builder/ListErrorListener.java`](https://github.com/TeamDman/SuperFactoryManager/blob/4.34.0-1.21.1/platform/minecraft/src/main/java/ca/teamdman/sfml/program_builder/ListErrorListener.java)
- [`src/main/java/ca/teamdman/sfml/ast/ASTBuilder.java`](https://github.com/TeamDman/SuperFactoryManager/blob/4.34.0-1.21.1/platform/minecraft/src/main/java/ca/teamdman/sfml/ast/ASTBuilder.java)
- [`src/main/java/ca/teamdman/sfml/ast/Program.java`](https://github.com/TeamDman/SuperFactoryManager/blob/4.34.0-1.21.1/platform/minecraft/src/main/java/ca/teamdman/sfml/ast/Program.java)
- [`src/main/java/ca/teamdman/sfml/ast/ToStringPretty.java`](https://github.com/TeamDman/SuperFactoryManager/blob/4.34.0-1.21.1/platform/minecraft/src/main/java/ca/teamdman/sfml/ast/ToStringPretty.java)

### 管理器和编辑器入口

- [`src/main/java/ca/teamdman/sfm/client/screen/ManagerScreen.java`](https://github.com/TeamDman/SuperFactoryManager/blob/4.34.0-1.21.1/platform/minecraft/src/main/java/ca/teamdman/sfm/client/screen/ManagerScreen.java)
- [`src/main/java/ca/teamdman/sfm/client/screen/SFMScreenChangeHelpers.java`](https://github.com/TeamDman/SuperFactoryManager/blob/4.34.0-1.21.1/platform/minecraft/src/main/java/ca/teamdman/sfm/client/screen/SFMScreenChangeHelpers.java)
- [`src/main/java/ca/teamdman/sfm/client/registry/SFMTextEditors.java`](https://github.com/TeamDman/SuperFactoryManager/blob/4.34.0-1.21.1/platform/minecraft/src/main/java/ca/teamdman/sfm/client/registry/SFMTextEditors.java)
- [`src/main/java/ca/teamdman/sfm/common/config/SFMClientTextEditorConfig.java`](https://github.com/TeamDman/SuperFactoryManager/blob/4.34.0-1.21.1/platform/minecraft/src/main/java/ca/teamdman/sfm/common/config/SFMClientTextEditorConfig.java)
- [`src/main/java/ca/teamdman/sfm/client/screen/text_editor/ISFMTextEditScreen.java`](https://github.com/TeamDman/SuperFactoryManager/blob/4.34.0-1.21.1/platform/minecraft/src/main/java/ca/teamdman/sfm/client/screen/text_editor/ISFMTextEditScreen.java)
- [`src/main/java/ca/teamdman/sfm/client/screen/text_editor/SFMTextEditScreenV1.java`](https://github.com/TeamDman/SuperFactoryManager/blob/4.34.0-1.21.1/platform/minecraft/src/main/java/ca/teamdman/sfm/client/screen/text_editor/SFMTextEditScreenV1.java)
- [`src/main/java/ca/teamdman/sfm/client/screen/text_editor/SFMTextEditScreenV2.java`](https://github.com/TeamDman/SuperFactoryManager/blob/4.34.0-1.21.1/platform/minecraft/src/main/java/ca/teamdman/sfm/client/screen/text_editor/SFMTextEditScreenV2.java)
- [`src/main/java/ca/teamdman/sfm/client/text_editor/ISFMTextEditScreenOpenContext.java`](https://github.com/TeamDman/SuperFactoryManager/blob/4.34.0-1.21.1/platform/minecraft/src/main/java/ca/teamdman/sfm/client/text_editor/ISFMTextEditScreenOpenContext.java)
- [`src/main/java/ca/teamdman/sfm/client/text_editor/SFMTextEditScreenDiskOpenContext.java`](https://github.com/TeamDman/SuperFactoryManager/blob/4.34.0-1.21.1/platform/minecraft/src/main/java/ca/teamdman/sfm/client/text_editor/SFMTextEditScreenDiskOpenContext.java)
- [`src/main/java/ca/teamdman/sfm/client/text_editor/TextEditContext.java`](https://github.com/TeamDman/SuperFactoryManager/blob/4.34.0-1.21.1/platform/minecraft/src/main/java/ca/teamdman/sfm/client/text_editor/TextEditContext.java)

### 标签与保存链路（只读核对）

- [`src/main/java/ca/teamdman/sfm/common/label/LabelPositionHolder.java`](https://github.com/TeamDman/SuperFactoryManager/blob/4.34.0-1.21.1/platform/minecraft/src/main/java/ca/teamdman/sfm/common/label/LabelPositionHolder.java)
- [`src/main/java/ca/teamdman/sfm/common/containermenu/ManagerContainerMenu.java`](https://github.com/TeamDman/SuperFactoryManager/blob/4.34.0-1.21.1/platform/minecraft/src/main/java/ca/teamdman/sfm/common/containermenu/ManagerContainerMenu.java)
- [`src/main/java/ca/teamdman/sfm/common/item/DiskItem.java`](https://github.com/TeamDman/SuperFactoryManager/blob/4.34.0-1.21.1/platform/minecraft/src/main/java/ca/teamdman/sfm/common/item/DiskItem.java)
- [`src/main/java/ca/teamdman/sfm/common/net/SFMPacketDaddy.java`](https://github.com/TeamDman/SuperFactoryManager/blob/4.34.0-1.21.1/platform/minecraft/src/main/java/ca/teamdman/sfm/common/net/SFMPacketDaddy.java)
- [`src/main/java/ca/teamdman/sfm/common/net/ServerboundManagerProgramPacket.java`](https://github.com/TeamDman/SuperFactoryManager/blob/4.34.0-1.21.1/platform/minecraft/src/main/java/ca/teamdman/sfm/common/net/ServerboundManagerProgramPacket.java)
- [`src/main/java/ca/teamdman/sfm/common/net/ServerboundDiskItemSetProgramPacket.java`](https://github.com/TeamDman/SuperFactoryManager/blob/4.34.0-1.21.1/platform/minecraft/src/main/java/ca/teamdman/sfm/common/net/ServerboundDiskItemSetProgramPacket.java)

### 需要排除的非目标上下文

- [`src/main/java/ca/teamdman/sfm/client/screen/TomlEditScreen.java`](https://github.com/TeamDman/SuperFactoryManager/blob/4.34.0-1.21.1/platform/minecraft/src/main/java/ca/teamdman/sfm/client/screen/TomlEditScreen.java)
- [`src/main/java/ca/teamdman/sfm/client/handler/SelectWorldScreenOpenTextEditorKeyHandler.java`](https://github.com/TeamDman/SuperFactoryManager/blob/4.34.0-1.21.1/platform/minecraft/src/main/java/ca/teamdman/sfm/client/handler/SelectWorldScreenOpenTextEditorKeyHandler.java)
- [`src/main/java/ca/teamdman/sfm/client/text_editor/SFMTextEditScreenExampleProgramOpenContext.java`](https://github.com/TeamDman/SuperFactoryManager/blob/4.34.0-1.21.1/platform/minecraft/src/main/java/ca/teamdman/sfm/client/text_editor/SFMTextEditScreenExampleProgramOpenContext.java)
- [`src/main/java/ca/teamdman/sfm/client/text_editor/SFMTextEditScreenTitleScreenOpenContext.java`](https://github.com/TeamDman/SuperFactoryManager/blob/4.34.0-1.21.1/platform/minecraft/src/main/java/ca/teamdman/sfm/client/text_editor/SFMTextEditScreenTitleScreenOpenContext.java)
