# CyrilMusic 3.63-ai-4.0.20

## 修复

- **CYL 主播放器进度在走但无声音**：4.0.19 修好了 DSP 全零输出，但 `CyrPlay` 的 `cyr_cache` 仍会命中 4.0.18 生成的静音 WAV，ExoPlayer 实际播放的是旧缓存。
  - 缓存键加入 `CACHE_VERSION=4.0.20`，升级后强制重新解码，旧缓存不再复用。
- 保留 4.0.19 的两项修复：
  - `CyrDsp.dynEq` 输出乘回 32768，避免 DSP 把所有采样截断为 0。
  - `DawExport.normalize` 保留每轨真实结束点；`DawImport` 恢复真实 `startFrame`，CYL 保存/读取不再丢失起止时间。
