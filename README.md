# Stack Priority

这是一个 Minecraft 1.21.1 NeoForge 模组，使用 NeoForge 21.1.233 与 Java 21。

模组接管 Tom's Storage 终端统一的玩家物品放入入口，并按以下顺序选择目标槽位：

1. 已有同类堆叠；
2. 槽位最大堆叠数量；
3. 当前堆叠数量；
4. 剩余空间；
5. 原始槽位顺序。

支持终端内经过 `pushStack` 的玩家放入路径，包括玩家快捷转移、终端批量快捷放入和手持物品放入。

模组依赖 Tom's Storage 1.21-2.4.2 或兼容的 2.4.x 版本。

```powershell
$env:JAVA_HOME = 'C:\Users\30819\.jdks\ms-21.0.11'
.\gradlew.bat build
.\gradlew.bat runClient
```
