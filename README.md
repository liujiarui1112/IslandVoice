# 云岛语音 · IslandVoice

**1.5.0** · Minecraft Java 26.2 · Paper · Fabric · Forge · NeoForge · Java 25

在现有游戏连接中传输语音，根据大厅、比赛和队伍状态分配收听范围。

[下载本版](https://github.com/liujiarui1112/IslandVoice/releases/tag/v1.5.0) · [全部版本](https://github.com/liujiarui1112/IslandVoice/releases) · [更新记录](CHANGELOG.md) · [SHA-256](SHA256SUMS.txt)

[各版说明文档](docs/README.md) · [安装与频道说明（HTML）](https://github.com/liujiarui1112/IslandVoice/releases/download/v1.5.0/IslandVoice-1.5.0-client.html)

## 本版内容

支持队内、全体与亡灵频道选择，按账号和服务器分别保存偏好，改进断线和切换时的麦克风状态。

| 文件 | 用途 |
| --- | --- |
| [IslandVoice-1.5.0-paper-26.2.jar](https://github.com/liujiarui1112/IslandVoice/releases/download/v1.5.0/IslandVoice-1.5.0-paper-26.2.jar) | 服务端插件 |
| [IslandVoice-1.5.0-universal-26.2.jar](https://github.com/liujiarui1112/IslandVoice/releases/download/v1.5.0/IslandVoice-1.5.0-universal-26.2.jar) | 通用客户端，推荐 |
| [IslandVoice-1.5.0-fabric-26.2.jar](https://github.com/liujiarui1112/IslandVoice/releases/download/v1.5.0/IslandVoice-1.5.0-fabric-26.2.jar) | Fabric 客户端 |
| [IslandVoice-1.5.0-forge-26.2.jar](https://github.com/liujiarui1112/IslandVoice/releases/download/v1.5.0/IslandVoice-1.5.0-forge-26.2.jar) | Forge 客户端 |
| [IslandVoice-1.5.0-neoforge-26.2.jar](https://github.com/liujiarui1112/IslandVoice/releases/download/v1.5.0/IslandVoice-1.5.0-neoforge-26.2.jar) | NeoForge 客户端 |

## 快速开始

服务器将 `paper` 版放入 `plugins/`。客户端在 `mods/` 中只放一个语音 JAR，推荐 `universal` 通用版。也可以选择对应加载器的单独版本。Fabric 还需要 Fabric API。

服务端安装 Paper 版，玩家安装对应客户端。按 `V` 打开设置，`M` 开关麦克风，默认按住 `G` 发言。

## 进服前检查

1. 服务端与客户端优先使用同一版本。代理需要允许 `islandvoice:voice_v1` 双向通信。
2. 用耳机完成本地试麦，确认输入设备和按键。服务端执行 `/iv check` 查看小游戏接入情况。
3. 发言前查看当前频道。大厅公共语音可能跨世界，同一台服内的其他玩家也能听到。管理员应提前向玩家说明语音范围。
4. 1.5.0 的频道选择功能需要两端同时更新。使用 `/iv status` 检查当前状态。

## 客户端构建

需要 JDK 25、Python 3.11 或更新版本，以及本机已有的 26.2 原版客户端 JAR 和对应的 libraries 目录。将 JAVA_HOME 设为 JDK 25 根目录。示例命令里的 Minecraft 路径请改成本机实际位置。

Windows PowerShell

    python .\prepare.py --game "D:\Minecraft\versions\26.2\26.2.jar" --libraries "D:\Minecraft\libraries"

macOS 或 Linux

    python3 ./prepare.py --game "$HOME/.minecraft/versions/26.2/26.2.jar" --libraries "$HOME/.minecraft/libraries"

prepare.py 会检查本地 26.2 客户端和编译依赖的 SHA-256，从 Fabric、Forge、NeoForge 的 Maven 仓库读取 libraries.lock.json 列出的编译接口。它不会安装游戏、启动游戏或改写实例。核对通过后，相关缓存留在 build/deps。可以从其他电脑迁移已校验的缓存。源码包中不含游戏、加载器或 Fabric API 的二进制文件。

build.py 单独编译 common、fabric、neoforge 和 forge，防止一种加载器的接口进入另一种加载器的依赖路径。构建会运行合成音频测试和包内容检查。更新源码后，可用 python build.py build/resolved.json 复用已有的依赖路径。

| 产物 | 用途 |
| --- | --- |
| build/IslandVoice-1.5.0-universal-26.2.jar | 推荐。三个加载器识别各自的入口 |
| build/IslandVoice-1.5.0-fabric-26.2.jar | 单独的 Fabric 入口，需要 26.2 版 Fabric API |
| build/IslandVoice-1.5.0-neoforge-26.2.jar | 单独的 NeoForge 入口 |
| build/IslandVoice-1.5.0-forge-26.2.jar | 单独的 Forge 入口 |

每个游戏实例只装一份。三种入口都使用 islandvoice 模组 ID 和 islandvoice:voice_v1 通道。通用版按当前加载器选择入口。

## Paper 构建

用 JDK 25 和 Maven 3.9 运行

    mvn -B -f paper/pom.xml package

生成 paper/target/IslandVoice-1.5.0-paper-26.2.jar。Paper 和客户端的 VoiceWire.java 必须保持一致。

## 语音路由与保存

- Paper 只读取游戏登记的玩家身份。起床战争使用 IslandBeds.voicePresence(UUID)，旧版仅有 voiceTeam(UUID) 时无法识别无床阵亡。
- 羊毛争霸按 WoolClash 的场地实例、队伍、阶段与 isWatching(Player) 判断。排队和第一局开打前保持公共语音。后续各小局仍在本场。DUEL 即勇士角斗场，始终使用公共语音。读取已启用游戏失败、两个活动同时声称玩家在场时暂时停止转发。
- Room.reaches 分别校验发言者与收听者。队内发言不会传给敌队。亡灵频道屏蔽敌方活人，包括全体发言。LIST 和音频使用同一条方向判断。
- SpeechChoice 仅在本场保存发言选择。新一场默认队内，排队和大厅禁止预选。短暂断线时仅缓存本场选择，确认同一场同一队才能恢复。亡灵仅在本次阵亡时可选，复活或退出后清除临时选择。切换时更新会话编号，丢弃旧音频。
- 1.5.0 按客户端账号和服务器地址分开保存 config/islandvoice/profiles 下的属性文件。首次读取旧设置时默认静音。断线和进入设置时停止网络发送。试麦仅在本机播放。
- 客户端与服务端通过 STATE 的可选后缀协商选择能力。旧客户端仍可通话并使用 /iv 指令。旧服务端没有选择后缀时，面板沿用服务器分配的范围。

## 测试

SpeechTest 使用合成音频和临时设置文件检查设备、静音、切换、试麦、增益、配置迁移与隔离。VoiceTest 检查所有有效身份的单向收听关系、跨局隔离、开局阶段、阵亡与复活、旧格式、限流和错误输入。

构建接口基线为 Fabric Loader 0.18.4、Fabric API 0.152.1+26.2、Forge 65.0.0、NeoForge 26.2.0.0-beta。

[仙建 Minecraft 项目目录](https://github.com/liujiarui1112/XAUAT-mod)
