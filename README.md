# 云岛语音 · IslandVoice

**1.4.0** · Minecraft Java 26.2 · Paper · Fabric · Forge · NeoForge · Java 25

在现有游戏连接中传输语音，根据大厅、比赛和队伍状态分配收听范围。

[下载本版](https://github.com/liujiarui1112/IslandVoice/releases/tag/v1.4.0) · [全部版本](https://github.com/liujiarui1112/IslandVoice/releases) · [更新记录](CHANGELOG.md) · [SHA-256](SHA256SUMS.txt)

## 本版内容

新增 Forge、NeoForge 和三加载器通用客户端，保留单加载器下载。

| 文件 | 用途 |
| --- | --- |
| [IslandVoice-1.4.0-paper-26.2.jar](https://github.com/liujiarui1112/IslandVoice/releases/download/v1.4.0/IslandVoice-1.4.0-paper-26.2.jar) | 服务端插件 |
| [IslandVoice-1.4.0-universal-26.2.jar](https://github.com/liujiarui1112/IslandVoice/releases/download/v1.4.0/IslandVoice-1.4.0-universal-26.2.jar) | 通用客户端，推荐 |
| [IslandVoice-1.4.0-fabric-26.2.jar](https://github.com/liujiarui1112/IslandVoice/releases/download/v1.4.0/IslandVoice-1.4.0-fabric-26.2.jar) | Fabric 客户端 |
| [IslandVoice-1.4.0-forge-26.2.jar](https://github.com/liujiarui1112/IslandVoice/releases/download/v1.4.0/IslandVoice-1.4.0-forge-26.2.jar) | Forge 客户端 |
| [IslandVoice-1.4.0-neoforge-26.2.jar](https://github.com/liujiarui1112/IslandVoice/releases/download/v1.4.0/IslandVoice-1.4.0-neoforge-26.2.jar) | NeoForge 客户端 |

## 快速开始

服务器将 `paper` 版放入 `plugins/`。客户端在 `mods/` 中只放一个语音 JAR，推荐 `universal` 通用版。也可以选择对应加载器的单独版本。Fabric 还需要 Fabric API。

服务端安装 Paper 版，玩家安装对应客户端。按 `V` 打开设置，`M` 开关麦克风，默认按住 `G` 发言。

## 进服前检查

1. 服务端与客户端优先使用同一版本。代理需要允许 `islandvoice:voice_v1` 双向通信。
2. 用耳机完成本地试麦，确认输入设备和按键。服务端执行 `/iv check` 查看小游戏接入情况。
3. 发言前查看当前频道。大厅公共语音可能跨世界，同一台服内的其他玩家也能听到。管理员应提前向玩家说明语音范围。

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
| build/IslandVoice-1.4.0-universal-26.2.jar | 推荐。三个加载器识别各自的入口 |
| build/IslandVoice-1.4.0-fabric-26.2.jar | 单独的 Fabric 入口，需要 26.2 版 Fabric API |
| build/IslandVoice-1.4.0-neoforge-26.2.jar | 单独的 NeoForge 入口 |
| build/IslandVoice-1.4.0-forge-26.2.jar | 单独的 Forge 入口 |

同一游戏实例只能装其中一份。三种入口共用 islandvoice 模组 ID、islandvoice:voice_v1 频道和 config/islandvoice.properties 配置。通用版中没有把三个加载器打包进去，也没有要求它们同时安装。

## Paper 构建

用 JDK 25 和 Maven 3.9 运行

    mvn -B -f paper/pom.xml package

生成 paper/target/IslandVoice-1.4.0-paper-26.2.jar。服务端的变化为未连接时的提示、版本号和构建元数据。现有 1.3.0 服务端可继续工作。Paper 端的 VoiceWire.java 与客户端的同名协议文件必须同步。

## 代码位置与验证

- src/common 提供音频编解码、会话、设置界面和屏幕提示。连接变更时清空会话和音频队列，默认静音。
- src/fabric、src/neoforge、src/forge 各自提供按键、网络、HUD 和生命周期接口。两个 FML 入口将语音通道标为可选，从而支持 Paper。
- src/test 使用合成音频和模拟设备检查输入、静音、增益、试麦、设备切换和断线。paper/src/test 包含分队、阵亡和限流测试。
- 联机验证使用独立测试客户端及本地 Paper 服务器。测试用的输入和窗口控制代码未打入玩家或服主文件。

版本基线为 Fabric Loader 0.18.4、Fabric API 0.152.1+26.2、Forge 65.0.0 及 NeoForge 26.2.0.0-beta。NeoForge 在 26.2.0.74 修复了较旧构建中可能引发连接失败的初始化问题。新装推荐从修复后的正式构建选择。

- [Fabric API 26.2](https://modrinth.com/mod/fabric-api/versions?g=26.2)
- [Fabric Loader 元数据](https://meta.fabricmc.net/v2/versions/loader/26.2)
- [Forge 26.2](https://files.minecraftforge.net/net/minecraftforge/forge/index_26.2.html)
- [NeoForge 26.2 版本日志](https://maven.neoforged.net/releases/net/neoforged/neoforge/26.2.0.95/neoforge-26.2.0.95-changelog.txt)
- [NeoForge 连接修复](https://github.com/neoforged/NeoForge/pull/3415)

## 版本说明

构建脚本改用直接传参执行 Java 测试，以支持中文目录。客户端和服务端生产类与原版一致。

[仙建 Minecraft 项目目录](https://github.com/liujiarui1112/XAUAT-mod)
