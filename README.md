# IslandStretch (IslandStretch) v3.5

## 3.5 界面语言：中文 / English

- 标题栏右侧（版本号左边）新增语言按钮，五个标签页共用，点击弹出「中文 / English」选择。
  选择保存在 `app_language`，切换后界面立即重建；未设置时默认中文，重新打开应用会保留选择。
- 全部界面文案（主页、外观、字体、颜色、关于、免责声明、权限检测、提示与对话框）提供英文版本，
  由 `MainActivity.L(中文, English)` 按当前语言取值；新增 `Strings.java` 负责语言的读取与保存。
- 作者名「一杯猫屁咖啡」与 QQ 群号保持原样，不做翻译。
- 版本号升级为 **3.5**（versionCode 15）。

## 3.4 液态玻璃对齐参考实现

- **参数模型改为对齐 Kyant0\/AndroidLiquidGlass 的 `LiquidButton` 参考实现**：`lens(12dp, 24dp)` + 固定模糊 +
  默认高光（白色 0.5、45°、加色混合）。
  - 外观页「液态玻璃」的可调项：折射高度（2–40dp，默认 12）、折射强度（0–48dp，默认 24，0 为纯模糊玻璃）、
    色散（0–100%，默认 0，即默认不开启色散）、纵深效果（默认开）、应用到界面（默认开）。
  - 玻璃本体完全透明，不叠加半透明白色蒙版；质感由四层组成：边缘折射、迎光面高光、细描边、柔和投影
    （投影预先渲染，不逐帧计算）。折射、模糊与色散在同一段着色器里一次采样完成。
  - 从旧版升级后首次打开时，折射高度 \/ 折射强度 \/ 色散三项一次性恢复为新默认值
    （`glass_param_version`，模糊与总开关不再可调）。
- **岛字体修复**：
  - 「恢复跟随系统」现在会真正还原。旧实现把控件当时的字体记为「原始字体」，若控件当时正停在模块字体上，
    还原时反而改回模块字体；现在只要当前字体是本模块加载过的字体，原始字体就按系统默认字体记录。
  - 字体热切换与还原时对控件的操作统一切到主线程执行。
- **录屏岛排查日志**：读取录屏岛开关失败时不再静默当作「关闭」，会在 LSPosed 日志里写明失败原因
  （同一原因连续失败只记第一条，读取恢复时再记一条；单次读取超过 1 秒也记一条）。
- **界面**：
  - 停留在同一页修改设置（选择字体、恢复跟随系统、切换岛颜色模式）后页面原地刷新，不再显示旧值；
  - 字体页、颜色页底部也提供「重启系统界面（应用修改）」按钮；
  - 关于页的赞赏码可点击保存到系统相册（`Pictures\/IslandStretch`，无需存储权限），加载尺寸提高到 2000px；
  - 关于页「应用信息」的版本号改为读取安装包的 versionName \/ versionCode，不再手写
    （之前固定显示「版本 3.2 (12)」，与右上角版本不一致）。
- 版本号升级为 **3.4**（versionCode 14）。

## 3.3 液态玻璃界面

- 设置界面加入**液态玻璃**材质（移植 AndroidLiquidGlass 的着色器实现），作用对象是本应用自己的界面卡片与
  底部标签栏，不涉及系统界面。
- 外观页新增「液态玻璃」分组，配置项（`glass_*`）：
  - 液态玻璃总开关；
  - 背景模糊（0–100%，默认 55）；
  - 折射带厚度（1–40dp，默认 14）、折射强度（0–40dp，默认 18）；
  - 色散（0–100%，默认 80）；
  - 纵深效果开关；
  - 「应用到界面」：界面卡片与标签栏是否也使用液态玻璃材质，关闭时退回纯白圆角卡片。
- 这一组参数与默认值在 3.4 中被新模型取代，见上文 3.4 的说明。

## 3.2 收尾与优化

- **状态检测更准确**：模块上报加载状态时附带自身 versionCode（`Config.MODULE_VERSION`，需与
  AndroidManifest 的 versionCode 一致）。状态分三种：
  - 当前版本已加载：「已生效：模块已加载到系统界面（pid X）」；
  - 系统界面里跑的是旧版模块：「不是当前版本（旧版 / vN）…点重启系统界面后生效」；
  - 未加载：除原有的启用/作用域指引外，若 LSPosed 处于安全模式（`lspctl status` 的
    `safeMode:true`，通常因系统界面短时间内多次重启触发），额外提示「重启手机后自动恢复」。
- **重启系统界面按钮**：15 秒防连点；重启后最多等 30 秒核对新进程是否加载模块，再给出准确结果
  （已加载 / 安全模式导致未加载 / 未检测到加载）。
- 关于页的「重新检测 LSPosed / Root」改为原地刷新状态（不再跳到权限检测页）。
- 岛高度同时覆盖折叠屏 / 平板的 `island_height_pad`（之前只覆盖 `island_height`）。
- 上报加载状态由每 2 秒一次降为最多每 15 秒一次，减少跨进程调用与配置写入。
- 字体：
  - 修复导入无效字体文件时 `Typeface.createFromFile` 抛异常导致闪退（改为校验，无效则删除）；
  - Root 同步字体命令对路径做单引号转义；
  - 移除未使用的 `FontHook.hasGlyph`（`Paint.hasGlyph` 会算入系统 fallback 字形，结论不可靠）。
- 版本号升级为 **3.2**（versionCode 12）。

### 已知环境问题（非模块缺陷）

LSPosed 的安全模式会在系统界面短时间内多次退出后暂停所有模块，此时任何模块设置都不会生效，
应用里也会显示「未检测到模块加载」或安全模式提示。日志证据：`LSPosedService-SafeMode` 输出
`System UI crashed too many times, stop all modules and enter safe mode`，`lspctl status` 显示
`safeMode: true`。处理：重启手机即可恢复（管理器中「所有 Xposed 模块不可用，直到下次重新启动」）。

## 3.1 更新：岛字体 + 岛颜色 + 文字缩放

- **岛字体**（`island_font_path`）：超级岛内文字（标题、内容、计时数字等）可使用自选字体。
  - Hook `TextView.onAttachedToWindow`，按「自身类名 / 资源 id 名 / 祖先类名含 island」过滤，
    只作用于超级岛，其它 SystemUI 文本不受影响。
  - 字体来源：`/system/fonts`、`/product/fonts`、`/system_ext/fonts` 下全部字体
    （MiSans 全系 + 各国语言：Arabic / Bengali / Japanese / Korean / Thai / Tibetan …），
    列表在应用内一键选择。
  - 系统未内置的字体（如小米兰亭 Pro）用「导入字体文件」添加 `.ttf/.otf`：应用内保存一份，
    有 Root 时同步到 `/data/local/tmp/islandstretch_fonts/`（644）保证系统界面进程可读。
  - 字体切换**免重启**：每 2 秒比对配置，路径变化时对已命中的岛内文本热套用；
    清除字体时还原为系统字体（记录并还原原始 Typeface）。
  - 字体列表**后台预扫描**：进入「字体」页即在后台线程枚举系统字体并缓存，
    点击「选择系统字体」立即弹出；缓存未就绪时先弹「正在读取字体列表…」加载框。
    （旧实现每次点击都在主线程对每个字体反复 `Typeface.createFromFile`，
    比较器内还重复检测，导致要等几秒才弹出。）
  - 中文覆盖率按字体 cmap 表判定（100 个常用汉字采样）：
    完整覆盖标「· 中文」，部分覆盖标「· 中文(部分)」，不含标「· 不含中文」，
    并按覆盖率从高到低排序。不能用 `Paint.hasGlyph`——它会把系统 fallback 算进去，
    导致 159KB 的阿拉伯文子集被误判为含中文。cmap 子表偏移是相对 cmap 表开头的，
    必须加上 cmap 表偏移才能正确解析。
- **岛颜色**（`island_color_mode` / `island_color`）：三档模式
  - 跟随系统：不覆盖，保持 HyperOS 原样（默认）。
  - 自定义：指定岛底色，周围光晕按同色系自动生成（透明度 0.55 / 0.35 / 0.18 递减）。
  - 自动壁纸：读取壁纸主色并压暗（S≤0.65、V≤0.30）作为岛底色，30 秒内跟随壁纸变化。
  - 覆盖资源：`island_background_default_color`、`big_island_background_color`、
    `big_island_background_color_hover`、`expended_island_background_color`、
    `island_element_blend_shade_color_1..3`、`liveupdate_island_element_blend_shade_color_1..3`，
    以及 `dynamic_island_background*` 系列 GradientDrawable 的底色。
- **界面文字缩放**（`ui_text_scale`）：85%–140%，通过 `attachBaseContext` 包装
  Configuration.fontScale 实现，改完立即重建界面生效。
- 设置界面改为五标签页（主页 / 外观 / 字体 / 颜色 / 关于），保留纯白卡片风格。关于页顺序：
  应用信息 → 创作团队（作者 一杯猫屁咖啡 / 共同创作者 yu）→ 交流群 → 使用提示 → 权限检测。
  - 交流群（主群 / 副群）：
    - 主群 1136870276 · IslandStretch QQ 群（反馈问题、获取更新版本）
    - 副群 478729927 · IslandStretch 副群（备用交流群）
    - 每个群各有一个「复制群号 <群号>」按钮，点击后复制到剪贴板，按钮短暂显示
      「已复制群号 …」后复原；直接点群号文字同样会复制，不再跳转 QQ。
  - 已移除：顶部品牌大图、QQ 群二维码大图、「风险与声明」整块及其「查看完整免责声明」按钮
    （对应资源 splash_art.png / qq_group.png / qq_icon.png 已从 assets 删除，APK 约 834 KB）。

### 3.1 修复

- **资源名缓存串包**：`nameOf` 原以资源 id 为键缓存，SystemUI 主包与超级岛插件包存在相同数字 id，
  会互相污染导致「覆盖错资源 / 漏覆盖」。现按 (Resources 实例, id) 双键缓存，
  并校验 `getResourcePackageName` 仅接受 `miui.systemui.plugin` 与 `com.android.systemui`。
- **字体/颜色开关不生效**：关闭总开关或切回「跟随系统」后，已应用的字体与颜色现在会真正还原，
  此前会残留上一次的改动。
- **自动化意图被吞**：补充 `onNewIntent`，`am start` 带参数重新打开时也会写入配置并刷新界面。
  新增 `--es font <path>`、`--ez font_system true`、`--ei color_mode <0|1|2>`、
  `--ei color <argb>`、`--ei ui_text_scale <85-140>`。
- **录屏岛配置读取**：录屏通知刷新频繁，`readSetting` 增加 2 秒短缓存，避免每次都跨进程查询。
- **壁纸颜色取值**：`WallpaperColors.getPrimaryColor()` 在新 SDK 返回 `Color` 对象，按 `toArgb()` 取值。

## 2.7 恢复纯白卡片界面


- 按用户要求回退堆叠卡片 / 液态玻璃实验：移除 `StackedCardView`、`GlassCardDrawable`，
  主界面恢复为 v2.3 的简洁白卡样式——浅灰底 + 纯白圆角卡片 + 蓝色强调，
  分组标题在卡片外，滑杆 / 开关 / 按钮保持原有功能。

## 2.6 真实的底部堆叠卡片列表

- 主界面改为 HyperLight 风格的「真实卡片堆叠」：
  - 顶部固定大标题 + 刷新按钮；底部悬浮磨砂胶囊导航（设置 / 关于）。
  - 使用 `StackedCardView`：每张卡片都是独立 View，纵向排成一副牌；
    当前卡片完整显示，后续卡片依次向下错位，只露出顶部 `peek=30dp` 边缘。
  - 越靠后的卡片：每深一层缩小 5.5%、透明度 -0.14、模糊 +2.6dp（封顶 12dp）、
    阴影层级递减；堆叠卡片通过 `setClipBounds` 只露出顶部条带。
  - 滚动量映射为连续 position = k + t；k 为正面卡片索引、t 为过渡进度。
    当前卡片向上滑出并淡出，下一张从堆叠位置升起、放大、变清晰，
    更后面的卡片在「相对 k」和「相对 k+1」两套堆叠位置之间插值。
  - 松手后吸附到最近卡片（带速度惯性），滚到列表末尾时最后一张保持正面卡片形态。
- 卡片视觉使用 `GlassCardDrawable`：半透明磨砂白渐变、左上柔光高光、
  白色高光描边、底部厚度阴影，并配合 View elevation 绘制圆角阴影；
  Android 12+ 对堆叠卡片叠加 `RenderEffect` 模糊。
- 不再使用任何静态背景图 / 贴图模拟堆叠。

## 2.4 更新

- 界面改为 HyperLight 风格的「堆叠卡片」样式：顶部大标题 + 右上角刷新图标，页面底部露出
  3 层逐级收窄的白色堆叠卡片边缘；悬浮胶囊底部导航（线性图标）切换「调节 / 关于」两页：
  - 调节：总开关、外观滑杆、录屏岛开关与状态条
  - 关于：当前配置、LSPosed/Root 权限检测、快捷操作（预设 / 恢复默认 / 重启系统界面）

## 2.3 更新

- 界面重做：去掉液态玻璃/渐变背景，改为「浅灰底 + 纯白卡片 + 蓝色强调」的简洁风格
  （分组标签在卡片外、卡片纯白无描边、主按钮蓝色填充，其余按钮白底蓝字），并去掉重复的
  系统 ActionBar 标题栏。
- 应用图标重做：去掉蓝晕染与灵动岛胶囊，只保留手绘「IS」标志；背景改为白色到浅灰的纯色混搭。

## 2.2 更新

- 新的应用图标：使用手绘「IS」标志（黑色 I + 蓝色 S + 下划线），上方加一颗灵动岛胶囊，
  白底淡蓝晕染背景；自适应图标（Android 13+ 支持主题图标单色层与圆形/圆角遮罩）。

## 2.1 修复

- 修复开启录屏岛后 SystemUI 无限重启：焦点通知的 `animTextInfo` 缺少 `animIconInfo`，导致
  `ModuleAnimationTextViewHolder.bind` 空指针崩溃。现按系统格式补齐 `animIconInfo`（voiceWaveBig）。
- `NotificationManager.notify` 路径补上应用 Context，录屏计时刷新时也能正确读取录屏岛开关。

## 2.0 新功能

- **录屏岛**（`record_island`）：在设置页往下滑可见。开启后，屏幕录制时录屏常驻通知会被装饰成小米焦点通知，让超级岛显示录屏状态与计时。
  - 需要把 `com.miui.screenrecorder` 也勾选到本模块的 LSPosed 作用域，并重启录屏应用 / 系统界面。
- 版本号升级为 **2.0**（versionCode 2）。

## 1.x 原有功能

- **大岛最小宽度**（`big_island_min_width` / `big_island_min_width_pad`）：默认 108dp，可调到 48–260dp
- **小岛宽度**（`small_island_width`）：默认 34dp，可调到 16–100dp
- **岛高度**（`island_height`）：默认 34dp，可调到 20–64dp
- **岛圆角**（`island_radius`）：默认 30dp，可调到 0–64dp
- **图标圆角**（`island_icon_radius`）：默认 4.56dp，可调到 0–64dp（专辑封面 / 应用图标）
- **展开卡片圆角**：默认跟随系统（30dp），可调到 0–80dp
- **大小岛间距偏移**（`island_space`）：-12 ~ +48dp
- 一键 **灵动岛预设**：大岛 126dp、小岛 37dp（圆点）、高度 37dp、圆角 19dp
- 修改配置后约 2 秒内自动生效（后台线程通过 ContentProvider 读取配置），也可用「重启系统界面」按钮

## 原理

HyperOS 4 的超级岛尺寸由 `miui.systemui.plugin` 的几个 dimension 资源决定。模块在 `com.android.systemui` 进程里 Hook `android.content.res.Resources` 的
`getDimension` / `getDimensionPixelSize` / `getDimensionPixelOffset`，只对以下资源名返回自定义值：

```
small_island_width
big_island_min_width
big_island_min_width_pad
island_height
island_radius
island_icon_radius
island_space (偏移)
```

另 Hook `Resources.getDrawable*`：

- 「展开卡片圆角」：重设 `dynamic_island_background_island` / `dynamic_island_background_big_island_dark` 的 corner radius。

「录屏岛」在 `com.miui.screenrecorder` 进程 Hook `NotificationManager.notify`，检测到录屏常驻通知时，在通知 extras 中附加 `miui.focus.param` 焦点通知参数（含计时信息与录屏图标），让超级岛按系统自己的焦点通知链路显示录屏岛；不改动录屏本身的录制逻辑。

稳定性设计：

- 总开关默认关闭；关闭时不覆盖任何资源
- 每个 Hook 回调独立 try/catch，资源不存在或签名变化时静默跳过，不会拖垮 SystemUI
- 配置读取放在后台线程，UI 线程只读 volatile 快照
- 配置通过 `ContentProvider` 传递，不依赖 Android 17 已变更的 SharedPreferences 文件路径

「液态玻璃」只作用于本应用自己的设置界面（卡片、按钮、底部导航栏），由应用内的着色器绘制，
不注入系统界面；超级岛本身的外观仍只由上面的尺寸、字体、颜色覆盖决定。

## 兼容与冲突

- 作用域：`com.android.systemui`、`miui.systemui.plugin`、`com.miui.screenrecorder`
- 与 **HyperChanger / HyperIsland / HyperModifier** 等同样修改超级岛尺寸/背景的模块同时启用时会互相覆盖，
  建议只保留一个。
- 需要 LSPosed（设备已安装 v2.2.3）。

## 首次启动

1. 首次打开 App 会显示《免责声明》，勾选「我已阅读并同意以上条款」后才能点「下一步」。
2. 进入「权限检测」页：检测 LSPosed 模块加载与 Root 权限；底部有「刷新」按钮。
3. 点「下一步（进入设置）」进入主设置界面；之后打开 App 会直接进入设置界面。

## 安装 / 升级

1. 覆盖安装 `islandstretch.apk`（同一 debug 签名，可覆盖 1.0）。
2. 在 LSPosed 管理器中启用「IslandStretch」，勾选作用域：**系统界面、系统界面插件、屏幕录制**（2.0 新增第三项，需要手动勾选）。
4. 点「重启系统界面（应用修改）」，并重新打开录屏应用（或重启手机）。

## 构建

`build.sh` 使用设备上的 Termux 工具链（`/data/local/tmp/termuxdl`）编译：

```sh
sh build.sh
```

产物：`islandstretch.apk`

签名用的是项目目录下的 `debug.jks`。该文件不随源码公开；本地没有时 `build.sh` 会自动生成一份，
因此自己编译出的 APK 与官方发布的 APK 签名不同，两者不能互相覆盖安装。

## 许可证与第三方来源

- 本项目以 **GNU General Public License v3.0**（GPL-3.0）发布，全文见 [LICENSE](LICENSE)。
- `LiquidGlassView.java`、`SegmentedNavBar.java` 中的液态玻璃着色器移植自
  [Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)（Apache License 2.0）。
- `stubs/` 下的 `de.robv.android.xposed` 是仅用于编译的 Xposed API 空实现，不打包进 APK。

## 语言

[中文](README.md) · [English](README_EN.md)
