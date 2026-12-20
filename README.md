# Tailscale 互传

个人使用的 Windows + Android 文件互传应用。它不重新实现 VPN，而是依赖两台设备上已经安装并登录的 Tailscale，通过 Tailscale 的 `100.x` 地址访问对方应用内置的文件服务，从而浏览对方共享目录、下载文件和文件夹，以及向对方目录上传文件和文件夹。

## 功能（v1.3.3）

- Windows（Swing）和 Android（原生 View）两端界面
- 两端都会启动一个 HTTP 文件服务，端口 `8123`
- 访问码鉴权：每台设备首次运行生成 8 位访问码，对方添加设备时填写
- 只接受来自本机回环或 Tailscale `100.64.0.0/10` 的连接
- 浏览对方共享根目录，显示完整路径、文件大小和修改时间
- 下载单个文件、多选文件/文件夹；文件夹递归下载
- 上传单个文件、多选文件/文件夹；文件夹递归上传并保留目录结构
- 下载文件默认保存到系统“下载/Tailscale互传”（可在设置中修改），不会覆盖同名本地文件，而是自动添加 `(1)` 这样的编号
- 传输队列和进度显示；Android 端使用前台服务保持文件服务运行
- Windows 端可从本机 `tailscale status --json` 导入 Tailnet 设备名称和 Tailscale IP
- 两端都有“设置”：页面大小以当前界面为 100%，以 25% 递增，最大 200%
- 两端都可以在设置中修改默认文件下载路径（Android 通过文件夹选择器，Windows 通过目录选择框）
- Windows 自绘主要按钮，修复原生 LookAndFeel 导致按钮文字不可见的问题；Android 页面避开状态栏与导航栏
- 修复文件大小显示单位错位（46 MB 曾显示成 44.2 GB、12 KB 曾显示成 12.0 MB）
- 无法读取的 Windows 系统/受保护文件返回明确提示；下载会校验实际字节数，避免静默保存不完整文件
- 远端文件浏览页新增“隐藏系统/隐藏文件”按钮：Windows 按 Hidden/System 属性、Android 按以点开头的文件名过滤；按钮状态会保存，默认显示全部
- 传输队列显示速度（MB/s，例如 `12.3 MB/s`），Windows 和 Android 都有
- Windows 关闭主窗口后隐藏到系统托盘；托盘图标可重新打开或退出；默认注册开机后在后台以托盘状态启动，可在设置中关闭
- Windows 托盘菜单改用 Swing 自绘中文菜单（解决 Windows AWT 原生托盘菜单把中文显示成方框的问题）
- Windows 文件列表使用自绘文件夹/文件图标，修复原生字体下 emoji 图标显示成方框的问题
- Windows 文件列表右键可以选择“下载所选/上传到此处”；传输队列右键可以选择“在文件夹中打开”
- 修复“在文件夹中打开”打开“文档”或报“没有应用程序与此操作的指定文件有关联”的问题：现在直接调用 Windows Explorer 打开任务对应文件所在的文件夹
- Android 侧滑返回或左上角返回时先回到上一级目录，到达虚拟根目录才返回主界面
- Windows 端“下载所选”和“上传到此处”保持同一个主按钮蓝色（上传按钮在根目录也可以点击并给出提示）

## 直接使用（构建产物）

构建完成后，产物位于 `dist/`：

- Windows 应用目录：`dist/TailscaleTransfer/TailscaleTransfer.exe`
- Windows 压缩包：`dist/Tailscale互传-Windows-1.3.3.zip`
- Android APK：`dist/Tailscale互传-Android-1.3.3.apk`

使用前请确保：

1. Windows 和 Android 都安装并登录 Tailscale，保持连接；
2. 两台设备在同一个 Tailnet 中；
3. Windows 防火墙允许本应用/Java 监听 TCP `8123`（首次启动如果弹出防火墙提示，请允许专用网络）；
4. Android 端首次打开时需要授予通知权限（前台服务通知）；如果要共享手机内部存储，还需要在应用首页点击“授予所有文件访问”并打开开关。

如果 Windows 防火墙没有弹出提示、但对方设备连不上，请右键以管理员身份运行一次 `tools\\allow_firewall.ps1`，它会为 `dist\\TailscaleTransfer\\TailscaleTransfer.exe` 添加入站规则允许 TCP `8123`。

### 配对步骤

1. 分别在两端打开“Tailscale 互传”，首页会显示本机的 `100.x.x.x:8123` 地址和 8 位访问码。
2. 在 Windows 端左侧点击“添加设备”，在 Android 端点击“添加设备”。
3. 填入对方的 Tailscale 地址、端口 `8123` 和对方首页显示的访问码。Windows 端还可以直接从下拉列表选择本机 Tailscale 里的设备来自动填写名称和地址，但访问码仍需手动填写。
4. 点击设备进入文件浏览：
   - 双击/点按文件夹进入；
   - 双击/点按文件下载；
   - Windows 端选中多项后点“下载所选”，Android 端先点“多选”；
   - 进入对方某个文件夹后，点“上传到此处”选择本机文件或文件夹。

## 项目结构

```
tailscale互传/
├─ core/                 共享 Java 核心：HTTP 文件服务、客户端、传输引擎、配置
├─ desktop/              Windows Swing 桌面端
├─ androidApp/           Android 应用
├─ tools/                构建脚本、图标生成脚本、Gradle 工具
├─ keystore/             Android 个人签名密钥（密码见 gradle.properties）
├─ docs/                 使用说明、协议、制作和测试记录
└─ dist/                 构建产物
```

技术栈：Java 17 共享核心 + Gson；Windows 端 Swing，使用 JDK 21 的 `jpackage` 打成自带运行时的 app-image；Android 端使用 Android SDK 35、Gradle 8.7、AGP 8.6.0，最低 Android 8.0（API 26）。

## 从源码构建

环境要求：

- JDK 21（`JAVA_HOME` 指向它）
- Android SDK：`C:/Users/27417/AppData/Local/Android/Sdk`（写在 `local.properties`，可按实际修改）
- 本项目 `tools/gradle/gradle-8.7` 随项目保留；也可以用 Gradle Wrapper

```powershell
# Windows: 先编译桌面端，再用 jpackage 打包
.\tools\build_windows.ps1

# Android: 生成已签名 release APK 并复制到 dist
.\tools\build_android.ps1

# 核心自测（HTTP、鉴权、路径防护、上传下载、文件夹递归）
.\tools\selftest.ps1
```

直接使用 Gradle：

```powershell
.\tools\gradle\gradle-8.7\bin\gradle.bat :desktop:installDist
.\tools\gradle\gradle-8.7\bin\gradle.bat :desktop:selftest
.\tools\gradle\gradle-8.7\bin\gradle.bat :androidApp:assembleRelease
```

项目内 `gradle/wrapper/gradle-wrapper.properties` 的下载地址指向阿里云镜像（当前网络访问 `services.gradle.org` 会超时）；网络正常时也可以改回官方地址。`tools/gradle/gradle-8.7` 是本次制作时保留的完整 Gradle 发行版，方便离线重复构建。

Android 签名密钥是项目自带的个人密钥 `keystore/release.keystore`，别名和密码记录在 `gradle.properties`，只适合个人侧载；需要换密钥时修改那里即可。

## 安全说明

- 链路加密由 Tailscale 提供；应用内文件服务使用 HTTP。文件服务只接受回环地址和 Tailscale 的 `100.64.0.0/10` 源地址，并且所有接口都要求 `X-Auth-Token` 访问码。不要在不可信的局域网中关闭 Tailscale 后仍将该端口暴露给路由器端口转发。
- 访问码和配置文件是明文保存在本机应用配置中的：Windows 为 `%APPDATA%\TailscaleTransfer\config.json`，Android 为应用内部 `files/config.json`。这是个人工具的取舍；不要把它当成多用户生产系统的安全方案。
- Windows 端默认共享所有磁盘根目录（`C:\`、`D:\` 等）；Android 端共享内部存储和应用目录。若只想共享部分目录，可以修改源码中的 `RootProvider` / `LocalStorage.roots`。
- v1 支持文件上传和下载，不提供删除、重命名、移动接口；上传同名文件会覆盖远端文件，下载同名文件会自动改名。

## 已知限制与后续方向

- Android 端第三方应用无法读取官方 Tailscale App 的设备列表，因此 Android 端需要手动添加对方地址；Windows 端可以从本机 Tailscale 导入设备名称和地址。
- 断点续传尚未做界面级实现（服务端下载接口已支持 `Range`），大文件可以正常流式传输。
- 上传没有断点续传；下载同名的“跳过/编号”策略见上。
- 没有内嵌 Tailscale，也没有实现 TLS 证书校验；适合个人可信 Tailnet。
- Android 不同厂商的省电策略可能回收后台服务；若发现对方连不上，请回到应用首页确认“文件服务运行中”并允许后台运行/关闭电池优化。
- 传输队列是单线程顺序执行；适合个人文件互传，不是高并发同步工具。

更详细的使用步骤见 `docs/使用说明.md`，协议见 `docs/协议.md`，制作和测试记录见 `docs/制作记录.md`。
