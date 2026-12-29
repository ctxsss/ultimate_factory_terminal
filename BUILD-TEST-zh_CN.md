# Ultimate Factory Terminal 1.0.0 · 1.20.1 NeoForge 移植版

## 安装

在独立的 Minecraft Java 1.20.1 实例上使用 Java 17，安装 [NeoForge 47.1.106](https://maven.neoforged.net/releases/net/neoforged/forge/1.20.1-47.1.106/)。将本次交付的模组 JAR 和 [Super Factory Manager 4.34.0 的 MC1.20.1 版](https://modrinth.com/mod/super-factory-manager/version/qekx2X3I) 一起放进 `mods/`。联机时两端都装。请备份现有世界，不要用 1.20.1 直接载入 1.21.1 存档。

右击手持的程序磁盘，或打开工厂管理器并选择编辑。默认进入积木画布。点“文本”切回 SFM，点“图形化编辑”返回画布。切换不会自动保存。高频定时默认下限为 1 tick，可在世界的 `serverconfig/ultimate_factory_terminal-server.toml` 中调节。

## 构建

解压源码，进入有 `gradlew` 的目录。安装 64 位 JDK 17，设置 JAVA_HOME。Windows 下运行 `.\gradlew.bat clean build`，Linux 和 macOS 下运行 `./gradlew clean build`。若解压工具丢失执行权限，先执行 `chmod +x gradlew`。成品在 `build/libs/`，测试报告在 `build/reports/tests/test/index.html`。

首次构建需要联网访问 Gradle、Mojang、NeoForged、Modrinth 和 Maven Central。构建使用 Gradle 9.2.1 和官方安装包，在项目内的 `.gradle/` 建立隔离的依赖缓存。该版本的 NeoForge 沿用 `net.neoforged:forge:1.20.1-47.1.106`、`net.minecraftforge` 包名及 `forge` 模组 ID。MapGame.java 用安装包内的映射工具转换开发类路径和成品。SFM 及游戏本体均未打入成品。不要安装 `build/dev/` 下的中间文件。

## 验证与边界

- 云端 Linux x86-64，Corretto 17，NeoForge 47.1.106，SFM 4.34.0，Minecraft 1.20.1。已用空项目缓存重建。82 项 JUnit 测试全部通过，覆盖 SFML 解析、无损往返、嵌套编辑、积木布局、自动补全、文件读写、服务器间隔策略等。
- 已在虚拟显示器上运行真实游戏客户端。借助独立的临时测试模组进入新建的单人超平坦世界，验证所有 6 个 Mixin 加载、SFM 编译 1 tick 程序、手持磁盘和管理器入口、原生 V1/V2 与积木互切、V2 回调保留原文。测试辅助模组不随成品分发。
- 在单人世界里分别修改了手持磁盘和已放置管理器中的脚本，将输出标签从 `furnace` 改为 `output_chest`。点击积木界面的保存后，从内置服务端读回了两处改动。管理器状态为 `RUNNING`。没有搭建完整的物料运输网络进行吞吐测试。
- 独立服务端启动识别了两个模组，停在 EULA 提示。未代为接受协议，未验证独立服务器完整启动、多用户联机、长期负载、其他模组组合或各操作系统的原生文件选择器。
- 离线测试时出现 Mojang 认证服务不可达，以及 SFM 自带的 `sfm:blocks/buffer` 战利品表引用未注册的 `sfm:buffer` 的日志。单人世界仍能加载。未改动第三方依赖或其资源。

## 文件核对

发行版 `ultimate_factory_terminal-1.0.0+mc1.20.1-neoforge.jar`，共 219333 字节。SHA-256 为 `ceb9a33de66c7c00f44702adc8db67ed2cc5f769d0f2f6790d75a4af0ad1dbe8`。从源码执行 `clean build` 时，`verifyRelease` 还会检查 Java 17 字节码、界面方法映射、语言键、Mixin 清单和版本声明。源码包内的 `docs/verification.txt` 收录测试摘要。
