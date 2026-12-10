# 炸金花 Android（原生 Kotlin · 联机版）

原生 Kotlin + Jetpack Compose 实现的炸金花，**不是网页套壳**。支持**联网对战**和**单机练习**。

## 功能

- **联网对战**：登录/注册 → 创建房间或输入房间号加入 → 与好友实时对战
  - 房间号分享、准备/开始、添加机器人、看牌/跟注/加注/弃牌/比牌/全下、结算
  - OkHttp WebSocket 实时同步，掉线自动重连，重连后自动回到房间
- **单机练习**：1 人 + 1~4 个 AI，本地运行，规则可配
- 牌型：单张/对子/顺子/金花/同花顺/豹子

## 联机后端

默认连接已部署的公共测试服务（网关地址与 sharecode 内置于 `Net.kt` 的 `NetConfig`）。
App 启动默认进入联机模式，左上角 🌐 按钮可切到单机。

测试账号：
| 账号 | 密码 |
|---|---|
| guest001 | 123456 |
| testplayer | test1234 |

账号需先注册；同一账号只能一处在线。

## 编译 / 出包

push 到 `https://github.com/hadada88/zjh-android` 的 `main`，
`.github/workflows/build.yml`（ubuntu runner + Gradle）自动编译 APK，在 Actions 页面下载 artifact。

## 安装

APK 传到手机直接安装（需允许未知来源）。debug 包，方便测试。

## 工程结构

- `Net.kt`：HTTP API + OkHttp WebSocket 客户端
- `Online.kt`：联机状态机 + 登录/大厅/房间 UI
- `GameEngine.kt` + `MainActivity.kt`：单机模式
