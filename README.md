# Player Highlighter

[![build](https://github.com/XYun553/player-highlighter/actions/workflows/build.yml/badge.svg)](https://github.com/XYun553/player-highlighter/actions/workflows/build.yml)

Minecraft **26.3** 的纯客户端玩家高亮模组：给每个玩家分配独立颜色的发光轮廓，配合可缩放的 HUD 颜色图例、隔墙可见的引导连线，以及完整的游戏内可视化设置界面。

无需在服务端安装，多人服务器、单机、局域网世界均可直接使用。

---

## 特性

### 三档高亮模式

| 模式 | 说明 |
|---|---|
| **指定单人** | 只高亮一个指定玩家，使用固定的自定义颜色；支持从在线玩家头像列表中点选 |
| **指定多人** | 手动勾选若干玩家，每人从调色板中分到一种颜色 |
| **区块内全员** | 自动高亮当前已加载区块内的所有其他玩家 |

轮廓复用的是**原版发光管线**（`EntityRenderState#outlineColor`），因此天然具备原版发光的全部特性：隔墙可见、有描边宽度、与光影/渲染管线兼容，且不涉及任何原始 OpenGL 调用。

### HUD 颜色图例

- 半透明底卡 + 描边，逐行显示 `[色块] 玩家名 [距离]`
- 缩放 `0.5x ~ 2.0x`，四角锚点可选（左上 / 右上 / 左下 / 右下），支持边距偏移
- 排序方式可切换：**按距离**（由近到远，默认）或**按首字母**（A-Z），同距离/同名时顺序稳定不抖动
- 自动避让屏幕边界：任意分辨率、任意 GUI 缩放、`2.0x` 缩放都不会被裁切
- 显示门槛：只要命中 **≥ 1 名**高亮目标就渲染，三种模式一致（单人模式同样显示色块、玩家名与实时距离）；命中 0 人时自动隐藏

### 碰撞中心引导连线（Tracer）

- 从本地玩家碰撞箱中心，连到每个高亮玩家的碰撞箱中心，颜色与图例色块一致，80% 不透明
- 自定义渲染管线，深度测试恒通过，**隔墙可见**
- 使用 `partialTick` 做位置插值，角色移动时线条平滑无 20 TPS 抖动
- 第一人称下起点改到准星正下方前方 1 格处，平视即可看到，目标在背后时也能看出转向

### 游戏内设置界面

- 默认按 `H` 打开（可在按键设置中改键）
- 游标式自适应布局：窄屏自动收窄控件、矮屏自动压缩行距，185 高度以上不重叠
- 深色半透明底板，雪地等亮背景下文字依然清晰
- 在线玩家头像选择页：皮肤头像（含帽子层）、按名字实时搜索、滚轮滚动
- 所有改动实时生效，「保存并关闭」与 `ESC` 都会写入配置文件

### 一键开关热键

- 设置界面底部左侧按钮：点击后按下任意组合（如 `Alt+H`）即完成绑定，`Esc` 取消、`Del` 或右键清空
- 只在游戏内、无界面时生效，且修饰键**精确匹配**——绑 `H` 时按 `Ctrl+H` 不会误触，反之亦然
- 触发后在 ActionBar 显示「玩家高亮：已开启 / 已关闭」，配置立即落盘
- 轮廓、HUD 面板、引导连线与 EntityCulling 白名单读取同一份开关，**当帧同步生效**

### 可选：Mod Menu 集成

安装 [Mod Menu](https://modrinth.com/mod/modmenu) 后，模组列表里本模组的配置按钮会直接打开设置界面。未安装时完全不受影响（软依赖，不打包进 jar）。

---

## 环境要求

| 项目 | 版本 |
|---|---|
| Minecraft | 26.3 |
| Fabric Loader | >= 0.19.0 |
| Fabric API | 0.169.0+26.3 或更高 |
| Java | 25（运行与构建） |
| Mod Menu | 可选，21.0.2 |

---

## 安装

1. 安装 Fabric Loader（>= 0.19.0）
2. 将 [Releases](https://github.com/XYun553/player-highlighter/releases) 页面下载的 jar 与 [Fabric API](https://modrinth.com/mod/fabric-api) 一起放入 `.minecraft/mods/`
3. 可选：放入 [Mod Menu](https://modrinth.com/mod/modmenu) 以获得配置入口

本模组为**纯客户端**模组，服务端无需安装，也不会向服务端发送任何额外数据包。

---

## 使用

- 游戏内按 `H` 打开设置界面
- 或：主菜单 / 暂停菜单 → `Mods` → `Player Highlighter` → 齿轮图标（需 Mod Menu）
- 一键开关：在设置界面底部左侧绑定组合键后，游戏内按该组合即可开关总开关（默认未绑定）
- 配置文件：`.minecraft/config/player-highlighter.json`，缺失字段会自动使用默认值，损坏时自动备份为 `.corrupt` 并回退默认配置

### 快速上手

1. 按 `H` → 把「模式」切到 **区块内全员**，视野内的其他玩家会立刻被高亮
2. 想要固定颜色：切到 **指定单人** → 点「填入在线玩家」选择目标 → 点下方的预设色块或直接输入 `#RRGGBB`
3. 想开连线：在「区块范围与面板」分区里把「连线引导」切到 `开`

---

## 配置项

配置文件位于 `config/player-highlighter.json`，全部字段均可在设置界面中调整。

| 字段 | 类型 | 默认值 | 说明 |
|---|---|---|---|
| `enabled` | boolean | `true` | 总开关 |
| `mode` | string | `ALL_LOADED` | `SINGLE` / `MULTI_SELECTED` / `ALL_LOADED` |
| `singleTargetName` | string | `""` | 单人模式的目标玩家名（忽略大小写） |
| `singleTargetColor` | string | `"#00E5FF"` | 单人模式的固定轮廓色，`#RRGGBB` |
| `selectedPlayers` | array | `[]` | 多人模式勾选的玩家名列表 |
| `useCustomChunkRadius` | boolean | `false` | 是否启用自定义区块半径 |
| `customChunkRadius` | int | `8` | 自定义半径，范围 1–32（区块） |
| `panelEnabled` | boolean | `true` | HUD 图例开关 |
| `panelScale` | float | `1.0` | 面板缩放，范围 0.5–2.0 |
| `panelCorner` | string | `TOP_RIGHT` | `TOP_LEFT` / `TOP_RIGHT` / `BOTTOM_LEFT` / `BOTTOM_RIGHT` |
| `panelOffsetX` | int | `8` | 面板水平边距，范围 0–512 |
| `panelOffsetY` | int | `8` | 面板垂直边距，范围 0–512 |
| `showDistanceInPanel` | boolean | `true` | 图例中是否显示与目标的距离 |
| `tracerEnabled` | boolean | `false` | 引导连线开关 |
| `panelSortOrder` | string | `DISTANCE` | 图例排序：`DISTANCE`（按距离）/ `ALPHABETICAL`（按首字母） |
| `toggleHotkey` | object | 未绑定 | 一键开关组合键：`{ keyCode, ctrl, alt, shift }`，`keyCode = -1` 表示未绑定 |

> 扫描范围始终限定在**客户端已加载的区块**内，绝不会获取服务端有但客户端没加载的实体信息。

---

## 从源码构建

需要 JDK 25。

```bash
git clone https://github.com/XYun553/player-highlighter.git
cd player-highlighter
./gradlew build          # Windows: gradlew.bat build
```

产物：`build/libs/player-highlighter-<version>.jar`

> 本项目使用 Minecraft 26.3 官方去混淆的 Mojang 命名，因此 `build.gradle` 中**没有** `mappings` 配置块，构建产物也无需 remap。

本地调试：`./gradlew runClient`，运行目录为 `run/`。

---

## 兼容性

- **Xaero's Minimap / World Map**：已隔离。发光与配色覆写严格限定在主世界实体批量提取阶段（`LevelExtractor#extractVisibleEntities`），第三方模组离屏烘培玩家头像、GUI 实体预览、刷怪笼展示实体一律走原版逻辑，不会被染成纯色方块。隔离基于原版渲染时机，不含任何对 Xaero 的依赖。
- **Sodium / Iris**：隔离不替换任何渲染路径，仅对「是否覆写原版描边色」做时机关闭，不干扰光影与区块渲染。
- **EntityCulling**：自动兼容。模组会通过 EntityCulling 官方的动态实体白名单 API（`addDynamicEntityWhitelist`）注册「当前被高亮的玩家」，使其不会被遮挡剔除吃掉——不需要手动把 `minecraft:player` 写进 `entityculling.json`。豁免范围仅限高亮目标，其他实体照常剔除；未安装时完全不加载相关代码。
- **Mod Menu**：纯可选软依赖。未安装时模组完全不受影响，可用快捷键 `H` 打开设置。

---

## 已知限制

- **无法高亮自己**。单人存档里目标列表为空属于预期行为，需要至少两名玩家才能看到效果（多人服务器或局域网世界）。
- **面板在极小 GUI 下会自动缩小**。当面板物理上装不下时（极小 GUI + 超长玩家名），生效缩放会低于设定的 0.5 下限——这是「绝不裁切」的取舍。
- **设置界面需要至少约 185 逻辑像素高度**。原版只在「自动」GUI 缩放时保证 ≥ 320×240，手动强开 4x 配小窗口这种极端配置下，最后一行会与底部按钮重叠。
- 本模组只影响**客户端本地渲染**，不会让其他玩家看到你的高亮效果。

---

## English Summary

A client-side Minecraft **26.3** Fabric mod that highlights players with per-player colored glowing outlines, adding a scalable HUD color legend, through-wall tracer lines, a fully in-game settings screen, and a recordable one-key toggle hotkey. Requires Fabric Loader >= 0.19.0 and Fabric API. No server-side installation needed. Mod Menu support is optional (soft dependency, not bundled).

---

## 许可证

[CC0-1.0](LICENSE)
