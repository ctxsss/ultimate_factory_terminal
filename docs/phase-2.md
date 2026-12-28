# Phase 2 · SFML 双向转换

包名为 `com.ctxsss.ultimate_factory_terminal.sfml`。仅依赖 Java 21、SFM 4.34.0 JAR 中的 `ca.teamdman.langs` 生成类和 ANTLR Runtime 4.13.1。不会启动 Minecraft，也不访问游戏注册表。

## 保留手写代码

```java
import com.ctxsss.ultimate_factory_terminal.sfml.*;
import static com.ctxsss.ultimate_factory_terminal.sfml.Block.*;

// 以下代码放在方法内
String text = "every 20 ticks do\r\n  output to a -- 保留\r\nend";
SfmlDocument before = Sfml.parse(text);
Trigger trigger = (Trigger) before.blocks().getFirst();
Transfer output = (Transfer) trigger.body().getFirst();
SfmlDocument after = before.replace(output, new Transfer(Direction.OUTPUT, new Access("buffer")));
String current = after.render();
// every 20 ticks do\r\n  OUTPUT TO buffer -- 保留\r\nend
```

- 原生编辑器每次提供最新文本，调用 `Sfml.parse(text)` 获取不可变快照。`render()` 逐段回放原始区间。没有编辑时保持大小写、缩进、BOM、混合换行、注释和末尾空行。
- `span(block)` 返回 Java UTF-16 左闭右开区间。结构块的 `headerEnd` 指向 `DO` 或 `THEN` 之后。位置按当前快照的对象身份查找，允许相同内容的语句独立编辑。
- `replace` 支持替换叶节点和修改容器头部。保留原始分支及其内容，按需补充分隔空格，重新解析校验后返回新快照。后续编辑需要从新快照重新选取节点。若替换会吞并其他语句、改写原文块或删除子树，将抛出 `IllegalArgumentException`，旧快照仍可使用。
- 遇到错误，读取 `diagnostics()`，保留完整草稿，交由原生编辑器修正。行号从 1 开始，列从 0 开始并按 Unicode 码点计数，文件开头的 BOM 不计入列号。定位 Java 字符串请使用 `offset()`，其中已包含 BOM 及代理对占用的 UTF-16 长度。

## 新建程序

```java
import java.util.List;
import com.ctxsss.ultimate_factory_terminal.sfml.*;
import static com.ctxsss.ultimate_factory_terminal.sfml.Block.*;

// 以下代码放在方法内
String generated = Sfml.generate(List.of(
    new Name("分拣"),
    new Trigger(new Timer(20, Unit.TICKS), List.of(
        new Transfer(Direction.INPUT, new Access("source")),
        new Transfer(Direction.OUTPUT, new Access("dest"))
    ))
));
```

`Sfml.generate` 用大写关键字、四空格缩进和 LF 生成独立 IR 的文本，并验证解析后的 IR 与输入相同。它会统一排版，手写稿请始终通过原快照的 `render()` 回写。标签和程序名用解码后的字符串，资源模式用 SFML 词法形式，保留引号、通配符和类型前缀。数量、保留量、标签分发、面选择中的 `EACH` 分开建模。

## 语法范围和原文块

| 内容 | 表示 |
| --- | --- |
| NAME、普通定时和红石脉冲 | `Name`、`Trigger`、`Timer`、`Pulse` |
| INPUT、OUTPUT、RETAIN、OR、EXCEPT、简单 WITH / WITHOUT TAG | `Transfer`、`Limit`、`Quantity`、`Filter`、`Tag` |
| 多标签、轮询、面、槽位、EMPTY SLOTS IN | `Access`、`Rotation`、`Side`、`Slots` 及 `emptySlotsOnly` |
| 单一 HAS 条件、可选 ELSE、嵌套、FORGET | `Conditional`、`Has`、`Forget` |
| 行尾或独立注释、开头的 BOM | `RawCodeBlock`，原因为 `COMMENT` 或 `BOM` |
| 带偏移或全局定时、复合布尔条件、ELSE IF、复杂 Tag 条件、超出数值范围 | 整条语句或完整控制块保存为 `UNSUPPORTED` |
| 语句参数之间或控制块头部的注释 | 连同所在完整语句或控制块一起保存，防止注释脱离操作数 |
| 词法或语法错误、过深递归 | 整份草稿保存为 `INVALID_SOURCE`，拒绝从纠错后的语法树回写 |

`isSyntaxValid()` 只表示语法解析成功。运行时的物品存在性、资源类型配置、磁盘长度限制和服务器规则仍需在游戏侧校验。尚未修改 SFM 原生保存时的换行处理。

## 运行测试

在 JDK 21 环境执行 `.\gradlew.bat test --rerun-tasks`。测试读取手写的 `.sfm` 和 `.sfml` 夹具、SFM 发行包中的 18 份模板，检查逐字往返、独立生成、嵌套原文块、参数修改、部分输入与错误诊断。官方 `resource_types.sfml` 依赖运行时占位符，分别验证原稿和模拟展开后的脚本。
