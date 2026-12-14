# CyrilMusic 3.63-ai-4.0.21

歌词字号缩放 + 歌词配色自适应。包名 `com.multitrack.app`，versionCode `98`，versionName `3.63-ai-4.0.21`。

构建方式与 4.0.20 一致：反编译底包（apktool-project）+ 追加 `classes16.dex`（new-features 里的 Java），
`build.sh` 与 `apktool-project/apktool.yml` 相对 4.0.20 只改了 `NAME` 和版本号，所以本目录不重复放。

## 新增

- **歌词字号缩放**：播放页整块歌词按同一系数缩放，0.80x - 1.80x，默认 1.00x。
  主行 16sp / 当前行 14sp、副行 12sp / 当前行 13.5sp 全部乘同一系数，行距与折行自然跟随。
- **歌词配色随封面自适应**：播放页背景是当前封面 blur(60dp) + alpha 0.72 + 8% 黑遮罩，
  原来固定的 `#7C7C7C`（普通歌词）在偏亮封面上对比度只有 2.3:1，糊在封面里。
  现在把封面缩到约 32px 取平均 WCAG 相对亮度，再按 `0.72 x 0.92` 折算屏幕背景亮度，
  把歌词颜色朝黑/白推动到目标对比度：普通歌词 3.6:1、未打拍歌词 3.0:1、当前行强调色 4.0:1。

## 文件

- `new-features/java/com/cyril/app/CyrLyricsStyle.java`：核心类。字号偏好 `cyr_lyrics/scale`、
  自适应开关 `cyr_lyrics/auto_color`；`sp(int)`/`spD(double)` 替换 `TextUnitKt.getSp`，
  `dim()`/`weak()`/`accent()` 替换 `PColors.getTextDim`/`getTextWeak`/`getAccent`。
  颜色按 Compose packed Color 返回（ARGB 在 long 的高 32 位），与 `ColorKt.Color(J)` 一致。
- `new-features/java/com/cyril/app/CyrGlassSettingsActivity.java`：设置页新增「歌词」卡片
  （字号 SeekBar + 自适应 Switch），其余代码未动。
- `patches/4.0.21-lyrics.patch`：三处 smali 改动，在 `apktool-project/` 下 `patch -p1 <` 即可。

## 应用步骤

1. 把 `new-features/java/com/cyril/app/` 下两个 Java 放进工程同名目录。
2. `cd apktool-project && patch -p1 < ../patches/4.0.21-lyrics.patch`。
3. 用 `build.sh` 重新编译：javac 编译 new-features + stub，生成 `classes16.dex` 注入 APK，再 zipalign + apksigner 签名。

## 注意

- Compose 只在当前句变化时重组歌词，改完设置返回播放页要等下一句刷新才套用。
- 封面亮度采样走单线程后台（MIN_PRIORITY daemon），首帧用默认暗背景值 0.06，下一句起用真实值。
- 封面墙展开卡里的歌词（`WallViewKt$WallLyricsBody*`）本轮**未**做自适应，只在播放页生效。
- 若封面接近纯白，文字会压到接近纯黑，这是保证可读性的取舍。
