# 镜译 · MirrorLingo

> 屏幕 / 漫画实时翻译：按一下悬浮气泡，把屏幕上的外文就地盖成中文。
> 支持 DeepSeek 在线翻译与内置离线词典，面向漫画、视觉小说、游戏和普通应用。

**作者：静元子SereNova · AI 合作开发**

`Android 8.0+` · `无 Root` · `46 MB` · `MIT License`

---

## 功能

- **屏幕截屏翻译**：MediaProjection 抓屏，PP-OCR（中文/英文）或 Tesseract 识别，译文直接覆盖在原文位置
- **漫画模式**：把同一气泡/段落里的 OCR 行合并成对话块，整段翻译、整块排版
- **颜色区域定框**：按文字四周底色做区域生长，找出气泡/文字块范围；找不到时退回按字号定框
- **多语种**：英 / 中 / 日 / 韩 / 法 / 德 / 西 / 俄，源语言与目标语言独立选择；PP-OCR 语言包按需下载
- **多识别引擎**：自动 / PP-OCR / Tesseract / 竖排（日漫专用 jpn_vert + chi_sim_vert）
- **在线 + 离线**：DeepSeek（OpenAI 兼容接口）或内置英汉/汉英词典（离线仅中英互译）
- **实时性优化**：翻译缓存（滚动时只翻新句子）、分块并发请求、提示词精简、连接预热
- **悬浮球**：单击翻译、长按菜单；暂停/继续、清除译文、原位覆盖开关、字号/框大小/透明度粗调
- **颜色自适应**：采样底色后自动选黑/白文字，对比不足时切换深/浅卡片
- **诊断**：运行日志导出、OCR 自检、调试截图

## 安装

1. 在 [Releases](../../releases) 下载 `MirrorLingo-x.x.apk`（或自行构建）
2. 允许「安装未知应用」，安装后打开「镜译」
3. 允许「显示在其他应用上层」（悬浮窗权限）
4. 填 DeepSeek API Key（[platform.deepseek.com](https://platform.deepseek.com/api_keys)），或把引擎切到「离线」
5. 点「开始悬浮翻译」，系统弹窗里允许截屏（每次启动需授权一次，Android 限制）
6. 回到要翻译的页面，点「译」气泡

> 系统截屏授权无法绕过，每次开启翻译都需要确认一次。

## 构建（不使用 Gradle）

构建依赖：

- JDK 17
- Android SDK：`android.jar`（API 34）、`d8`、`apksigner`、`zipalign`
- 系统 `aapt2`（Linux ARM64 可直接用发行版包）
- Python 3（打包 dex/so）

```bash
# 例：以本机路径覆盖默认值
SRC=$PWD/str \
BT=$ANDROID_HOME/build-tools/34.0.0 \
PLATFORM=$ANDROID_HOME/platforms/android-34 \
OUT=$PWD/build \
bash build.sh
```

产物：`build/MirrorLingo.apk`。首次构建需要自备签名密钥（`build.sh` 里默认路径可改；**不要把 keystore 提交到仓库**）。

## 目录结构

```
str/
  AndroidManifest.xml
  assets/tessdata/           OCR 模型（英/中/日/韩/法/德/西/俄）
  assets/dict/               离线词典（ECDICT 裁剪）
  libs/tess4a.jar            Tesseract4Android
  res/                       图标、主题、颜色
  src/com/serenova/mirrorlingo/
    MainActivity.java        设置界面
    SplashActivity.java      启动动画
    TranslateService.java    前台服务：取帧、识别、翻译、调度
    Overlay.java             气泡、菜单、原位译文、面板
    Blocks.java              OCR 行 → 对话块
    RegionFinder.java        背景色区域定框
    TextFit.java             多行折行 + 缩字号
    Ocr.java                 Tesseract 封装
    DeepSeek.java            在线翻译客户端
    Offline.java             离线词典
    Prefs.java / Logx.java / Shot.java / TextUtil.java
tools/tests/                 纯 Java 算法测试
docs/DEVLOG.md               开发记录
```

## 隐私

- 截图只在本地做 OCR，不上传
- 只有识别出的**文字**会发给你配置的翻译接口（默认 `api.deepseek.com`）
- API Key 保存在本机应用私有目录，不写日志
- 详见 [PRIVACY.md](PRIVACY.md)

## 开源许可与致谢

- 本项目代码：MIT（见 [LICENSE](LICENSE)）
- [ONNX Runtime](https://github.com/microsoft/onnxruntime)：MIT（PP-OCR 推理）
- [PaddleOCR / PP-OCR](https://github.com/PaddlePaddle/PaddleOCR)：Apache-2.0（检测/识别模型）
- [Tesseract4Android](https://github.com/adaptech-cz/Tesseract4Android)：Apache-2.0
- [Tesseract / tessdata_fast](https://github.com/tesseract-ocr/tessdata_fast)：Apache-2.0
- [ECDICT](https://github.com/skywind3000/ECDICT)：MIT

第三方声明全文见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。

## 免责声明

本项目仅供个人学习与翻译辅助使用。请勿用于批量汉化、二次分发受版权保护的作品；翻译内容与使用后果由使用者自行承担。

## 版本规则

版本号 **x.y.z**：x 正式版（大版本）、y 功能更新、z 小改动与优化。当前 `1.5.0`（versionCode 8）。详见 [docs/VERSIONING.md](docs/VERSIONING.md)。

## 开发记录

版本演进、踩坑与测试记录见 [docs/DEVLOG.md](docs/DEVLOG.md)。
