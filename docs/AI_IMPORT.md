# 实验性：离线 AI 摄入导入

> 状态：Experimental v1（协议 `schema_version: 1`）。不改变数据库 schema（仍为 2），
> 导入仍使用现有 `entries` 快照表。App 不调用 AI、不申请任何联网权限。

## 1. 定位与边界

Kioku Intake 的「AI 摄入导入」参考 Kioku Ledger 的离线 AI 账单导入：外部大模型
（DeepSeek / Gemini / ChatGPT 等）只负责把饮食记录文字、餐食描述或照片整理成
JSON；Kioku Intake 本地负责提取信封、逐条校验、草稿预览，经用户确认后才写入摄入。

- App 自身**不内置模型、不发网络请求、不声明 `INTERNET`**。提示词由用户复制到
  剪贴板后自行发送给外部模型。
- 每条记录是一份**摄入快照**（`IntakeEntry`：日期、餐次、食物名、份量描述、份数、
  每份营养），和手动添加的摄入完全同一套模型与汇总；不会写入/修改食物库，也不会
  自动新建自定义食物。
- 营养值均按**每份**填写，实际摄入合计 = 每份值 × `servings`。`expected_kcal` 对账
  与疑似重复都只提示，不阻断入库。
- 逐条判定：非法行只进入「待补全」，同批合法行仍可勾选、导入。
- v0.7 的协议包含完整的五项营养（能量、蛋白质、碳水、脂肪、钠 mg）；没有备注、
  纤维、品牌等额外持久字段。未定义的附加键只作灰字「已忽略」提示。

## 2. 用户流程

入口：**设置 → AI 摄入导入 · 实验性**（位于 Language 与 About 之间）。

1. **复制 AI 解析提示词**：弹窗内选择要注入的本地上下文，默认勾选「当前日期」与
   「内置参考食物」，「自定义食物」默认不勾选。提示词写入系统剪贴板，由用户检查后
   发给外部模型。
2. 把提示词 + 饮食记录文字 / 餐食描述 / 标签或餐盘照片交给外部模型。
3. 把模型输出带回：
   - **系统分享**（推荐）：在外部 App 分享 → Kioku Intake（`ACTION_SEND` +
     `text/plain`）。Activity 为 `singleTop`；App 已在前台时由 `onNewIntent` 接收并
     替换当前 AI 草稿；冷启动也能接收。
   - **从剪贴板导入**：复制外部 AI 输出后点击此按钮。只读取当前主 clip，不监听
     剪贴板变化。
   - **导入 AI JSON / TXT 文件**：SAF `ACTION_OPEN_DOCUMENT`，按 UTF-8 读入，支持
     `.json` / `.txt`；上限 2,000,000 字符，超过以协议上限拒绝。
4. 四个入口都走同一个 `AiImport.parse`；解析成功后进入「AI 摄入导入」预览页。
   语法/信封失败只弹通用错误，不写入任何记录。

## 3. 提示词与上下文

- 提示词按 App 当前语言生成（中文 / English），要求只输出一个 ` ```json ` 围栏块，
  固定 schema，禁止添加未定义字段。
- 可注入的本地信息只有三类：
  - 当前日期（`LocalDate.now()` ISO 日期）；
  - 内置参考食物：24 项的名称、每份份量、每份 kcal / 蛋白质 / 碳水 / 脂肪 / 钠；
  - 自定义食物：名称、每份份量、每份营养（可能含私人名称，因此默认不注入）。
- 不注入历史摄入、每日计划目标、数据库内容、设备标识或任何凭据。提示词只进入
  系统剪贴板；用户应在发送前检查。提示词不会写入日志、数据库或文件。
- 提示词明确要求：按实际摄入的独立食物拆条；营养值按每份；`servings` 为实际份数；
  不编造日期/餐次；营养可合理估算；无法确定的必填值应填 null，由本地拒绝并人工补全。

## 4. JSON 信封（schema_version: 1）

```json
{
  "schema_version": 1,
  "source": "meal-text",
  "expected_kcal": "760",
  "records": [
    {
      "date": "2026-12-25",
      "meal": "breakfast",
      "food": "燕麦拿铁",
      "serving": "1杯（300 ml）",
      "servings": "1",
      "kcal": "180",
      "protein_g": "9",
      "carbs_g": "18",
      "fat_g": "7",
      "sodium_mg": "110"
    }
  ]
}
```

### 顶层

| 字段 | 规则 |
| :--- | :--- |
| `schema_version` | 必填整数 `1`；缺失 / 非数字 / 其他数字拒绝整批 |
| `source` | 可选字符串，仅预览展示；trim 后截到 120 字符 |
| `expected_kcal` | 可选字符串或 JSON 数字；只有非负有限数参与对账，不阻断 |
| `records` | 必填非空数组；缺失 / 类型错 / 空数组有独立错误 |

### 单条字段

所有字段必填；营养数值与 `servings` 接受 JSON 字符串或数字（字符串 trim，最多两位
小数），日期/餐次/食物名/份量必须是字符串。

| 字段 | 规则 |
| :--- | :--- |
| `date` | 严格 `YYYY-MM-DD` 合法日历日期（`2026-02-30` 拒绝）；不默认今天 |
| `meal` | 仅 `breakfast` / `lunch` / `dinner` / `snack`（trim 后不区分大小写） |
| `food` | trim 后 1–60 字符 |
| `serving` | trim 后 1–30 字符 |
| `servings` | 复用 `IntakeRules.parseQuantity`：0.01–50，最多四位小数（支持反算克重/小单位） |
| `kcal` | 每份 0–5000，最多两位小数（沿用自定义食物规则） |
| `protein_g` / `carbs_g` / `fat_g` | 每份各 0–1000 g，最多两位小数 |
| `sodium_mg` | 每份 0–50000 mg，最多两位小数 |

逐行一次收集全部原因：缺少必填项、值无效（含范围/小数位/类型）、不支持的餐次、行不是
JSON 对象。`AiImport.recordFromText` 用同一校验处理本地编辑结果。

### 宽松信封、严格 JSON

`extractObject` 依次尝试整段、Markdown 围栏内容、去掉围栏后的文本、逐个配对的花括号
片段；能处理 BOM、前后说明文字。JSON 本体用无依赖 RFC 8259 parser：拒绝尾逗号、注释、
单引号、未转义控制字符；输出宽松只限于「找到信封」这一层，不修复语法。

### 对账与疑似重复（均不阻断）

- `expected_kcal`：与所有**可解析**行的 `kcal × servings` 之和比较（包括被拒绝但营养与
  份数仍可解析的行）；绝对差 > 0.01 显示 `errorContainer` 警告，仍可导入所选行。
- 疑似重复：`(epochDay, meal, NFKC+小写+空白归一后的 food, servings, kcal/份)` 与本地
  所有已有摄入快照比较；命中显示「疑似重复」角标，仍默认勾选，由用户决定跳过。
- 对账/重复只提示，不写任何字段；本地编辑后重新计算重复角标与合计。

## 5. 预览与编辑

- 唯一 `primaryContainer` hero：`N ready to import` / `N need completion`，以及可选
  `source`；有 `expected_kcal` 不一致时，下方显示 `errorContainer` 对账警告。
- **可导入**：默认全选；每行可开关（单击开关，48dp 触达），提供「全选可导入 / 全部取消」；
  卡片显示餐次/日期、食物名、总数 kcal、最终摄入量（如 `35 g · ×0.35`；能从份量描述
  解析 g/ml 时优先前置最终量，否则回退倍率 × 份量）、合计的蛋白质/碳水/脂肪/钠、
  疑似重复角标、已忽略字段与「调整 AI 记录」。
- **待补全**：不进入批量导入，无勾选开关；显示可用食物名/日期/餐次、每条拒绝原因与
  「补全记录」。
- 「调整 AI 记录 / 补全记录」共用有限高度的可滚动表单：日期、餐次选择、食物名、份量
  描述、份数、每份 kcal / 蛋白质 / 碳水 / 脂肪 / 钠；预填已解析的合法/原始文本（缺失项
  留空，不默认今天或猜值）。单次保存必须让该行通过全部校验；否则弹窗保持打开并在下方
  列出全部原因。成功后更新草稿，补全的行自动参与勾选；返回/取消保留原草稿。
- 选择、编辑、滚动位置在弹窗返回后保留；Activity 级 `AiImportSession` 不落盘。

## 6. 批量入库

1. 仅处理「合法 + 已勾选」；0 行时按钮提示没有可导入记录。
2. 确认弹窗显示条数；确认后在**单个 SQLite 事务**（`IntakeStore.insertEntries`）中逐行
   `insertOrThrow`，任何异常整批回滚，摄入记录保持原样并提示失败。
3. 每行转成 `IntakeEntry` 快照：`foodId=null`、`foodKey=null`、`foodName=r.food`、
   `serving=r.serving`、`quantity=r.servings`、`unit=Nutrition(...)`；不修改食物库。
   顺序由递增 `created_at` 保持；同一批/同毫秒稳定。
4. 成功后清空草稿、返回 Home；若批次包含今天则显示今天，否则显示批次首条记录日期；
   完成弹窗显示导入条数。重复导入风险由预览重复角标提示，不做导入指纹去重。
5. v0.7 没有自动 JSON 备份/导入历史（Intake 尚无备份设施）；事务回滚保证不会半批写入，
   成功后可到 Home / Editor 再调整或删除。

## 7. 安全与隐私

- Manifest 不声明 `INTERNET` 或任何权限；`aapt2 dump permissions` 只有 package 行。
- App 无 AI SDK、无 HTTP 客户端、无后台服务、无遥测。系统分享只是把 `EXTRA_TEXT`
  交给本 Activity；代码不记录该文本或主题。
- Prompt 只包含用户勾选的本地信息；剪贴板内容可能被系统、输入法或其他 App 看到，
  自定义食物默认不注入。分享文本与导入 JSON 只在本机内存中解析，不写日志/数据库。
- 文件经 SAF 只读一次为文本，不复制到 App 私有目录；文件引用不持久化。输入上限
  2,000,000 字符，超限返回 `ai_err_too_large`，不崩溃。
- 会话（草稿/勾选/滚动）只保存在 Activity 内存；进程被回收后重新进入默认 Home，
  已入库数据仍在 SQLite。屏幕旋转由 `configChanges` 保持。

## 8. 实现地图

| 文件 | 职责 |
| :--- | :--- |
| `AiImport.kt` | 纯 Kotlin：严格 JSON、宽松信封、逐字段校验、编辑重验、对账/重复、Prompt builder |
| `AiImportPage.kt` | Prompt 上下文弹窗、Settings 区块、预览/选择/编辑/补全/确认/事务入库 |
| `IntakeStore.kt` | `allEntries()` 只读重复检测；`insertEntries()` 单事务批量插入 |
| `MainActivity.kt` | `Screen.AI_IMPORT`、`singleTop` + ACTION_SEND/onNewIntent、SAF 文件选择与回传 |
| `SettingsPage.kt` | Language 与 About 之间的实验性 AI 区块 |
| `Dialogs.kt` | `MdDialog` 支持内容显式请求有限高度（AI 行编辑器滚动视口） |
| `L.kt` | 新增 `ai_*` 中英文案（249/249 key；无第二人称/感叹号/emoji） |
| `tools/IntakeTest.kt` / `tools/test_intake.ps1` | 新增 AI 纯逻辑回归；脚本同时编译 `L.kt` / `AiImport.kt` |

## 9. 验证摘要

- `tools/test_intake.ps1` **86 passed**（既有55 + AI 31）：fence/prose 解析、字符串/数字混用、
  缩放总量、逐字段收集、NOT_OBJECT、编辑重验、严格 JSON 拒绝、信封错误码、期望能量、
  疑似重复、中文/英文 Prompt 上下文开关。
- 模拟器最终 APK 实测：Settings 区块与 Prompt 弹窗/三个开关；复制 Prompt 后剪贴板读到的是
  Prompt（导入报 no JSON 而非空剪贴板）；剪贴板错误路径；SAF `.json` 文件入口；
  `ACTION_SEND` 前台 `onNewIntent` 与冷启动；2 合法+1 缺 sodium 草稿；取消勾选/全选；
  补全 sodium=90 后自动选中为 3；确认事务导入 3 条；Home 显示 **760 kcal / 蛋白质55g /
  碳水66g / 脂肪31g / 钠770mg / 3 entries**；重新分享同信封命中疑似重复；期望能量
  不等的非阻断警告。截图见 `shots/v07_*.png`。
- 详细记录：[VERIFICATION.md](VERIFICATION.md)。

## 10. 已知限制

- 营养值可由外部模型估算，准确性取决于输入与模型；预览/编辑/确认是必要步骤。本功能
  不提供医疗建议或个体化处方。
- 只导入摄入快照，不创建食物库条目，也不关联已有食物；导入的条目在 Editor 中作为快照
  重新编辑/删除。
- 没有导入历史、自动备份、撤销或跨批次指纹去重；重复仅做启发式提示。`source` 仅作展示。
- 仅 `text/plain` 分享与本机 `.json`/`.txt` UTF-8 文件；不支持直接分享图片文件（图片可先
  交给外部模型转成 JSON）、PDF、压缩包或非 UTF-8 编码。
- 未对多厂商分享面板 / 文件选择器做专项适配；验证环境为 Android 17 x86_64 模拟器与
  部署后的实体 PLZ110 Android 16 启动确认。
