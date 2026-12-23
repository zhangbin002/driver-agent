# Driver Agent 开发规则

先完成分层与结构门禁，再写业务代码。使用 JDK 17 和仓库的 Gradle 8.9 Wrapper。

## 模块归属与依赖

下表列出允许的直接项目依赖。编译和运行时依赖均受相同约束，传递依赖必须符合表中允许路径的可达范围。测试代码使用相同的模块边界。

| 模块 | 职责 | 允许依赖 |
| --- | --- | --- |
| `:app` | 启动、Android 生命周期、配置和唯一依赖组装入口 | 其余所有批准模块 |
| `:ui` | 交互、界面状态和用户事件 | `:ports`、`:domain` |
| `:protocol` | 外部消息和文档编解码 | `:domain` |
| `:application` | 用例编排和入口契约实现 | `:runtime`、`:ports`、`:domain` |
| `:runtime` | 对话与工作流运行、上下文管理、车控命令执行 | `:ports`、`:domain` |
| `:ports` | 用例入口、外部能力和持久化契约 | `:domain` |
| `:domain` | 领域对象与纯业务规则 | 无 |
| `:adapter:asr`、`:adapter:cloud`、`:adapter:files`、`:adapter:storage`、`:adapter:vehicle-sim` | 分别接入语音识别、云端、文件、存储和模拟车辆 | `:ports`、`:protocol`、`:domain` |

各模块的代码位于 `io.github.zhangbin002.driveragent.<module>` 或其子包。适配器使用 `.adapter.asr`、`.adapter.cloud`、`.adapter.files`、`.adapter.storage`、`.adapter.vehiclesim`。跨模块引用使用对应包的 import，并在 Gradle 声明直接依赖。启停和依赖注入放在 `:app`。编排通过契约调用外部能力，适配器通过契约提供具体实现。新增逻辑归属不清时，先解决职责或接口归属。

正面范例见 `ports/src/main/kotlin/io/github/zhangbin002/driveragent/ports/vehicle/VehicleCommandGateway.kt`。该契约只引用领域命令和回执类型，具体车辆接入由适配器实现。

## Kotlin 函数结构

| 指标 | 上限 |
| --- | ---: |
| 圈复杂度 | 10 |
| 分支 | 12 |
| 参数 | 6 |
| 语句 | 50 |
| 显式 `return` | 6 |
| 物理行数（触发结构评审） | 80 |

Kotlin PSI 门禁的圈复杂度从 1 起算，计入条件、循环、`catch`、非 `else` 的 `when` 条件、`&&`、`||`、`?:` 和 `?.`。分支计入 `if`、最终 `else`、`when` 条目、循环和 `catch`。语句计入各代码块的直接语句、无花括号的分支或循环体、表达式函数体。检查显式 `return`，包括带标签的 `return`。局部函数独立计数。Lambda 自身接受检查，其内容也计入所在函数，以覆盖内联 DSL 和回调中承载的逻辑。

超过 80 行触发评审。继续追加业务分支前，先提取独立职责。函数只完成一个主要动作，需要用“并”或“和”描述的函数应评估拆分。根据职责、依赖和可测试性拆分。

白名单只用于有记录的存量债务，当前无白名单。新增条目需人工确认并记录位置、规则、原因和偿还计划，重构修复后随即删除对应条目。

## 开发与验证

1. **设计。** 先查可复用能力。非平凡改动说明归属、接口、调用方向、对外行为保持项和验证计划。改动超过两个文件或新增跨模块调用时，先给出涉及模块和接口签名。
2. **实现并测试。** 按模块职责实现，执行相关单元、契约或端到端测试。
3. **结构重构。** 单独做行为保持的重构。保留提示词文本、外部协议字段与时序、响应时序以及排障日志关键字与格式。
4. **独立评审。** 使用独立上下文检查模块归属、反向依赖、职责混杂、重复实现、接口提炼和白名单变化。问题附文件与行号、规则和修改建议。
5. **运行门禁。** `./gradlew checkAll` 运行架构检查、Kotlin 结构检查、Detekt、Android Lint 和本地测试。`./gradlew checkGovernance` 可单独运行架构与 Kotlin PSI 检查以及治理自测。`./gradlew governanceSelfTest` 单独运行正负样例。依赖真实模型、车辆或设备的集成测试单独执行。

架构门禁检查 Gradle 项目声明、所选编译和运行时图，以及各模块 `src/` 下的 Kotlin 与 Java 文件。结构门禁检查同一范围内的 Kotlin 源码，依赖首次缓存后可通过 Gradle `--offline` 运行。Detekt 使用 `config/detekt/detekt.yml`。
