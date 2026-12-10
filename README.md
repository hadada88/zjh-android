# 炸金花 · 原生 Android App

原生 **Kotlin + Jetpack Compose** 实现的单机炸金花（三张牌）游戏，**不是网页套壳**。逻辑与 iOS 版一致，全部本地运行。

## 安装

直接把 `ZhaJinHua.apk` 传到手机安装即可（debug 包，已开启 debug 便于测试）。首次安装需在系统设置里允许「安装未知来源应用」。

## 功能

- 发牌 → 看牌/跟注/加注/弃牌/比牌 → 开牌结算
- 牌型：单张 / 对子 / 顺子 / 金花 / 同花顺 / 豹子
- 规则可配：A23 算顺子、235 吃豹子、底注、机器人 1–4 个
- 1 真人 + 多 AI，AI 按牌力决策

## 编译

GitHub 仓库 `hadada88/zjh-android` 的 Actions（ubuntu runner）会自动 `assembleDebug` 并产出 APK artifact。

本地编译（需 Android SDK）：
```bash
gradle wrapper --gradle-version 8.9
./gradlew assembleDebug
# 产物: app/build/outputs/apk/debug/app-debug.apk
```

## 目录

```
ZhaJinHuaAndroid/
├── app/src/main/java/com/zjh/game/
│   ├── GameEngine.kt     # 牌型判定 + 游戏引擎 + AI
│   └── MainActivity.kt   # Compose UI
├── app/build.gradle.kts
└── .github/workflows/build.yml
```

包名: `com.zjh.game`
