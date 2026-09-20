# Stack Priority CurseForge 交接文档

更新时间：2026-09-20

## 目标

为 `Stack Priority` 创建新的 CurseForge Minecraft Mod 项目，并上传当前 1.20.1 Forge 正式 JAR。

用户已明确授权：创建项目时无需再次确认，创建后继续上传文件。

## 本地项目

- 项目目录：`E:\模组\发cf的模组\Stack Priority\Stack Priority-1.20.1-Forge`
- Minecraft：`1.20.1`
- 加载器：`Forge 47.4.23`
- Java：`17`
- 模组名称：`Stack Priority`
- Mod ID：`stack_priority`
- 当前模组版本：`1.0.0`
- 必需依赖：Tom's Simple Storage Mod，CurseForge 项目 ID `378609`，文件 ID `6418133`，版本 `1.7.1`

## 已完成内容

- 已实现终端放入物品的优先级逻辑：
  1. 优先已有同类堆叠；
  2. 再优先当前位置堆叠上限更大的槽位；
  3. 再按当前堆叠数量、剩余空间和原始槽位顺序处理。
- 已修正扩展存储槽位容量被原版物品堆叠上限错误截断的问题。
- Mixin 目标为 Tom's Storage 的 `StorageTerminalBlockEntity`。
- 已保留低噪声英文 DEBUG 日志，用于确认扩展堆叠上限槽位被识别；没有删除指令调试所需内容。
- 已加入 Sophisticated Storage、Sophisticated Core、Functional Storage、Titanium 作为本地测试运行依赖；它们不是模组发布时的必需依赖，不应写入 CurseForge 文件关系。
- `runClient` 已成功启动，Forge、Stack Priority 和 Tom's Storage Mixin 均加载成功；尚未完成实际游戏内插入操作的人工回归验证。
- `build` 已成功完成，JAR 已检查包含 `mods.toml`、`icon.png`、Mixin 配置和核心 class。

## 正式发布文件

- 正式 JAR：`E:\模组\发cf的模组\Stack Priority\Stack Priority-1.20.1-Forge\build\libs\stack_priority-1.0.0.jar`
- 文件大小：`1,546,883 bytes`
- SHA-256：`6AEFB0BFBAE63C1E73A1CC2BC2E2BEDE901EA599A991ED62C53BBF4059336EA7`
- 图标源文件：`E:\模组\发cf的模组\Stack Priority\Stack Priority-1.20.1-Forge\src\main\resources\icon.png`
- 图标要求：Tom's Simple Storage 风格图标，上方保留存储场景，下方为 `Stack Priority` 文字；该图标已经打入正式 JAR。
- 不要上传 `sources` JAR、旧 JAR 或 `build` 目录中的其他临时文件。

## CurseForge 创建信息

### 基本字段

- Project name：`Stack Priority`
- Summary（必须为英文）：

  `Improves item insertion priority in Tom's Storage terminals by preferring existing stacks and larger stack capacities.`

- 分类建议：`Storage`
- Minecraft：`1.20.1`
- Mod loader：`Forge`
- Java：`17`
- 环境：按项目实际页面选择 `Client` 和 `Server`；当前 `mods.toml` 为双端可用，最终提交前仍需核对页面标签。
- 评论：保持允许评论。

### 项目描述

项目描述需要同时包含中文和英文，但不要在正文中写 Minecraft、Forge 或 Java 版本信息；版本和加载器只放在 CurseForge 项目/文件标签中。

English:

`Stack Priority is a Tom's Storage companion mod that improves how items are inserted into storage terminals. When items are inserted through a terminal, it prefers existing matching stacks, then slots with larger per-slot stack capacities, followed by the remaining capacity and original slot order. The storage handler's own filtering rules are preserved.`

中文：

`Stack Priority 是 Tom's Storage 的终端放入优先级优化附属模组。物品通过终端放入时，会优先选择已有同类堆叠，再选择当前位置堆叠上限更大的槽位，随后按照剩余空间和原始槽位顺序处理，同时保留存储处理器自身的过滤规则。`

### 许可证注意事项

当前项目中的 `LICENSE.txt` 仍是 Forge 模板许可证文本。不要在没有核对项目授权意图的情况下擅自选择 MIT、LGPL 或其他许可证；创建页面的 License 步骤需要根据项目实际授权决定。

## 文件上传信息

### 文件字段

- Display name：`1.20.1-forge-1.0.0`
- Release type：`Release`
- Minecraft：精确选择 `1.20.1`
- Loader：精确选择 `Forge`
- Java：精确选择 `Java 17`
- Environment：按页面实际标签选择 `Client`、`Server`
- 审核通过后自动发布：开启，除非用户另行要求

### Changelog

English:

`Initial release. Adds priority-based item insertion for Tom's Storage terminals, including compatibility with storage handlers that expose expanded per-slot stack limits.`

中文：

`首次发布。为 Tom's Storage 终端增加按优先级放入物品的逻辑，并兼容能够暴露扩展单槽堆叠上限的存储处理器。`

### 文件关系

上传 metadata 需要将 Tom's Storage 作为必需依赖，使用已核对的项目关系：

```json
{
  "relations": {
    "projects": [
      {
        "slug": "toms-storage",
        "projectID": "378609",
        "type": "requiredDependency"
      }
    ]
  }
}
```

## 交接后的操作顺序

1. 在 CurseForge 作者后台确认当前仍处于 `https://authors.curseforge.com/#/projects/create/general`，并确认没有已经创建成功的同名项目。
2. 填写项目名、英文 Summary、图标和项目描述，进入 License 页面后按实际授权选择许可证。
3. 提交创建项目，记录返回的项目页 URL、数字 Project ID 和 slug；不要凭名称猜 ID。
4. 创建成功后再进入该项目的文件页，或使用官方 Upload API 上传正式 JAR。
5. 上传前确认 `build/libs` 中使用的是上面记录的唯一正式 JAR，并先检查项目文件列表，避免重复上传。
6. 上传 metadata 使用上面的显示名称、Release、1.20.1、Forge、Java 17、实际环境标签、双语更新说明和 Tom's Storage 必需依赖。
7. 上传成功后记录 CurseForge 返回的文件 ID、文件页 URL 和状态。`Processing`、`Baking`、`Under Review` 都只是处理中，不代表审核通过，也不要重复上传。

## 当前阻塞记录

- CurseForge 页面在当前对话中已经由用户打开到创建页面。
- `cua_repl` 多次返回 `nodeRepl.fetch request failed`，重试和重置后仍无法读取页面。
- `@oai/sky` 能发现 Microsoft Edge 窗口，但窗口激活后无法安全确认当前浏览器 URL，工具在任何创建/上传提交前停止。
- 因此目前没有已确认的 CurseForge Project ID，也没有发生创建项目或上传文件的外部副作用。
- 下一次对话应先读取本文件，再从作者后台当前页面开始；如果浏览器控制接口仍不可用，可以让用户手动完成项目创建，之后只使用已配置的官方 API Token 和本文件中的正式 JAR 上传。

## 凭据安全

- API Token 已配置在环境变量 `CURSEFORGE_API_TOKEN` 中。
- 不要把 Token 写入本文件、命令行输出、日志、截图、Git 或对话回复。
- 上传接口需要已有数字 Project ID；官方上传接口不能代替新建项目。
