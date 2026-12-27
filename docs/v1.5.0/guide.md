# 云岛语音 1.5.0

> 文中以原发行包的文件名为例。GitHub 发布页按加载器提供独立文件，每位玩家只需安装一个对应的语音客户端。


适用于 Minecraft Java 版 26.2，客户端支持 Fabric、NeoForge 和 Forge。语音经现有游戏连接转发。新功能需要 Paper 端与客户端都更新到 1.5.0。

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

SpeechTest 使用合成音频和临时设置文件检查设备、静音、切换、试麦、增益、配置迁移与隔离。VoiceTest 检查所有有效身份的单向收听关系、跨局隔离、开局阶段、阵亡与复活、旧格式、限流和错误输入。发行包说明目录内的联机验证记录列出了本次运行环境和结果。

构建接口基线为 Fabric Loader 0.18.4、Fabric API 0.152.1+26.2、Forge 65.0.0、NeoForge 26.2.0.0-beta。请以当前发行包的实测清单为准。
