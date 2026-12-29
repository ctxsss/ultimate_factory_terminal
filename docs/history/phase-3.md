# Phase 3 · 游戏内 Scratch 式图形化积木编辑器

目标环境：Minecraft 1.21.1 · NeoForge 21.1.269 · Java 21 · Super Factory Manager 4.34.0（`maven.modrinth:aecUorJQ:HWz24fIm`）。  
纯客户端（`Dist.CLIENT`），无服务端改动、无新增方块/物品、无独立执行引擎、无新增网络包。  
未引入 Phase 4 功能（文件导入导出、标签自动补全、物品搜索）。

## 核心变动

1. **无损结构编辑（`com.ctxsss.ultimate_factory_terminal.sfml`）**
   - 扩展 `SfmlReader` 与 `SfmlDocument`，新增 `ContainerBounds`、`Container`、`Branch` 与结构化操作：`insert`、`remove`、`move`、`addElse`、`removeElse`。
   - 结构编辑会保留未修改区间、大小写、缩进（新建语句优先跟随同级既有缩进）、BOM、CRLF/LF 换行以及所有 `RawCodeBlock`（`COMMENT`、`BOM`、`UNSUPPORTED`）的顺序与原文。
   - 移动复合块（`Trigger` / `Conditional`）时整段切片搬移原文，内部嵌套注释与 `UNSUPPORTED` 块逐字保留。
   - 禁止删除含有 `RawCodeBlock` 的容器或 `ELSE` 分支；禁止拖拽成环；禁止将 `NAME` 移到触发器之后或将语句移到根级；语法错误草稿（`INVALID_SOURCE`）锁定只读，拒绝任何覆盖。

2. **纯 Java 编辑辅助层（`com.ctxsss.ultimate_factory_terminal.client.editor`）**
   - `BlockFormCodec`：标签 CSV（支持中文、空格、引号转义）、资源过滤（物品、`fluid::`、`fe::`、通配符、引号、`,`/`OR` 分隔）、槽位范围（`0, 2-5`）、Tag（`WITH TAG` / `WITHOUT TAG`）与非负数值校验。
   - `BlockLayout`：Scratch 式垂直 C 型积木布局、空容器落点、最深层命中测试、缩放/平移坐标换算，以及不写回 SFML 的纯视图状态。
   - `EditorSaveGuard`：保存前校验 `Program.MAX_PROGRAM_LENGTH`（32367），超长直接拒绝且不截断、不丢失草稿。
   - `BlockPaletteTemplate`：内置 `NAME`、定时/红石触发器、`INPUT`、`OUTPUT`、`IF`、`FORGET` 7 类积木模板。

3. **真实入口识别与 V1/V2 适配（`mixin` + `client`）**
   - `ProgramEditSource`：按对象引用身份标记真实来源（`MANAGER` / `DISK`），避免仅凭 `SFMTextEditScreenDiskOpenContext` 误命中。
   - `ManagerScreenMixin`（`ManagerScreen.onEditButtonClicked()V`）与 `DiskItemMixin`（`DiskItem.use(...)`）：仅在 `SFMScreenChangeHelpers.showProgramEditScreen(...)` 参数处标记来源。
   - `SFMTextEditScreenV1Mixin` + `SFMTextEditScreenV1BoxMixin`（`V1CursorAccess`）：
     - 显式排除 `TomlEditScreen` 与未标记来源（预览、世界列表、示例、标题页等）。
     - 在 `init()V` 尾部添加顶部「图形化编辑」按钮（自适应小窗口高度防遮挡，重建不重复）。
     - 通过 `children()` 读取实时 `MultiLineEditBox.getValue()`；仅在文本变化时写回；返回时定位诊断偏移并恢复焦点。
     - 通过 duck interface 调用 `MyMultiLineEditBox.setCursorPosition` / `setSelectionCursorPosition`，避免直接引用 `protected` 内部类。
   - `SFMTextEditScreenV2Mixin`：
     - 读取 `textEditContext.getContent()`，并额外保留 V2 `split("\n")` 初始化可能丢失的末尾空行。
     - 写回时使用 `split("\n", -1)` 重建行缓冲并重置安全光标位置。
     - 显式保存走 `openContext.onSaveAndClose(draft)` 原流程。

4. **图形化编辑器界面与本地化**
   - `BlockEditorScreen`：顶部工具栏（返回文本、保存、积木栏折叠、缩放 `-`/`+`/适应、来源与字符计数 `len/32367`）、左侧积木库（支持点击添加与拖拽落点插入）、可滚轮缩放与拖拽平移的蓝图画布、底部状态提示、语法错误红色横幅与一键回原生编辑器修正。
   - `ParameterInspector`：可独立滚轮滚动的右侧参数面板，完整覆盖现有 IR 的 `NAME`、定时/红石触发、`INPUT`/`OUTPUT`、`LIMIT`（数量、`RETAIN`、各自 `EACH`）、资源过滤（物品、`fluid::`、`fe::`、Tag、`WITH`/`WITHOUT`）、`EXCEPT`、标签分发 `EACH`、`EMPTY SLOTS IN`、轮询（`NONE`/`LABEL`/`BLOCK`）、面选择（`EACH SIDE` 或 11 个具体面）、槽位范围、`IF ... HAS ...` 比较与阈值、`ELSE` 增删、`FORGET`；参数校验失败时保留旧快照并在面板底部显示红字错误；输入焦点严格隔离，不与画布快捷键冲突。
   - `BlockDisplayFormatter`：按积木类型着色的标题与摘要渲染，`RawCodeBlock` 使用醒目红橙/灰绿左边框与只读标识。
   - `zh_cn.json` / `en_us.json`：完整中英文本地化键。

## 构建与测试结果

使用 JDK 21（`C:\Program Files\Microsoft\jdk-21.0.8.9-hotspot`）执行 `.\gradlew.bat test build --no-daemon`（未执行 `clean`，完整保留 `build/distributions/` 中 Phase 1/2 旧源码包）：

- `SfmlRoundTripTest`：42 通过 / 0 失败
- `SfmlEditingTest`：7 通过 / 0 失败
- `SfmlStructuralEditingTest`（新增）：9 通过 / 0 失败
- `BlockFormCodecTest`（新增）：5 通过 / 0 失败
- `BlockLayoutTest`（新增）：3 通过 / 0 失败
- **合计：66 通过 / 0 失败 / 0 错误**

构建产物：`build/libs/ultimate_factory_terminal-1.0.0.jar`（151,311 字节，未内嵌 SFM 或 ANTLR）。  
历史源码包保持不变：`build/distributions/ultimate_factory_terminal-phase1-src.zip`、`ultimate_factory_terminal-phase2-src.zip`。

## 客户端冒烟结果

已通过 `.\gradlew.bat runClient --no-daemon` 启动开发环境客户端，日志 `run/logs/latest.log` 确认：
- 同时加载 `Minecraft 1.21.1`、`NeoForge 21.1.269`、`Super Factory Manager (SFM) 4.34.0`、`Ultimate Factory Terminal 1.0.0`。
- 输出 `Ultimate Factory Terminal client initialized`，无 Mixin 报错、无异常。
- 已加载中文资源并成功进入本地测试世界。

## 人工游戏内验证清单

1. **入口过滤**：
   - 从 **管理器 → Edit** 打开编辑器，确认顶部出现「图形化编辑」按钮，点击后来源显示「管理器」。
   - 右键 **手持磁盘** 打开编辑器，确认顶部出现「图形化编辑」按钮，点击后来源显示「手持磁盘」。
   - 打开 **TOML 编辑器**、**示例程序预览**、**世界列表/标题页快捷键编辑器**、**检查结果预览**，确认**不出现**「图形化编辑」按钮。
2. **往返与实时草稿**：
   - 在原生编辑器修改文本但**不保存**，点击「图形化编辑」，确认读取的是实时草稿而非旧磁盘内容。
   - 在图形化编辑器修改后点击「返回文本」（或按 `Esc`），确认回写到原生编辑器且未提交服务器。
   - 切到 V2 编辑器重复打开、切换、窗口缩放、保存流程检查。
3. **画布交互**：
   - 鼠标滚轮以光标为中心缩放；左键空白处 / 中键 / 右键拖拽平移；点击「适应」复位视图。
   - 从左侧积木库点击添加或直接拖拽到高亮插入线（含空 `DO END`、`THEN END`、`ELSE END`）。
   - 拖拽现有积木重排顺序、跨触发器移动、拖入/拖出 `THEN`/`ELSE`，确认未修改区间、注释、`RawCodeBlock` 顺序和原文不变。
4. **参数编辑与中文焦点**：
   - 编辑 `NAME`、`EVERY`/`REDSTONE`、`INPUT`/`OUTPUT`、数量/`RETAIN`/`EACH`、物品/`fluid::`/`fe::`/Tag/`EXCEPT`、多标签（含中文与引号）、`ROUND ROBIN`、`EACH SIDE` 或多面、`SLOTS`、`IF HAS`、`ELSE` 增删、`FORGET`。
   - 在参数输入框使用中文输入法输入字符、`Space`、`Backspace`、方向键、`Esc`（应先关闭面板，不误退回编辑器）。
   - 在小窗口 / GUI 比例 3x、4x 下确认顶部按钮不重叠、积木栏可折叠、参数面板可独立滚轮滚动。
5. **只读兜底与保护**：
   - 含注释或未支持语法（如 `IF (TRUE AND FALSE) THEN ...`）的脚本：确认只读块醒目显示、不可编辑、不可删除包含它们的容器、`ELSE` 含只读块时不可移除，点击可跳转回原生编辑。
   - 含语法错误的草稿：确认顶部出现红字诊断横幅与行/列信息，禁止编辑覆盖，点击「回原生编辑修正」可跳回原生编辑器并定位光标。
   - 超过 32367 字符的草稿：确认计数器变红，点击「保存」提示超长并拒绝截断，草稿保持完整。
6. **显式保存**：
   - 合法且未超长的草稿点击「保存」，确认通过 SFM 原流程保存到管理器 / 手持磁盘并关闭编辑器。

## 未实测项与已知限制

- **未自动实测项**：自动化测试未覆盖真实 GUI 点击/拖拽交互、中文输入法候选框位置、不同 GUI 比例（1x–4x）视觉排版、以及 V1/V2 在管理器与手持磁盘内的端到端保存网络包往返；以上需按上述清单在游戏内人工确认。
- **已知限制**：
  - `SFMTextEditScreenV2` 本身在 SFM 4.34.0 中无内置保存按钮，其 `onClose` 使用 `setScreen(previousScreen)`，而 `ISFMTextEditScreenOpenContext.onSaveAndClose` 使用 `popScreen()`。图形化界面在 V2 模式下显式保存严格调用 SFM 原 `onSaveAndClose`，因此关闭后可能直接回到游戏画面而非原界面（与 SFM 原接口行为一致）。
  - 含注释或未支持语法的 `RawCodeBlock` 在图形化视图中仅提供只读查看与单行/多行截断预览，修改需回原生文本编辑器。
  - 当拖动一个**自身内部包含 `RawCodeBlock`** 的复合块（如整个 `IF`）越过另一个外部 `RawCodeBlock` 时，所有 `RawCodeBlock` 原文与集合完整保留，但跨移动子树前后相对位置随所在容器一起移动。
  - 原生 V1 的 `MultiLineEditBox.setValue` 在部分情形会过滤 `\r`；未做任何修改时从图形化界面切回原生编辑不会调用 `setValue`，避免无谓改写。
  - 布局（平移、缩放、折叠状态）仅存在于内存，关闭界面即丢弃，不写入 SFML。
