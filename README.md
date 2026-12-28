# Ultimate Factory Terminal

为 **Super Factory Manager (SFM)** 打造的游戏内 **Scratch 式垂直积木图形化编辑器**，同时支持服务端可控的原生高频计时器与 `.sfm` / `.txt` 文件导入导出。

| 项目 | 信息 |
| --- | --- |
| Minecraft | `1.21.1` |
| 加载器 | `NeoForge 21.1.269` |
| Java | `21` |
| 前置依赖 | [Super Factory Manager 4.34.0](https://modrinth.com/mod/super-factory-manager/version/HWz24fIm)（需单独安装，本模组不内嵌 SFM） |
| 运行端 | **双端模组**（客户端与服务端均需安装） |
| 当前版本 | [`v1.0`](https://github.com/ctxsss/ultimate_factory_terminal/releases/tag/v1.0) |
| 开源协议 | [MIT License](LICENSE) |

---

## 主要功能

- **Scratch 式垂直积木编辑器**
  - 直接适配 SFM 原生 `V1` / `V2` 编辑器，仅在真实的**管理器**与**手持磁盘**入口启用（自动排除 TOML 配置、示例预览与世界列表等非程序界面）。
  - 支持滚轮缩放、画布拖拽平移、自适应视图、积木拖拽排序/跨容器移动、嵌套 `THEN` / `ELSE` 分支，以及独立注释块的增删改。
  - 完整覆盖现有 IR：`NAME`、定时与红石脉冲触发器、`INPUT` / `OUTPUT`、数量/`RETAIN`/`EACH`、资源过滤（物品、`fluid::`、`fe::`、`Tag`、`EXCEPT`）、标签、轮询、面、槽位、`IF ... HAS ...`、`FORGET`。
- **SFML 文本唯一事实来源（无损编辑）**
  - 保留未修改区间的大小写、缩进、BOM、混合换行以及注释与只读原文块（`RawCodeBlock`）顺序。
  - 语法错误草稿只读锁定并给出行/列诊断，可一键跳回原生文本编辑器修正，绝不覆盖原草稿。
  - 显式保存严格校验 `32367` 字符上限，超长直接拒绝并保留草稿，绝不静默截断。
- **磁盘标签表与 VSCode 式自动补全**
  - 可开关的「标签表」面板（**默认关闭**），只读展示当前磁盘已推送的标签及绑定方块数量；点击可直接填入或复制。
  - 标签、物品、流体、能量（`fe::`）、Tag 输入框均支持置顶渲染的 VSCode 式自动补全（如输入物品首字母即可提示匹配项）。
  - 补全开关可在编辑器「设置」菜单中调整（默认开启）。
- **多条件选择器与代码块复制**
  - `INPUT` / `OUTPUT` 含多个限制条件时，通过页签/翻页切换单条条件编辑（新增条件数量默认留空），告别长列表堆叠。
  - 支持对计时器（含内部全部子积木与注释）、条件、传输、遗忘等代码块按 `×1` / `×2` / `×4` / `×5` / `×10` 或自定义份数一键复制，提升并发吞吐。
- **文件导入导出**
  - 内置系统原生文件选择器（支持任意路径与中文文件名）。
  - 支持导入 `.sfm` / `.sfml` 或将 `.txt` 规整转译为 SFML 导入当前草稿（非法后缀会明确报错提示）。
  - 支持将当前草稿原样导出为 `.sfm` 文件（默认目录 `<gameDir>/sfm_programs/`）。
- **服务端可控原生高频计时器**
  - 管理员可在服务端配置中决定是否开启低于 `20 tick` 的高频模式，并限定允许生效的最低 `tick` 数（最低 `1 tick`）。
  - 开启后玩家可直接在计时器填入小于 `20` 的数值并由 SFM 原生执行；低于配置下限的数值将无法编译生效。
- **清晰的保存 / 退出流程**
  - 默认打开图形化编辑界面（可在设置中关闭改回默认文本编辑器）。
  - 「保存」与「退出」分离：点击保存后停留在编辑器中继续编辑；点击「退出」或按 `Esc` 直接返回管理器或游戏画面（有未保存更改时会弹出保存提醒）。

---

## 安装说明

1. 安装 Minecraft `1.21.1` 与 NeoForge `21.1.269`。
2. 下载并安装对应版本的 **Super Factory Manager 4.34.0**。
3. 从 [Releases](https://github.com/ctxsss/ultimate_factory_terminal/releases) 下载 `ultimate_factory_terminal-1.0.0.jar`，同时放入**客户端与服务端**的 `mods/` 目录。

> 注：自 `alpha1.5` / `v1.0` 起，由于包含服务端高频计时器配置与编译期校验，联机时服务端与客户端均需安装本模组。

---

## 使用速览

打开任意 SFM 管理器点击 **Edit**，或右键手持程序磁盘，即可进入图形化编辑界面（也可随时点击顶部「文本」切回原生代码编辑器）。

| 操作 | 说明 |
| --- | --- |
| 鼠标滚轮 | 在画布上缩放视图；在参数面板 / 标签表 / 补全框上独立滚动列表 |
| 左键空白处 / 中键 / 右键拖拽 | 平移画布 |
| 点击左侧积木库 / 拖拽到蓝线 | 添加新积木（支持空 `DO END`、`THEN END`、`ELSE END`） |
| 拖拽现有积木 | 排序或跨容器移动 |
| 点击积木 / `✎` 按钮 | 打开右侧参数面板编辑字段或复制代码块 |
| `Ctrl+Space` | 在支持补全的输入框中手动展开全部候选项 |
| `↑` / `↓` · `Tab` / `Enter` · `Esc` | 选择并接受自动补全，或关闭补全框 |
| `Esc` | 依次关闭弹窗 → 补全框 → 参数面板 → 退出编辑器（未保存时弹窗提醒） |

---

## 配置项

- **服务端管理员配置**（随存档保存，联机自动同步，不在游戏内设置菜单中显示）：  
  `<world>/serverconfig/ultimate_factory_terminal-server.toml`

  ```toml
  [high_frequency]
      # 是否允许低于 SFM 默认 20 tick 的高频计时器
      enableHighFrequencyMode = true
      # 启用高频后允许生效的最低 tick 数（范围：1 ~ 20）
      minTickInterval = 1
  ```

- **客户端界面偏好**（仅保存在本地，不写入 SFML 脚本）：  
  `config/ultimate_factory_terminal-client.properties`  
  可在图形化编辑器顶部「设置」菜单中切换「自动补全」与「默认使用图形化界面」。

---

## 从源码构建

需要 **JDK 21**。在 PowerShell 下若默认 Java 版本不是 21，请先将当前会话的 `$env:JAVA_HOME` 指向本机 JDK 21：

```powershell
.\gradlew.bat test        # 运行纯 Java 单元测试（无需启动游戏）
.\gradlew.bat build       # 构建模组 JAR（输出至 build/libs/ultimate_factory_terminal-1.0.0.jar）
.\gradlew.bat runClient   # 启动开发环境客户端
```

## 相关文档

- [Phase 3 实现与验证说明](docs/phase-3.md)
- [Phase 2 · SFML 双向转换约定](docs/phase-2.md)
- [SFM 4.34.0 对接清单](docs/sfm-source-map.md)

## 许可协议

本项目采用 [MIT License](LICENSE) 开源。
