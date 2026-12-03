# HuePick

一个常驻 macOS 菜单栏的屏幕颜色采集小工具。按一下快捷键，用系统原生放大镜从屏幕任意位置取色，然后顺手完成格式转换、配色、收藏和复制。

![HuePick 主界面](screenshot.png)

## 功能特性

- **原生屏幕取色** — 基于 `NSColorSampler`，没有屏幕录制权限申请，取色时带系统放大镜与像素预览
- **全局快捷键** — 任意 App 前台时按 `⌥⌘C` 直接进入取色，完成后自动弹出结果
- **菜单栏常驻** — 无 Dock 图标，菜单栏图标实时显示当前颜色；左键打开面板，右键打开快捷菜单
- **四种颜色格式** — `HEX` / `RGB` / `HSL` / `HSB` 实时切换，点击色值或复制按钮即可复制
- **配色方案** — 类似色、互补色、三角色、分裂互补、四角色，自动从当前颜色推导
- **明度梯度** — 一键查看当前颜色的 9 级深浅变化，任意色块可点击复制
- **WCAG 对比度** — 实时计算当前颜色作为文字时，在白色和黑色背景上的对比度，并标注 AA / AAA
- **最近取色与收藏** — 自动保留最近 48 个颜色，支持收藏、再次使用、右键移除，重启后仍然保留
- **自动复制** — 可在菜单中开启「取色后自动复制」，取到颜色即写入剪贴板
- **系统调色板** — 需要微调时直接打开 macOS 原生调色板，颜色改动会同步回 HuePick
- **sRGB 一致性** — 所有取色结果统一转换到 sRGB 后再存储和输出

## 系统要求

- macOS 14.0 (Sonoma) 或更高版本
- Apple Silicon / Intel Mac

下载 Universal 版：[GitHub Releases](https://github.com/Mrhs121/toybox-ai/releases)

## 构建与安装

```bash
cd huepick
bash build-app.sh
open .build/HuePick.app
```

构建 Apple Silicon + Intel 通用二进制：

```bash
HUEPICK_UNIVERSAL=1 bash build-app.sh
```

安装到「应用程序」：

```bash
cp -R .build/HuePick.app /Applications/
```

开发调试：

```bash
swift run HuePick
swift test
```

> 如果 SwiftPM 运行在受限沙盒中，可加上 `--disable-sandbox`。本项目没有第三方依赖，首次构建不需要联网。

## 自动构建

GitHub Actions 工作流 [`.github/workflows/build-huepick.yml`](../.github/workflows/build-huepick.yml) 会在修改 `huepick/**` 时自动：

1. 运行 `swift test`；
2. 交叉编译 arm64 与 x86_64，合成 Universal `.app`；
3. 校验签名与 plist，并打包为 `HuePick.zip`；
4. 上传 `HuePick-macOS-universal` artifact；
5. 在 `main` 分支上自动创建 GitHub Release。

Release 使用 ad-hoc 签名，未做 Apple 公证。首次从网络下载后如果被 Gatekeeper 拦截，请右键应用选择「打开」。

## 使用

1. 启动 HuePick 后，菜单栏会出现一个彩色圆点。
2. 在任意 App 中按 `⌥⌘C`，移动鼠标到目标颜色上单击。
3. HuePick 会自动弹出结果面板，点击色值即可复制。
4. 在「配色」「最近」「收藏」三个标签之间切换：
   - 配色页点击任意色块复制；
   - 最近页点击颜色行会设为当前颜色并复制；
   - 点击爱心收藏颜色。
5. 右键菜单栏图标可以快速取色、打开系统调色板、开启自动复制或退出。

## 数据与权限

HuePick 不联网，不请求屏幕录制、辅助功能或通知权限。取色完全由系统 `NSColorSampler` 完成，全局快捷键使用 Carbon `RegisterEventHotKey`。

颜色数据和偏好保存在：

```text
~/Library/Application Support/HuePick/library.json
```

## 项目结构

```text
huepick/
├── Package.swift
├── build-app.sh                  # 打包 .app
├── Support/Info.plist            # Bundle 元信息
├── Sources/
│   ├── HuePickCore/              # 纯颜色模型与算法
│   │   ├── HueColor.swift
│   │   ├── ColorFormat.swift
│   │   └── ColorItem.swift
│   └── HuePick/
│       ├── HuePickApp.swift      # AppKit 入口
│       ├── AppDelegate.swift     # 菜单栏、弹窗、快捷键、取色
│       ├── ColorStore.swift      # 历史 / 收藏 / 持久化
│       ├── GlobalHotKey.swift
│       └── Views/
│           ├── ContentView.swift
│           ├── CurrentColorCard.swift
│           ├── PalettePanel.swift
│           ├── ColorLibraryPanel.swift
│           └── SharedComponents.swift
├── Tests/HuePickCoreTests/
├── scripts/make-icon.sh
└── screenshot.png
```

## 技术栈

- **SwiftUI + AppKit** — 无第三方依赖，原生轻量
- **NSColorSampler** — 系统级屏幕取色
- **Carbon Hot Key** — 全局快捷键，不需要辅助功能权限
- **Swift Package Manager** — 构建与测试

## License

GPL-3.0，与仓库根目录的 [LICENSE](../LICENSE) 一致。
