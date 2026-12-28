# Ultimate Factory Terminal

[![GitHub Release](https://img.shields.io/github/v/release/ctxsss/ultimate_factory_terminal?logo=github&color=2563eb)](https://github.com/ctxsss/ultimate_factory_terminal/releases/latest)
[![CurseForge 下载量](https://img.shields.io/curseforge/dt/1912191?logo=curseforge&label=CurseForge&color=f16436)](https://www.curseforge.com/minecraft/mc-mods/ultimate-factory-terminal)
[![构建状态](https://github.com/ctxsss/ultimate_factory_terminal/actions/workflows/build.yml/badge.svg?branch=1.21)](https://github.com/ctxsss/ultimate_factory_terminal/actions/workflows/build.yml)
[![MIT 许可证](https://img.shields.io/badge/License-MIT-64748b)](LICENSE)

[![Minecraft 1.21](https://img.shields.io/badge/Minecraft-1.21-43853d)](#安装)
[![NeoForge 21.0.167+](https://img.shields.io/badge/NeoForge-21.0.167%2B-e87524)](https://neoforged.net/)
[![SFM 4.34.0](https://img.shields.io/badge/SFM-4.34.0-8250df)](https://modrinth.com/mod/super-factory-manager/version/5W8HLqKN)
[![Java 21](https://img.shields.io/badge/Java-21-007396)](#安装)

**用积木编写 Super Factory Manager 程序，随时切回 SFML 源码。**

想让熔炉每秒收到一批矿石？在游戏里拖入一个定时触发器，接上输入和输出积木，选好箱子标签和熔炉朝向，就能让 SFM 执行这条生产线。已有的手写脚本也可以直接打开，边看积木边改代码。

[从源码构建 1.21 版](#从源码构建) · [下载必需的 SFM 4.34.0](https://modrinth.com/mod/super-factory-manager/version/5W8HLqKN) · [反馈问题](https://github.com/ctxsss/ultimate_factory_terminal/issues)

## 安装

| 组件 | v1.0 要求 |
| --- | --- |
| Minecraft Java 版 | 1.21 |
| NeoForge | 21.0.167 或更高的 21.0.x 版本 |
| Super Factory Manager | 4.34.0，需单独安装 |
| Java | 21 |

请确认 SFM 文件名包含 `MC1.21-4.34.0`。同为 4.34.0 的 MC1.21.1 构建与此分支不兼容。

把 Ultimate Factory Terminal 和 SFM 的两个 JAR 放进游戏实例的 `mods` 文件夹。**联机时，服务器和每位玩家都要安装这两个模组。**

## 第一条生产线

下面的例子每 20 游戏刻尝试从原料箱取出最多 8 个粗铁，送到熔炉顶部。先给熔炉备好燃料。

1. 用 SFM 线缆把工厂管理器、箱子和熔炉连起来。用标签枪给箱子标记 `ores`，给熔炉标记 `furnace`，再把标签推送到程序磁盘。
2. 从管理器打开程序，或手持磁盘打开编辑器。默认进入积木画布。如果看到源码，点击 **图形化编辑**。
3. 添加 **定时触发器**，设为 20 ticks。在它里面依次放入 **INPUT** 和 **OUTPUT**。
4. 输入积木选择 `ores`，资源填 `minecraft:raw_iron`，数量填 `8`。输出积木选择 `furnace`，面选 `TOP`。
5. 点击 **保存**。若从手持磁盘开始编辑，把磁盘放回管理器即可运行。

切回 **文本** 可以看到对应的 SFML。也可以把下面的程序粘贴到原生编辑器，再切回积木查看。

```sfml
EVERY 20 TICKS DO
    INPUT 8 minecraft:raw_iron FROM ores
    OUTPUT TO furnace TOP SIDE
END
```

## 编辑技巧

| 想做什么 | 在编辑器里怎么做 |
| --- | --- |
| 调整执行顺序 | 拖动积木重新排序，把语句放进触发器或 IF / ELSE 分支。滚轮缩放，点击 **适应** 找回整个程序。 |
| 搬运流体或能量 | 在资源栏输入 `fluid::water` 或 `fe::`。用槽位、面、Tag 和 `EXCEPT` 限定传输范围。 |
| 给多台机器分料 | 用 `EACH` 分别处理目标，或用 `ROUND ROBIN` 按标签或方块轮流分配。 |
| 查找标签和资源 | 点击 **标签** 查看磁盘上的标签。输入时用 ↑ / ↓ 选择候选，按 Tab 或 Enter 补全。 |
| 修改复杂表达式 | 画布会把暂不支持的语法保留为只读原文块。切回 **文本** 修改，再返回画布。 |
| 默认使用源码 | 在 **设置** 中关闭「打开编辑时默认使用图形化界面」。自动补全也可以单独关闭。 |

**切换视图不会自动保存。** 点击 **保存** 可写入程序并继续编辑。按 Esc 退出时，如果还有未保存的修改，编辑器会提示你选择。

## 备份和分享

- **导入** 支持 UTF-8 编码的 `.sfm`、`.sfml` 和包含 SFML 代码的 `.txt`。导入后先检查草稿，确认标签与当前工厂一致再保存。
- **导出** 可把当前程序保存为 `.sfm` 或 `.sfml`。默认目录是游戏实例下的 `sfm_programs/`，也可以自行选择位置。省略扩展名时自动补上 `.sfm`。

## 服务器设置

v1.0 默认开启高频定时，允许的最短间隔为 1 tick。这个设置只改变可用的下限，已有程序仍按各自设置的间隔运行。大型工厂建议先从 20 ticks 开始，根据服务器负载逐步调整。

管理员可以编辑世界目录下的 `serverconfig/ultimate_factory_terminal-server.toml`。

```toml
[high_frequency]
enableHighFrequencyMode = true
minTickInterval = 1
```

`minTickInterval` 可设为 1 到 20。将 `enableHighFrequencyMode` 改为 `false` 可恢复 SFM 自身的间隔限制。

## 从源码构建

使用 JDK 21，在项目根目录执行 `.\gradlew.bat build`（Windows）或 `./gradlew build`（Linux / macOS）。构建会运行单元测试，成品为 `build/libs/ultimate_factory_terminal-mc1.21-1.0.0.jar`。

本项目采用 [MIT 许可证](LICENSE)。感谢 TeamDman 和 [Super Factory Manager](https://github.com/TeamDman/SuperFactoryManager) 的贡献者。
