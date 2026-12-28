# Ultimate Factory Terminal

Minecraft 1.21.1 · NeoForge 21.1.269 · Java 21 · [Super Factory Manager 4.34.0](https://modrinth.com/mod/super-factory-manager/version/HWz24fIm)

当前为 Phase 2。纯 Java 引擎负责 SFML 解析、积木参数修改、原文回写和新程序生成。详见 [API 与无损往返约定](docs/phase-2.md)。尚未接入游戏界面、磁盘保存或本地文件选择器。客户端入口记录一次启动日志，未注册方块、物品、网络包、服务端事件或实际 Mixin。

SFM 由开发环境单独加载，发布 JAR 不内嵌 SFM。联机时服务器仍需安装 SFM 本体，无需安装这个附属模组。

## 验证

在项目根目录使用 JDK 21。PowerShell 下若默认 Java 版本过低，先将本次会话的 `$env:JAVA_HOME` 指向本机 JDK 21。

```powershell
.\gradlew.bat --version
.\gradlew.bat test
.\gradlew.bat clean build
.\gradlew.bat dependencyInsight --configuration runtimeClasspath --dependency aecUorJQ
.\gradlew.bat runClient
```

- Wrapper 应报告 Gradle 9.2.1 和 JVM 21。构建产物为 `build/libs/ultimate_factory_terminal-1.0.0.jar`。
- JUnit 5 无需启动客户端。测试报告位于 `build/reports/tests/test/index.html`。官方模板从固定版本的 SFM 依赖直接读取。
- 依赖报告应包含 `maven.modrinth:aecUorJQ:HWz24fIm`。项目 ID 和版本 ID 共同锁定 1.21.1 NeoForge 构件。
- 在 Mods 列表确认 SFM 与 Ultimate Factory Terminal 均已加载。在 `run/logs/latest.log` 查找 `Ultimate Factory Terminal client initialized`。此阶段原生编辑器外观不变。
- 如果改用其他 SFM 4.x 版本，先核对同版本源码和发行 JAR，再同步调整 `gradle.properties` 的 `sfm_version` 与 `sfm_version_id`。当前只声明已对齐的版本。

## 工程结构

```text
ultimate_factory_terminal/
├── build.gradle
├── settings.gradle
├── gradle.properties
├── gradle/wrapper/
├── gradlew, gradlew.bat
├── docs/
│   ├── sfm-source-map.md
│   ├── phase-2.md
│   └── phase-1.svg
└── src/
    ├── main/
    │   ├── java/com/ctxsss/ultimate_factory_terminal/
    │   │   ├── UltimateFactoryTerminal.java
    │   │   └── sfml/
    │   │       ├── Block.java
    │   │       ├── RawCodeBlock.java
    │   │       ├── Sfml.java
    │   │       ├── SfmlDocument.java
    │   │       ├── SfmlReader.java
    │   │       ├── SfmlValues.java
    │   │       └── SfmlWriter.java
    │   ├── resources/ultimate_factory_terminal.mixins.json
    │   └── templates/META-INF/neoforge.mods.toml
    └── test/
        ├── java/com/ctxsss/ultimate_factory_terminal/sfml/
        │   ├── SfmlEditingTest.java
        │   └── SfmlRoundTripTest.java
        └── resources/sfml/
            ├── factory.sfm
            └── handwritten.sfml
```

[Phase 1 源码路径、候选注入点与数据保真边界](docs/sfm-source-map.md) · [查看原始 SVG 对接计划](docs/phase-1.svg)

![原生编辑器与积木视图的对接计划](docs/phase-1.svg)

开发环境使用 Mojang 映射，请参阅[映射许可说明](https://github.com/NeoForged/NeoForm/blob/main/Mojang.md)。
