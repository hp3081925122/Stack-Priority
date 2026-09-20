# Stack Priority

这是一个 Minecraft 26.1.2 NeoForge 模组，使用 NeoForge 26.1.2.95；Gradle 由 Java 21 启动，项目编译和客户端运行使用 Java 25 工具链。

模组接管 Tom's Storage 终端统一的玩家物品放入入口，并按以下顺序选择目标槽位：

1. 已有同类堆叠；
2. 槽位最大堆叠数量；
3. 当前堆叠数量；
4. 剩余空间；
5. 原始槽位顺序。

支持终端内经过 `pushStack` 的玩家放入路径，包括玩家快捷转移、终端批量快捷放入和手持物品放入。

模组依赖 Tom's Storage 26.1.2 NeoForge 2.10.2 构件。

开发运行时还加载 Sophisticated Storage、Sophisticated Backpacks 和 Lootr，用于测试不同库存的堆叠容量；这些测试依赖不会打包进正式 JAR。

```powershell
$env:JAVA_HOME = 'C:\Users\30819\.jdks\ms-21.0.11'
.\gradlew.bat build
.\gradlew.bat runClient
```
