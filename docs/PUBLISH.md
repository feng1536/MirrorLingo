# 发布到 GitHub

仓库已经在本地初始化并完成首次提交，按下面步骤推到 GitHub 即可。

## 1. 在 GitHub 新建仓库

- 名称建议：`MirrorLingo`（或 `mirrorlingo`）
- 描述：`屏幕 / 漫画实时翻译 · Android · DeepSeek + 离线词典`
- 不要勾选自动生成 README / .gitignore / LICENSE（本地已有）

## 2. 关联并推送

```bash
cd /sdcard/Download/screentranslate
git remote add origin https://github.com/<你的用户名>/MirrorLingo.git
git branch -M main
git push -u origin main
```

## 3. 发 Release

- Tag：`v5.0`
- 标题：`镜译 MirrorLingo 5.0`
- 附件：`MirrorLingo-5.0.apk`（`build.sh` 产物，或 `下载/DSH-Go/MirrorLingo-5.0.apk`）
- 说明直接引用 `docs/DEVLOG.md` 的版本记录即可

## 注意

- **不要提交** `*.jks` / `*.keystore`、API Key、`build/` 产物；`.gitignore` 已覆盖
- APK 建议只放在 Release，不入库
- 若要改回签名密钥，记得 `build.sh` 里的 `KEYSTORE` 路径
- 名称「镜译 / MirrorLingo」发布前建议再做一次商标与 App 商店重名检索
