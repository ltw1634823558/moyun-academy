# 墨韵算力录 · UI 规格文档

> 版本：v2.0（2026-11-20）｜引擎：Jetpack Compose（Android）｜设计分辨率：360×800dp
> 本文档为 UI 视觉体系**唯一权威**；实现代码见 `app/src/main/java/com/moyun/academy/ui/theme/` 与 `ui/components/GameComponents.kt`。

---

## 一、设计原则（结论先行）

**「宣纸为底、墨色为骨、朱砂点睛、描金显贵」**——国风书院气质，但按游戏 UI 的信息密度组织：

1. **一屏一主次**：每屏只有一个主 CTA（描金渐变），其余为墨色/描边次级动作。
2. **双编码**：所有状态信息 = 颜色 + 文字（领域标签、答对/答错横幅、败退遮罩），色盲友好。
3. **令牌驱动**：尺寸只用 4pt 栅格令牌（Spacing/形状/描边），禁止页面内随手写 `11.dp`。
4. **动效可降级**：全部动画受「减少动效」开关控制，关掉后信息不丢。

## 二、栅格与安全区

| 项 | 规格 | 依据 |
|---|---|---|
| 设计宽度 | 360dp | 主流 1080×2400 设备 3x 密度 |
| 栅格 | 4pt（所有间距/圆角为 2 或 4 的倍数） | 像素对齐，避免半像素模糊 |
| 页面水平内边距 | 16dp（Spacing.Lg） | 单边 16dp 双侧 32dp，正文行宽 ≈ 328dp ≈ 22 汉字，可读 |
| 卡片内边距 | 16dp（常规）/ 20dp（英雄卡） | 视觉重量递进 |
| 触控下限 | 48dp 高（按钮 `heightIn(min=48dp)`，入口按钮 56dp） | Android 无障碍准则 |
| 异形屏 | 跟随系统 insets（Compose 默认）；底部导航 80dp 避让手势区 | 真机（MIUI）验证 |

## 三、色彩令牌（`theme/Color.kt`）

### 3.1 品牌五色

| 令牌 | 色值 | 用途 |
|---|---|---|
| InkBlack 墨 | `#1F2A37` | 主文字 / 深色面板底 / PRIMARY 按钮 |
| InkSoft 淡墨 | `#3A4756` | 次级文字 |
| PaperWhite 宣纸 | `#F7F3EA` | 页面底 |
| PaperCard 卡面 | `#FFFDF8` | 卡片面（比页面亮一档） |
| Cinnabar 朱砂 | `#B03A3A` | 敌方 / 答错 / 危险 / 败退 |
| JadeGreen 碧 | `#2E8B6E` | 我方 / 答对 / 生命 / 成功 |
| Gold 描金 | `#C9A227` | 稀有度 / 奖励 / **主 CTA** |
| RageOrange | `#E07B39` | 怒气 / 临界警示 |
| MistGray 雾灰 | `#8C939C` | 禁用 / 占位 |

### 3.2 文字层级（墨分五色，收敛为三级）

| 层级 | 令牌 | 场景 |
|---|---|---|
| 浓墨 | TextPrimary = InkBlack | 标题、正文 |
| 重墨 | TextSecondary = InkSoft | 辅助说明 |
| 淡墨 | TextTertiary = MistGray | 弱提示、占位、页脚 |
| 深色面 | TextOnDark `#FFFDF8` / TextOnDarkDim `#B8C0CA` | 墨色面板上的两级文字 |

### 3.3 面层与线条

| 令牌 | 色值 | 用途 |
|---|---|---|
| SurfaceSunken | `#EDE6D8` | 进度条轨道、凹陷槽 |
| LineSoft | `#DDD2BE` | 宣纸面卡片描边（1dp 发丝线） |
| LineDark | `#3D4A5A` | 深色面描边 |

### 3.4 渐变（双端/三端色标）

| 令牌 | 色标 | 用途 |
|---|---|---|
| GoldGradient | `#E8C96A → #C9A227 → #A8841C` | 主 CTA、UR 徽章、统计卡顶线 |
| InkGradient | `#1F2A37 → #3A4756` | 英雄卡、战斗页背景 |
| JadeGradient | `#66BB9A → #2E8B6E` | 生命/成功 |
| CinnabarGradient | `#E57373 → #B03A3A` | 敌方头像、失败印章 |

### 3.5 领域色（D1–D8，设计方案第 21 节，不变）

蓝 `#3D6FB4` / 红 `#C0392B` / 青 `#2E8B96` / 紫 `#7E57C2` / 琥珀 `#C98A1B` / 绿 `#3E9B57` / 灰 `#6D737A` / 深红 `#8E2F3C`。
**规则：领域色只用于标签、进度条、题干卡描边；按钮和正文禁止用领域色。**

### 3.6 稀有度

| 档 | 主色 | 渐变（徽章/描边） |
|---|---|---|
| R | `#8C939C` | 单色 |
| SR | `#4A90D9` | `#7FB3E8 → #3A7BC0` |
| SSR | `#9B59B6` | `#BE86D9 → #7D3FA3` |
| UR | Gold | GoldGradient（浮雕金） |

## 四、字阶（`theme/Type.kt`，五档）

| 档 | 样式 | 字号/行高 | 用途 |
|---|---|---|---|
| Display | displayLarge Bold | 34/41sp | 英雄卡数字（待复习数） |
| Headline | headlineMedium Bold | 24/30sp | 结算标题、全屏标题 |
| Title | titleLarge SemiBold / titleMedium SemiBold | 20/26、16/22sp | 页头、区块内卡片标题 |
| Body | bodyLarge / bodyMedium | 16/22、14/20sp | 题干、正文 |
| Label | labelLarge/Medium/Small Medium | 14/19、12/16、11/15sp | 按钮、标签、辅助 |

行高 = 字号 × 1.3~1.4（标题 1.25）。字号缩放 90%~130% 时行高等比缩放（`scaledBy`）。**不引入自定义字体**（包体/授权），待定项见第九节。

## 五、形状 / 间距 / 描边 / 投影（`theme/DesignTokens.kt`）

| 令牌 | 值 | 用途 |
|---|---|---|
| MoyunShapes.Xs | 6dp | 徽章 |
| MoyunShapes.Sm | 10dp | 按钮、选项、输入框 |
| MoyunShapes.Md | 14dp | 卡片（PaperCard、题干卡、战斗卡） |
| MoyunShapes.Lg | 20dp | 英雄卡、敌人头像 |
| MoyunShapes.Pill | 50（胶囊） | 领域标签 |
| Spacing | 2/4/8/12/16/20/24/32dp | 全部间距 |
| Strokes.Hair/Accent/Strong | 1/2/3dp | 发丝描边 / 强调框 / 选中态 |
| Elevation.Card/Raised/Hero | 2/4/8dp | 常规卡 / 浮层 / 英雄卡 |

M3 `Shapes` 已同源映射（small=10 / medium=14 / large=20），Button、Dialog、Snackbar 自动跟随。

## 六、组件状态矩阵（`components/GameComponents.kt`）

### 6.1 MoyunButton 四态

| 态 | PRIMARY | GOLD | SECONDARY | DANGER |
|---|---|---|---|---|
| 常态 | 墨底白字 | 描金渐变墨字 | 透明底 + 灰描边 | 朱砂底白字 |
| 按下 | M3 ripple（全档统一） | 同左 | 同左 | 同左 |
| 禁用 | 灰底淡字，不可点 | 同左 | 灰描边淡字 | 灰底淡字 |
| 选中 | 金光描边 3dp | 墨框 3dp | 金底 14% + 金描边 2dp | 金描边 3dp |

用法约束：**每屏 GOLD 按钮 ≤ 2 个**（主页「开始战斗」「领取」；战斗页「怒气技」）；DANGER 仅用于十连抽与不可逆操作。

### 6.2 纸卡 PaperCard

宣纸卡面 + 1dp LineSoft 描边 + 2dp 投影；`selected` 时金描边 2dp；`dim` 时降透明（败退/禁用）。

### 6.3 状态条

- **HpBar**：10dp 胶囊，SurfaceSunken 轨道 + 双端渐变填充；≤30% 自动转朱砂（颜色双编码由数值文本兜底）。
- **RageBar**：6dp，满 100 时 GoldGradient + 金描边（可释放怒气技）。

### 6.4 徽章与标签

- RarityBadge：渐变底白字，6/2 留白。
- DomainTag：胶囊，领域色 13% 染底 + 35% 描边 + 领域色文字（文字可读性优先于色块）。

### 6.5 立绘占位

渐变三段 + 底部暗角 + 稀有度描边 2dp；UR/SSR 加对角高光条。后续换 AI 立绘不改布局。

## 七、关键界面规格

| 界面 | 要点 |
|---|---|
| 主页 | 墨色英雄卡（InkGradient + 顶部金线 2dp）+ 描金 CTA；区块标题 = 4×16dp 金短轴 + 标题（签名元素） |
| 战斗页 | InkGradient 全屏底；敌人区深色面板（LineDark 描边）；题干卡 2dp 领域色描边；选项选中金底 + 3dp 金框 |
| 结算页 | 印章式标题（放大淡入，可降级）；统计卡 = 深色面 + 顶部金线 + 数值/标签两级；主 CTA 描金 |
| 抽卡页 | 单抽 GOLD / 十连 DANGER；结果卡按稀有度渐变描边 |

## 八、多分辨率与无障碍

- **字号缩放 90~130%** 全局生效（设置页）；**高对比度**模式：正文纯黑、描边加深（Theme 内建）。
- **横屏/大屏**：单列滚动 + 限宽（现状即如此，见验收清单「平板双栏」待定项）。
- **无障碍**：触控 ≥48dp；血条/怒气/倒计时带 `progressBarRangeInfo` + contentDescription；名士卡 `mergeDescendants` 合并播报；反馈横幅 `liveRegion=Polite`；按钮/开关均有 contentDescription。色弱：全部状态双编码。

## 九、已确认 vs 待定

**已确认（本版锁定，非明确要求不得改动）**：第三~六节全部令牌与状态矩阵、签名元素（金短轴标题 / 英雄卡顶部金线 / 统计卡顶线）。

**待定**：

| 项 | 说明 |
|---|---|
| 标题字体（思源宋体） | 需引入字体资源（~8MB），涉及包体与授权，暂用系统默认 + Bold |
| AI 立绘替换占位渐变 | 结构已预留（paletteSeed 换图不改代码） |
| 平板双栏 | 当前单列滚动 |
| ~~底部导航图标风格~~ | ✅ v2.1 已完成：自绘「墨韵线性」14 枚，见第十一节 |

## 十、落地映射

| 规格 | 代码位置 |
|---|---|
| 色彩/字阶/形状令牌 | `ui/theme/Color.kt`、`Type.kt`、`DesignTokens.kt`、`Theme.kt` |
| 组件库（按钮/纸卡/状态条/徽章/立绘/战斗卡） | `ui/components/GameComponents.kt` |
| 页面应用 | `ui/home`、`ui/battle`、`ui/result`、`ui/gacha`（其余页面经 M3 Shapes/Typography 自动继承） |

—— 银橙AI（游戏 UI 设计师）· 2026-11-20

---

## 十一、v2.1 新中式奢雅升级（2026-11-20 晚）

> 风格门类：新中式奢雅（黛青 + 描金 + 线性）。参考该门类的**配色逻辑与装饰语言**做原创演绎，不复刻任何已上线游戏的版式与资产。

### 11.1 黛青色系（深色面板主色，替代灰蓝墨）

| 令牌 | 色值 | 用途 |
|---|---|---|
| DaiInk 黛青 | `#22383C` | 深色页底（战斗/抽卡/结算/导航栏） |
| DaiInkSoft | `#2E4A4E` | 深色面板/深色卡 |
| DaiInkLine | `#3E5A5E` | 深色面描边（= LineDark） |

`SurfaceDeep` / `InkGradient` 已指向黛青系——比灰蓝更绿一档，与描金互补，是奢雅国风的底色基因。

### 11.2 图标家族「墨韵线性」（`theme/Icons.kt`，14 枚，全量替换 Material 内置图标）

**家族同源五要素**（缺一即破坏家族感）：

| 要素 | 规格 |
|---|---|
| 线宽 | 1.8f（24dp 网格），StrokeCap/Join 全 Round |
| 透视 | 正视平面，无立体投影 |
| 圆角 | 无尖角，转角一律圆接头 |
| 留白率 | 图形占网格约 83%（四周各留 ~2dp） |
| 光源 | 无（纯线性，不高光） |

**命名清单**（语义 → 造型）：Learn 毛笔 / Team 双人 / Gacha 礼盒 / Stats 简牍 / Settings 罗盘 / Formation 令旗 / Codex 书卷 / Practice 靶心 / WrongBook 叹号书 / Flame 火焰 / Refresh 循环箭 / Back 回头箭 / Check 圆勾 / RadioOff 空心圆 / CheckCircle 圆勾环。

造型全部原创（毛笔=笔杆+笔箍+笔锋双曲线；简牍=三根简条+上下编绳；罗盘=外圈+指针菱形）。**尺寸阶梯**：当前 24dp 单档（导航/按钮），32dp 档如需放大必须重绘简化，禁止大图缩小。

### 11.3 装饰组件（`components/Ornaments.kt`）

| 组件 | 规格 | 用途 |
|---|---|---|
| GoldCornerFrame | L 形金角 14dp 长 / 2dp 宽，四角对称，半线宽内缩 | 英雄卡、题干卡、深色面板（奢雅签名） |
| SealStamp | 圆角方框 + 单词，描金/朱砂双态 | 结算印章式标记 |
| GoldHairline | 1dp 两端淡出金线 | 区块分割 |
| DaiPanel | 黛青面板 + 黛青描边 + 可选金角 | 深色场景卡片底座 |

### 11.4 底部导航（v2.1）

黛青底（DaiInk）+ 描金选中态（GoldLight 图标/文字 + Gold 18% 指示器）+ 自绘线性图标；未选中 TextOnDarkDim。禁止回退到 M3 默认紫灰导航。

### 11.5 v2.1 状态

已落地：图标家族全量替换（导航 5 + 入口 6 + 战斗/抽卡/统计/编队 8 处）、黛青深色系、英雄卡/题干卡金角饰、导航栏重做。
真机验收：主页/战斗/结算三屏截图确认。172 单测全绿。

## 十二、v2.2 环境与特效素材（2026-11-20 晚）

| 素材 | 文件 | 规格 | 用途 |
|---|---|---|---|
| 战斗背景 | `bg_battle_daiin.jpg` | 900×1249 JPG 129KB，黛青水墨山水+飞檐+金尘 | 战斗页全屏；下 35% 代码压暗保证 UI 可读 |
| 宣纸纹理 | `texture_paper.jpg` | 512×512 JPG 15KB，低对比纤维 | 全局浅色页底纹（alpha 0.6），深色页自绘背景覆盖 |
| 金光特效 | `fx_gold_burst.png` | 256×256 真透明 PNG 150KB，亮度键控转 alpha | 抽卡揭示脉冲（GoldBurstReveal：scale 1.12 + 缓转 8°，减少动效降级静态） |

**管线**：裁「AI 生成」水印带（底 7.5%）→ 方裁/缩 → JPG（纹理/背景）或亮度键控 PNG（发光贴图）。
**发光贴图原则**：AI 出的"透明底"常是深色实底 → 入库时按亮度键控（RGB 最大值作 alpha）转真透明，加色发光标准做法。
**组件**：`BattleBackdrop`（图+压暗渐变+回退黛青）、`GoldBurstReveal`（脉冲光晕，reduceMotion 降级）。

### 12.1 v2.2b 全页背景覆盖（2026-11-20 20:35）

| 页面 | 背景素材 | 要点 |
|---|---|---|
| 结算页 | `bg_result_dawn.jpg` 202KB | 金霞破晓山水；统计卡底加深至 `#E6202E2C`、标题加黑影（叠亮天可读） |
| 抽卡页 | `bg_gacha_star.jpg` 136KB | 星河金环 + 卷轴/玉佩/丝带剪影（结缘意象） |
| 全部浅色页 | `bg_light_mist.jpg` 60KB | 宣纸 + 远山雾影一体（替代原 texture_paper，alpha 0.85） |

`SceneBackdrop(imageRes)` 泛化：一张竖图 + 下 35% 压暗渐变 + 图缺失回退黛青，战斗/结算/抽卡三页共用。
**对比度规则**：场景图亮部会透过半透明卡 → 叠在图上的统计卡底不透明度 ≥ 0.9；标题叠亮区必须带文字阴影。
