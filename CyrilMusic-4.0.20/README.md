# CyrilMusic 3.63-ai-4.0.20

本目录是 `music-terminal` 仓库 `CyrilMusic` 分支中的 4.0.20 逆向重建版源码变更快照。包名 `com.multitrack.app`；主界面为纯本地播放器，专业多轨编辑器为同一个 APK 内的二级页面。

## 4.0.20 修复

- **CYL 主播放器进度在走但无声音**：`CyrPlay` 的解码缓存键加入 `CACHE_VERSION=4.0.20`，升级后不再复用 4.0.18 生成的静音 WAV，首次播放会重新解码。
- `CyrDsp.dynEq` 输出乘回 `32768`，修复 DSP 把所有采样截断为 0。
- `DawExport.normalize` 保留每轨真实结束点；`DawImport` 恢复真实 `startFrame`，CYL 保存/读取不再丢失每轨起止时间。
- 版本为 `versionCode 97 / versionName 3.63-ai-4.0.20`。

## 内容

- `new-features/java/com/cyril/app/CyrDsp.java`
- `new-features/java/com/cyril/app/CyrPlay.java`
- `build.sh`
- `apktool-project/apktool.yml`
- `patches/4.0.20.patch`
- `CHANGELOG-4.0.20.md`

本目录是逆向重建版的关键源码与补丁，不是完整的 apktool 工程；完整反编译工程约 1 GB，APK 约 149 MB，未放入普通 Git 仓库。

## 构建

```bash
export ANDROID_HOME=/path/to/android-sdk
export JAVA_HOME=/path/to/jdk-17
: "${KS_PASS:?请先设置 KS_PASS 环境变量}"
bash build.sh
```

签名证书 SHA-256：`86cd71ff1078f567925a61e7a3db62d3780adcccf569dcf34c4cde5e646e7823`
