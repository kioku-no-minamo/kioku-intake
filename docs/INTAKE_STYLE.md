# kioku-intake · Agent 风格约束

> 给开发 **kioku-intake** 的 agent。**只谈风格**：界面、组件、颜色、字体、动效、文案。
> 完整规范：[M3E_NOTES.md](M3E_NOTES.md)（强制）· [COPY_STYLE.md](COPY_STYLE.md) · 共享设计内核：`../src/com/kiokunominamo/design/`
>
> **Material 3 Expressive（M3E）是强制规范，不是灵感板。** 与 Kioku Ledger 使用同一套设计语言；本文件是 intake 的最短约束，冲突时以完整规范 + 共享源码为准。

## 总则

- **每屏只允许一个 `primaryContainer` hero**。先回答「这一屏的主结论是谁」——今日摄入、某餐确认、当日计划等；一屏只有一个主结论。
- 只用 `kioku-design` 的 `Space` / `Size` / `Shape` / `TypeRole` / `Colors` / `StateLayer` / `M3ESpring` 及其规则。**不要另建一套 token、色板、字阶或弹簧数值**；不要改共享 seed、色阶、AMOLED 值。intake 专属内容（如营养素语义色）作为 App 扩展，不覆盖 `Colors` 角色。
- OCR、识别结果、计划、图表等新界面同样适用 M3E；不要因为是新功能就退回默认 Android / Material 基线样式。
- **M3E 不是「所有卡 48、所有标题 700」**：层级来自受控的差异——一个 hero、少量 tonal 卡、克制的分组与留白。

## 1. 层级与形状

- **hero**：`primaryContainer`，非对称圆角 `[XXL, XXL, L, XXL]`（TL/TR/BR/BL）或 `32/16`；`clipToOutline = true`。
- **辅助结论 / 工具卡**：`secondaryContainer` 或 `tertiaryContainer` tonal 卡，`XLPlus 32`；不要每张卡都用同一种 surface。
- **中性分组卡**：`surfaceContainerLow` + `XL 28`，内部嵌 `surfaceContainerHigh` + `L 16` 的明细面板 / 分段行。靠容器层级，不靠细线堆叠。
- **section 标题**：primary `4×20dp` 竖条 + `TitleLarge` 22sp emphasized；右侧可带计数。子标题才用 `TitleMedium` / `TitleSmall` 700。
- 组内 8–12dp，组间 24–32dp；Chip 未选 `M 12` / 选中 `FULL`；Dialog / BottomSheet `XL 28`。

## 2. 字体

- **字号只来自 `TypeRole.*`**；禁止裸字号（13f / 15f / 16sp 等），不要靠 `snap()` 兜底代替选对角色。
- M3E emphasized：Display / Headline / TitleLarge（≥22sp）用 **500**；TitleMedium / TitleSmall / Label*（<22sp）用 **700**；Body emphasized 用 **500**。不要一律 700。
- 字体族沿用 **Roboto + Noto Sans SC / Noto Sans JP**（400 / 500 / 700），不引入第二套展示字体；正文里不要用品牌明朝 / 装饰字体。
- 大数字（热量、克数、百分比）按角色字号 + 自动缩字，不能溢出；不要用超大裸字号压过 hero。

## 3. 颜色与外观

- **只用 `Colors` 角色 + `withAlpha` / `mix` / `StateLayer.*`**；除透明 / 遮罩外不写字面色值，不新建平行色板。
- Hero = `primaryContainer`；选中 / 支持 = `secondaryContainer`；真正不同的辅助结论 = `tertiaryContainer`；中性数据表 / 分组 = surfaceContainer 阶梯。
- 成功状态用当前容器 on 色的 **10% 状态层 + 勾**，不要再叠实心 `secondaryContainer`；失败 / 超标才用 `errorContainer` / `onErrorContainer`。
- **选中必须同时有非颜色线索**：check、filled icon、3dp 指示条或形状变化。颜色不能是唯一状态信号。
- 外观行为沿用共享 `Appearance` / `ThemeResolver`：7 套 `ThemePreset`（Kioku 默认 / Sakura / Matcha / Ocean / Amber / Lavender / Graphite）、Dynamic Color（API 31+ 默认开，关闭或不可用时用预设）、`ColorMode`（system 默认 / light / dark）、AMOLED Dark Mode（默认关，仅深色生效）。不要另设色板或色彩模式。
- 营养语义色（protein / carbs / fat 等）只能作为 intake 扩展色：走同一低彩度 tonal 语言，让 primary / secondary / tertiary 继续承担主结论；不要使用高饱和彩虹色或红灯式红绿黄。
- 浅色、深色、至少 Kioku + 一个其他预设都要检查对比度；大面积浅色卡片上不要放低对比小字。

## 4. 组件

- **列表**：expressive list，行间 2dp，外端 16dp / 内角 4dp；行高 56 / 72dp，触达 ≥48dp；选中 `secondaryContainer` + 非颜色线索。
- **按钮**：40dp 高、FULL、`LabelLarge` 700、前置图标 20dp、按压 scale 0.97；Filled / Tonal / Outlined / Text 四种。互斥选择才用 connected button group（组内 2dp、外端 FULL / 内角 8、选中项变 FULL 胶囊）；不要拿它放一行连续动作。
- **输入**：M3E full-round 输入框；不要基线 4dp 方框。Chip 选中变 FULL + 勾。
- **FAB**：56dp、`primaryContainer`、`L 16`，按压 morph 到 `LPlus 20`；不要用默认 elevation 圆 FAB。
- **顶栏**：大标题 `DisplaySmall` 500，收起 `TitleLarge` 500；副标题 `TitleMedium` 500。**底栏**：64dp，指示器 56×32，active filled icon + `secondary` 700 label。
- **Dialog / sheet**：28dp，标题 `HeadlineSmall` 500 / `TitleLarge`；动作 `LabelLarge` 700。
- **图标**：Material Symbols Rounded，`wght=500`；未选 / 普通用 outline，选中 / 激活用 `FILL=1`。不混用旧 Material Icons、不手写图标路径、不用 emoji 当图标。图标按钮触达 ≥48dp 且必须有 `contentDescription`。
- **图表**：沿用同一语言——圆角柱 / 胶囊、厚环保留中心主数字、低对比网格、颜色只取 `Colors` 或营养扩展色；不要高饱和彩虹、3D、重阴影。必须有数字 / 图例 / 直接标注，不只靠颜色；入场用共享弹簧。
- **品牌**：Kioku 母题是 **Kioku Drop · 一滴 · 二重波**（一滴落在水面、两圈涟漪，靛蓝→水青，无文字、无货币符号）。intake 的图标 / 插画 / 空状态水印在同一几何与配色逻辑内发展，可加入营养语义，但不要另起一套画风。

## 5. 动效

- **只用共享 `M3ESpring` 的曲线与 token**（`SpringCurve` / `SpringSpec`）；Android 侧按 Ledger 的 `MotionSpec` / `SpringValue` 语义驱动。**不得用固定 duration / cubic-bezier 表达主过渡**，不引入 AndroidX DynamicAnimation。
- **spatial**（位置 / 尺寸 / 旋转 / 圆角 / 形状）可轻微过冲；**effects**（alpha / 颜色 / elevation）ζ=1，永不过冲。不要把 alpha 交给 spatial。
- 默认用 expressive；按压用 fast spatial；Dialog / sheet / 页面切换 / 图表 reveal 语义与 Ledger 相同。新的过渡先取消旧动画；系统关闭动画时直接落终态。
- 不做装饰性无限动画；循环动画只能用于真实的「进行中 / 识别中」状态，并允许减少动态效果时静止。

## 6. 文案

- 按 [COPY_STYLE.md](COPY_STYLE.md)：**去人称、硬核、克制、术语化**。不出现「你 / 您 / you / your」；操作提示用动词短语（「点击 + 新建记录」/ `Tap + to create one`）。
- 短句、名词化、一句一个信息；超过 30 字（英文 18 词）就拆。中文用「，」「。」「；」，英文用句点；**不用感叹号、不用 emoji 当文案**。
- 不卖萌、不自我评价、不用营销词、不承诺未实现的能力；健康 / 营养文案**不做医疗效果承诺，不制造焦虑，不用恐吓式措辞**。
- 错误陈述事实，不指责用户：「摄入量无效」/ `Invalid intake`。OCR 结果不确定时如实说明（「识别到 3 项，2 项需确认」），不假装确定。
- 术语内部统一：固定一份 intake 词表（如 `intake` / `meal` / `nutrient` / `plan`、中文「摄入 / 餐次 / 营养素 / 计划」），同一概念不要混用多个词。
- 品牌名不翻译（`Kioku`、`kioku-intake`、`kioku-no-minamo`）；中文与英文 / 数字之间留一个空格；英文标签句首大写（非 Title Case）；占位符用 `%1$d` 形式，各语顺序一致。
- 若沿用 Ledger 的多语体系（zh / en / ja / la），各语表齐平、句数对应、信息一一对应；la 按 COPY_STYLE 的彩蛋语气写。

## 7. 提交前自检

- [ ] 这一屏唯一的 `primaryContainer` hero 是谁？有没有和它抢重量的卡？
- [ ] 大标题是 500、标签 / 按钮是 700 吗？有没有裸字号或到处 700？
- [ ] 是否用了 28 / 32 / 48 的形状层级，而不是全 16 / 全 48？
- [ ] 颜色是否只来自 `Colors`？选中态是否有非颜色线索？营养扩展色有没有抢主结论？
- [ ] 浅色 / 深色 / 至少一个预设 + AMOLED 都看过对比度了吗？
- [ ] alpha / 颜色是否只用 effects 弹簧？有没有固定 duration 的主过渡？
- [ ] 图标是否 Rounded、active FILL、触达 ≥48dp、有 contentDescription？
- [ ] 文案是否无 you/your、你/您、感叹号、emoji？多语是否齐平？
