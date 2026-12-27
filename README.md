# 云岛语音 · IslandVoice

**1.3.0** · Minecraft Java 26.2 · Paper · Fabric · Java 25

在现有游戏连接中传输语音，根据大厅、比赛和队伍状态分配收听范围。

[下载本版](https://github.com/liujiarui1112/IslandVoice/releases/tag/v1.3.0) · [全部版本](https://github.com/liujiarui1112/IslandVoice/releases) · [更新记录](CHANGELOG.md) · [SHA-256](SHA256SUMS.txt)

## 本版内容

增加起床战争无床阵亡者的收听范围判断，按队伍和对局隔离语音。

| 文件 | 用途 |
| --- | --- |
| [IslandVoice-1.3.0-paper-26.2.jar](https://github.com/liujiarui1112/IslandVoice/releases/download/v1.3.0/IslandVoice-1.3.0-paper-26.2.jar) | 服务端插件 |
| [IslandVoice-1.3.0-fabric-26.2.jar](https://github.com/liujiarui1112/IslandVoice/releases/download/v1.3.0/IslandVoice-1.3.0-fabric-26.2.jar) | Fabric 客户端 |

## 快速开始

将 `paper` 版放入服务器的 `plugins/`。玩家将 `fabric` 版放入对应实例的 `mods/`，并安装 Fabric API。

服务端安装 Paper 版，玩家安装对应客户端。按 `V` 打开设置，`M` 开关麦克风，默认按住 `G` 发言。

## 进服前检查

1. 服务端与客户端优先使用同一版本。代理需要允许 `islandvoice:voice_v1` 双向通信。
2. 用耳机完成本地试麦，确认输入设备和按键。服务端执行 `/iv check` 查看小游戏接入情况。
3. 发言前查看当前频道。大厅公共语音可能跨世界，同一台服内的其他玩家也能听到。管理员应提前向玩家说明语音范围。

## 安装

服务端和客户端各有一个文件。两端要用同一批版本。起床战争不依赖语音，两款小游戏也不需要同时安装。

| 使用者 | 放置位置 | 文件 |
| --- | --- | --- |
| 服主 | Paper 26.2 的 `plugins/` | `IslandVoice-1.3.0-paper-26.2.jar` |
| 需要语音的玩家 | Fabric 26.2 实例的 `mods/` | `IslandVoice-1.3.0-fabric-26.2.jar` 和适配 26.2 的 Fabric API |

服主正常重启后，控制台输入 `iv check`。已安装的小游戏应显示「已接入」，没有安装的游戏会显示「未启用」。本次使用 Java 25、Paper 26.2 build 133、Fabric Loader 0.19.5 及 Fabric API 0.161.0+26.2。玩家未安装时仍可进服和参赛。整合包可把客户端模组与相符的 Fabric API 放在一起分发。同一实例只留一份 Fabric API。

## 自动频道

- 在同一台 Paper 服务器上，大厅、分队前排队、竞速计时、勇士角斗场和其他活动共享公共语音，可以跨世界互听。
- 起床战争、羊毛争霸在分队后自动切入本局本队，距离不限。其他比赛和其他游戏的玩家听不到对局内的发言。
- 起床战争无床阵亡者额外与同一局的其他阵亡者互听，记忆赛、决斗、旁观及彻底淘汰都适用。自己的队友仍能听到自己。服务端分别判断每位听众，同一人只收到一份声音。红队存活者听不到蓝队阵亡者。5 秒普通重生仍然只听本队。
- 无床阵亡后面板显示「起床战争 · 红队 + 同局阵亡者」等对应队色。请留意发言范围变化。复活时恢复本队，旧频道语音包失效。队内与阵亡语音切换保留个人开关麦状态。
- 分队和解除完全跟随比赛。锁队期间没有手动离开或加入其他频道的功能。个人可关麦、关闭收听或单独静音某人。比赛中退出或结算离场会切回公共语音并关麦。网络断开后语音连接释放。能重连回原比赛时，重新按当前分队接入。
- 进服默认关闭麦克风。按 `V` 打开面板，按 `M` 开关麦，默认按住 `G` 发言。面板可改用音量触发，修改模式后需重新开麦。窗口失去焦点时暂停发言。游戏按键设置可以重绑这三个键。
- 「设备与试麦」里选择输入和播放设备，佩戴耳机后试麦。试麦最多 10 秒，仅本地播放，结束后重新开麦。「成员音量」按玩家单独调整，设为 0% 可静音。个人偏好文件在客户端 `config/islandvoice.properties`。

## 检查

| 场景 | 操作 |
| --- | --- |
| 大厅 | 使用 `/iv` 或 `/islandvoice` 打开面板。`/iv status` 显示自己的自动频道与连接状态。 |
| 羊毛争霸 | 游戏插件会限制命令，局内直接按 `V`，确认显示「羊毛争霸 · 红队」或蓝队。 |
| 起床战争 | 按 `V` 或用 `/bw voice`。开局显示当前队名，退赛后显示「全服公共语音」。 |
| 管理员 | `/iv check` 显示两个游戏的接入情况和公共、队内、暂停人数。需要 OP 或 `islandvoice.check` 权限。 |

若跨服代理限制插件消息，请放行双向 `islandvoice:voice_v1`。本插件不打开新端口，公共语音覆盖同一服务端进程，不会自行跨越代理连接的其他服务器。无声时先核对版本与服务器接入状态，再检查麦克风权限、按键冲突、焦点、设备和成员音量。

## 接入与边界

起床战争通过 `IslandBeds.voicePresence(UUID)` 提供只读的比赛标识、队伍和阵亡状态。旧版只有 `voiceTeam(UUID)` 时仍可按队通话，无法跨队收听阵亡者。对 WoolClash 1.7.2 / 1.7.3 外置资源包版，服务端读取其比赛管理器的当前参赛记录，只对 WOOL 模式锁队，DUEL 模式继续公共通话。未修改 WoolClash 文件。更换为不同接口的版本时，先在副本执行 `iv check`。无法核实队伍时暂停相关转发，并在服务器日志提示。若已载入的分队插件完全无法接入，公共语音也可能暂停。

语音通过游戏连接由服务端实时转发。24 kHz 单声道，每包 40 毫秒，按发言人数及听众数量消耗带宽。界面最多列出当前能互听的 128 名其他语音用户。服务器和模组不保存音频，没有后台录音或自动开麦功能。请告知玩家当前公共频道的范围。此功能不提供端到端加密。

源码根目录的 `voice/` 是独立的 Maven 工程。使用 JDK 25 运行 `mvn -B -f voice/pom.xml clean package`。客户端构建方式见下方步骤，两端共用 `voice/src/main/java/cn/xianjian/islandvoice/protocol/VoiceWire.java`。

## 从源码构建

设置 `JAVA_HOME` 指向 JDK 25。用 Maven 3.9 构建服务端。客户端脚本使用本机已有的 26.2 Fabric 实例，请替换示例路径。

```powershell
mvn -B -f voice/pom.xml package
.\client\build.ps1 -VersionDirectory 'D:\Minecraft\versions\26.2-Fabric'
```

输出位于 `voice/target/` 与 `client/target/`。

[仙建 Minecraft 项目目录](https://github.com/liujiarui1112/XAUAT-mod)
