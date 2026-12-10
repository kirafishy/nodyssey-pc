# Nodyssey PC

Nodyssey 的非官方 Windows 桌面移植。目标是覆盖 Android 版的阅读、互动、账号和离线功能，并提供适合键盘、鼠标和宽屏的桌面体验。

项目处于移植开发中。功能验收状态见 [Windows 移植记录](docs/windows-port.md)。

## 开发

需要 Windows、JDK 21 和 Android SDK 37。桌面应用运行在 JVM 上，Android SDK 用于配置仓库保留的上游 Gradle 模块。

```powershell
.\gradlew.bat :desktop:run
.\gradlew.bat :desktop:packageMsi
```

## 来源和许可

本项目基于 [Nodyssey](https://github.com/5151561/nodyssey)，保留上游版权声明，按 [GPL-3.0](LICENSE) 授权。项目与 NodeSeek 官方无关。
