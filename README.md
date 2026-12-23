# 车辆 AI Agent

原生 Android 车机应用。对话和车况工作流共用车控命令队列。`demo` 构建用于 Android 上的模拟车况和舒适性车控验证。

## 构建和检查

使用 JDK 17、Android SDK 35 和项目自带的 Gradle Wrapper。通过 `ANDROID_HOME` 或本地 `local.properties` 指定 SDK。

```sh
./gradlew checkAll :app:assembleDemoDebug
```

调试 APK 位于 `app/build/outputs/apk/demo/debug/`。项目开发规则和检查命令见 [AGENTS.md](AGENTS.md)。

## 工程结构

| 层 | 目录 | 职责 |
|---|---|---|
| ① | `app` | Android 入口、后台生命周期和依赖装配 |
| ② | `ui` | 对话、模型设置、工作流和模拟车况界面 |
| ③ | `protocol` | 模型协议、Skill 文件及工作流定义的编解码 |
| ④ | `application` | 应用用例和运行生命周期 |
| ⑤ | `runtime` | 对话、上下文、Skill、工作流与共享车控队列 |
| ⑥ | `ports` | UI 入口、外部能力和持久化契约 |
| ⑦ | `adapter` | Android ASR、云端模型、文件、存储与模拟车辆 |
| ⑧ | `domain` | 领域类型和纯业务规则 |
