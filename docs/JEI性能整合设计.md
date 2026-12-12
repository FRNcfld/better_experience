# JEI 性能整合设计：FastJEI + jei_commands → better_experience

> 状态：**待确认**（确认后分阶段写代码）
> 目标环境：MC 1.20.1 / Forge 47.4.23 / **JEI 15.75.0.244**（整合包已锁定）
> 作者备注：本文所有结论都来自对 jar 的反编译与实测日志，不含猜测；推测项单独标注「待验证」。

---

## 0. 一句话

把「进世界后 JEI 的一次性成本」压到最低——**后台加载 JEI** + **不生成两族合成配方** + **可观测计时**——全部合入 `better_experience`，用 `[jei]` 配置节控制；命令、可见性规则、鬼配方、JEED 页、配方排序等非性能功能**一律不搬**。

---

## 1. 现状事实（已核对）

### 1.1 两个 mod 各管一半，而且都不完整

| | 对 JEI 15.75.0.244 实际生效的东西 | 缺口 |
|---|---|---|
| **FastJEI 2.5** | gen4 六件：`JeiStarterMixin`、`PluginCallerMixin`、`RuntimeEventSubscriptionsMixin`（异步启动）、`ElementSearchMixin`、`ElementPrefixParserAccessor`、`ErrorUtilMixin` | **不做配方裁剪**：它的铁砧/砂轮 mixin 只在 gen1–gen3（JEI ≤ 15.24 世代），.244 走 gen4，没有这两族 |
| **jei_commands 2.9.229** | 命令 `/jeiitemr` 等、物品可见性规则、鬼配方、铁砧页代理、JEED 代理 | **唯一性能点已死**：`AnvilRecipeMakerMixin`（跳过书附魔配方）被自带 MixinGate 以「`getBookEnchantmentRecipes` 签名变化」禁用；鬼配方 `RecipeGuiLayoutsGhostMixin` 漏 gate，12-07 / 12-12 两次 `NoSuchMethodError` 崩溃 |

**结论**：真正互不重叠的互补点只有两个——「异步启动」在 FastJEI，「配方裁剪」在 jei_commands（但已失效）。

### 1.2 JEI .244 的相关内部结构（反编译确认）

```
AnvilRecipeMaker (mezz.jei.library.plugins.vanilla.anvil)
  public  List<IJeiAnvilRecipe> getAnvilRecipes()
  private Stream<IJeiAnvilRecipe> getBookEnchantmentRecipes()          ← 书附魔（裁剪点 A）
  private Stream<IJeiAnvilRecipe> getRepairRecipes()                   ← 修理（裁剪点 B）

GrindstoneRecipeMaker (mezz.jei.library.plugins.vanilla.grindstone)
  public  static List<IJeiGrindstoneRecipe> getGrindstoneRecipes(...)
  private static Stream<...> getDisenchantRecipes(...)                 ← 祛魔（裁剪点 C）
  private static Stream<...> getRepairRecipes(...)                     ← 修理（裁剪点 D）

JeiStarter (mezz.jei.library.startup)
  public void start()        ← 异步启动的入口
  public void stop()
  private void verifyClientRecipes(Minecraft)
```

### 1.3 成本量级

- FastJEI 配置注释给的数字：一个 425 附魔的包，JEI 会生成 **约 18.2 万条铁砧配方 + 46.5 万条砂轮配方**，约 15 秒启动时间，且这部分配方常驻内存与索引。
- 本包附魔数量更多（Apotheosis 7.4.8 + AMR 8.0.1 + L2H 词条），**只会更大**；实际数量用验收清单里的计时日志量出来。

---

## 2. 目标 / 非目标

**目标**
1. 进入世界后 JEI 不再冻结客户端：插件加载与配方注册移到后台线程，主线程只做必须的交接。
2. 不再生成书附魔 / 祛魔 / 修理这类合成配方，节省启动时间与常驻内存。
3. 所有优化有 `[jei]` 配置项可关；关掉后等同 JEI 原版行为。
4. 全程可观测：每个阶段耗时写日志（默认关）。

**非目标（明确不做）**
- 不搬 `/jeiitemr` 等命令、不搬可见性规则、不搬鬼配方、不搬铁砧页代理、不搬 JEED 页。
- 不实现跨 JEI 版本的「多代兼容」——本包 JEI 锁 15.75.0.244，只按这一版写死探测。
- 不改 JEI 配方内容语义（除上述合成配方外，不隐藏/不新增/不排序）。

---

## 3. 架构

```
com.frnc.better_experience.jei
├─ JeiPerf                    // 开关读取、计时器、日志；所有 mixin 的唯一判断入口
├─ AsyncJeiStart              // 后台加载状态机：launch / onRenderThread / cancelAndWait / 同步回退
├─ JeiGate                    // 启动时探测 JEI 类/方法签名；不匹配则整体禁用并 WARN 一次
└─ JeiPerfMixinPlugin         // 可选：Mixin 插件，在 apply 阶段做 gate（比运行时判断更早）

com.frnc.better_experience.mixin.jei
├─ JeiStarterMixin            // @Mixin(JeiStarter) 改 start()：后台跑原逻辑
├─ PluginCallerMixin          // 白名单插件（kubejs:jei / spore:jei_plugin）回主线程
├─ RuntimeEventSubscriptionsMixin  // 运行时订阅交接回主线程
├─ AnvilRecipeMakerMixin      // 裁剪 A/B
└─ GrindstoneRecipeMakerMixin // 裁剪 C/D
```

配置项加在现有的 `BetterExperienceClientConfig`（CLIENT 类型）里，新增 `[jei]` 小节，完全沿用该类现有的「static 块 push/pop 分节 + 同名运行时字段 + onLoad 读取」写法。

---

## 4. 实现要点

### 4.1 异步启动（长：FastJEI）

- **注入点**：`JeiStarter#start()` HEAD，`cancellable = true`。
- 流程：
  1. `asyncStart = false` 或 `JeiGate` 失败 → 不拦截，走原逻辑。
  2. 否则在 `AsyncJeiStart` 的后台线程执行原 `start()` 的全部内容（`ci.cancel()` 后手动调用原始逻辑，或用一个 `@WrapOperation` 包整个方法体）。
  3. 其中「必须回主线程」的三类调用用线程桥接：
     - `PluginCaller.callOnPlugins(...)`：只有白名单插件在 render thread 上执行，其余在后台；
     - `RuntimeRegistration` / `IJeiRuntime` 的 send/set：投递到 `Minecraft.getInstance().execute(...)` 并等待完成；
     - `verifyClientRecipes`：同样投递主线程。
  4. 完成后设 `running = true`；`running` 字段同时被 `stop()` 读取，必须与 JEI 的语义一致。
- **失败回退**：后台线程抛任何 Throwable → 记录一次 `WARN`，取消当前加载、清空半成品状态，下次进世界走同步路径（`syncFallback = true`，本会话不再尝试）。
- **生命周期**：`stop()` / 客户端断连时 `cancelAndWait()`，等待后台线程退出后再卸载世界，避免「后台线程还在读已释放的 Level/Registry」。
- **待验证**：JEI 15.75 的 `PluginCaller` 是否已经自己做了分线程（FastJEI 的 gen4 仍需要它，推断没有）。

### 4.2 配方裁剪（短：jei_commands 的本意）

- **A 书附魔**：`AnvilRecipeMaker#getBookEnchantmentRecipes()` HEAD，`return Stream.empty()`（`@Inject(cancellable)` 或 `@Redirect` 掉 `getAnvilRecipes()` 里对它的调用）。
- **B 铁砧修理**：`getRepairRecipes()` 同理，独立开关 `skipGeneratedRepairRecipes`（默认 true；这项在 FastJEI 里也被单独列出，因为修理配方只占约 114 次菜单模拟，收益小但有）。
- **C 砂轮祛魔**：`GrindstoneRecipeMaker#getDisenchantRecipes(...)` 返回 `Stream.empty()`。
- **D 砂轮修理**：`getRepairRecipes(...)` 同理。
- **正确性边界**：这三个方法都是 `private`，只被各自 `getXxxRecipes()` 汇总调用，其它 mod 不会直接持有这些 stream；裁剪后**分类页面仍然存在**（只是空列表），不会造成 JEI 页面/书签断裂。
- **恢复**：四个开关全关 → 与 JEI 原版完全一致（重启后生效，因为配方在启动期注册）。
- **注意**：JEI 是否在别处也调用这三族（例如 `clearCache()` 之后）：需要按调用图确认，必要时把裁剪做在 `getAnvilRecipes()`/`getGrindstoneRecipes()` 的返回值过滤上，而不是私有方法内部。

### 4.3 冗余容器更新抑制（可选，先不做）

FastJEI 的 `QuietAnvilFill` / `SkipSuppressedSlotUpdates` 是在生成修理/附魔配方时，避免每写一个槽都触发一次菜单模拟。若 4.2 已经裁掉绝大部分配方，这项收益接近零；只有在「保留配方」模式下才有意义。**建议阶段 2 再评估**。

### 4.4 计时日志

- 打点：`plugins`、`categories`、`recipes`、`ingredients`、`search index`、`runtime handoff`、`total`。
- 默认 `logTimings = false`；开启后每次 JEI 启动打一行 INFO 汇总（便于对照「开/关裁剪」的前后差异）。

### 4.5 Gate（吸取 jei_commands 的教训）

- 启动时（`FMLClientSetupEvent`）探测：
  - JEI 版本是否 15.75.x（`ModList` 取版本号）；
  - `AnvilRecipeMaker#getBookEnchantmentRecipes`、`GrindstoneRecipeMaker#getDisenchantRecipes`、`JeiStarter#start` 是否存在且签名匹配（反射或 ASM 读 class）。
- 任一不匹配：**整模块禁用** + 一条 WARN（"JEI 性能整合已禁用：<原因>"），绝不部分启用。
- 这条是硬性要求：jei_commands 就是「部分 gate」导致崩溃；本模块宁可全禁。

---

## 5. 配置项（`[jei]` 小节）

| 键 | 类型 | 默认 | 对应裁剪点 | 说明 |
|---|---|---|---|---|
| `asyncStart` | bool | `true` | — | 后台加载 JEI；关闭即原版同步启动（阶段 2 接线） |
| `renderThreadPlugins` | List\<String\> | `["kubejs:jei", "spore:jei_plugin"]` | — | 必须留在主线程执行的插件 id |
| `skipAnvilEnchantmentRecipes` | bool | `true` | A 书附魔 | 铁砧「书附魔」页 |
| `skipAnvilRepairRecipes` | bool | `true` | B 铁砧修理 | 铁砧「修理」页 |
| `skipGrindstoneDisenchantingRecipes` | bool | `true` | C 砂轮祛魔 | 砂轮「祛魔」页 |
| `skipGrindstoneRepairRecipes` | bool | `true` | D 砂轮修理 | 砂轮「修理」页 |
| `quickReferencePages` | bool | `true` | — | 用本模组的快速参考页替代被裁掉的 JEI 页面（阶段 3） |
| `logTimings` | bool | `false` | — | 打印 JEI 各阶段耗时 |

四个 `skip*` 一一对应「单独开关任意一个配方的 JEI 页面」：关掉某一个，那一族就恢复 JEI 原版生成，其余仍裁剪。

---

## 6. 兼容与风险

| 风险 | 说明 | 对策 |
|---|---|---|
| 与 FastJEI 同时装 | 两边都改 `JeiStarter#start`，等于双份 mixin，必然互相打架 | 上线前**先移除 FastJEI**；我们的 gate 里检测到 `fastjei` modId 就整体禁用并 WARN |
| 与 jei_commands 同时装 | 它的 `RecipeManagerInternalMixin` 和我们的裁剪都在配方注册阶段 | 移除 jei_commands（性能点已由本模块接管） |
| Spore 的 JEI 分类 | 构造期读 `spore:stitches` 物品标签，后台线程可能读不到（标签未同步） | `renderThreadPlugins` 默认钉 `spore:jei_plugin`；未安装 Spore 时该 id 无害 |
| KubeJS 脚本 | KubeJS 的 JEI 插件在主线程跑脚本 | 同上，钉 `kubejs:jei` |
| Create / Ponder | Ponder 在 JEI 启动期间做资源准备（`Ponder-Forge` JiJ 里的 catnip 模型缓存） | 待验证：必要时把 `create:jei` 也钉主线程 |
| MixinExtras | 异步桥接需要 `@WrapOperation` 级别的控制（Create 的 JiJ 已带 mixinextras-forge 0.4.1，但 better_experience 不应隐式依赖别的 mod 提供） | 在 `build.gradle` 显式 `compileOnly/runtimeOnly io.github.llamalad7:mixinextras-forge:0.4.1`；或改用纯 `@Inject`+`@Redirect` 实现（工作量大但零新依赖）——**这一条要你定** |
| 服务端 | JEI 是客户端模组；本模块所有 mixin 都放 `client` 列表 | 不注册到 common，专用服不加载 |
| 资源重载（F3+T） | `ModelManager`/资源包重载会再触发一次 JEI 启动 | 后台启动状态机必须支持「多次启动/停止」；用 `running` 而不是一次性 flag |

---

## 7. 测试与验收清单（你实机跑，我不跑构建）

1. **计时对比**：关掉全部 `[jei]` 开关跑一次，记 `latest.log` 里 JEI 启动总时长与配方总数；再全开跑一次，对比。
2. **冻结感**：进世界后 10 秒内能否移动/开背包；JEI 覆盖层是否在加载完成后出现。
3. **交互**：创造模式按 R / 物品悬停；配方页 + 号转移（配合 misc 刚加的 Spore 转移处理器）；书签；搜索（中英文关键词）。
4. **生命周期**：连续进/出世界 3 次；进世界后立刻退出（后台加载未完成）；切维度；F3+T；`/reload`（KubeJS）。
5. **崩溃矩阵**：无 Spore / 无 KubeJS / 同时有 FastJEI（应整体禁用）——每种都启动一次。
6. **回退**：把 `[jei]` 全关，确认 JEI 行为与原来一致（配方数回到原值）。

---

## 8. 分阶段交付

- **阶段 1（可独立上线，风险低）**：`[jei]` 配置节 + Gate + 配方裁剪 A/B/C/D + 计时日志。
  - 收益：省掉 18 万 + 46 万条配方；删除 jei_commands。
  - 不动 `JeiStarter`，与 FastJEI 可共存（它不碰这几个私有方法）。
- **阶段 2（替代 FastJEI）**：异步启动四个 mixin + 白名单 + 失败回退。
  - 上线条件：阶段 1 稳定运行；移除 FastJEI 后单独验证一轮。
- **阶段 3（可选）**：并行搜索构建 / 工具提示扫描 / 冗余容器更新抑制。

---

## 9. 待你确认

1. **阶段划分**：按上面 1 → 2 → 3 分批，还是一次全做？
2. **MixinExtras**：允许显式加依赖（推荐，能把异步启动写干净），还是坚持零新依赖（纯 `@Inject`/`@Redirect`，实现更啰嗦、风险更高）？
3. **FastJEI 去留**：阶段 1 期间保留 FastJEI 共存，阶段 2 完成后再删——这样可以吗？
4. **配方裁剪范围**：B/D（修理配方）也一起裁，还是只裁 A/C（附魔/祛魔）保留修理页？
5. **默认值**：`asyncStart` 默认开（体验最好）还是默认关（先稳一版）？

---

## 附：参考坐标（写代码时用）

- JEI：`compileOnly fg.deobf("maven.modrinth:u6dRKJwZ:8v3RFqan")`（15.75.0.244 for 1.20.1，Modrinth 项目 ID + 版本 ID）。
- 目标类全名：`mezz.jei.library.startup.JeiStarter`、`mezz.jei.library.load.PluginCaller`、`mezz.jei.library.plugins.vanilla.anvil.AnvilRecipeMaker`、`mezz.jei.library.plugins.vanilla.grindstone.GrindstoneRecipeMaker`。
- 这些类都是 JEI 自己的类，方法名不做 SRG 混淆，mixin 用 `remap = false` + 字面名即可（与 misc 的 Spore mixin 同一套写法）。

---

## 10. 决策记录（2026-12-12，已确认）

| # | 决策 |
|---|---|
| 1 | **全做**：阶段 1（配方裁剪 + 配置 + Gate）→ 阶段 2（异步启动）→ 阶段 3（快速参考页） |
| 2 | **允许显式新增依赖**：阶段 2 引入 MixinExtras（`io.github.llamalad7:mixinextras-forge`） |
| 3 | **完成后删除 FastJEI**；阶段 1 期间保留（它不碰这四个私有方法，不冲突） |
| 4 | **四族全裁**，且每族独立开关（已实现为四个 `skip*` 键） |
| 5 | `asyncStart` 的含义见 §4.1 |
| 6 | 新增 jei_commands 风格的**快速参考页**，替代被裁掉的原版 JEI 页面（阶段 3） |

### 10.1 已实施（代码已落仓库，待你构建验证）

阶段 1（配方裁剪）：

- `BetterExperienceClientConfig`：新增 `[jei]` 小节 8 个键 + 运行时字段 + `onLoad` 读取；
- `jei/JeiPerf`：JEI 版本门（15.75.x）、配置判断、计时日志入口；
- `mixin/jei/AnvilRecipeMakerMixin`：裁剪 A / B；
- `mixin/jei/GrindstoneRecipeMakerMixin`：裁剪 C / D；
- `better_experience.mixins.json`：两个 mixin 加入 `client` 列表。

阶段 2（异步启动，对应 FastJEI 的 asyncStart）：

- `jei/async/AsyncJeiStart`：后台线程状态机（递归守卫 `IN_WORKER`、取消 `cancelAndWait`、主线程投递 `onRenderThread`、失败回退 `syncFallback`）；
- `jei/async/JeiAsyncLifecycle`：退出世界时兜底取消后台加载；
- `mixin/jei/JeiStarterMixin`：`start()` HEAD 改后台 + `stop()` 等待 + 三处 `@WrapOperation` 回主线程（发送 runtime / setRuntime / verifyClientRecipes）；
- `mixin/jei/PluginCallerMixin`：白名单插件的回调钉回主线程；
- `mixin/jei/RuntimeEventSubscriptionsMixin`：runtime 交接完成前不把事件发给插件；
- `build.gradle`：新增 JEI 与 MixinExtras（`io.github.llamalad7:mixinextras-forge:0.4.1`）依赖。

阶段 3（快速参考页）：见 §11。

### 10.2 验证清单

阶段 1：

1. 进世界后 JEI 配方总数明显下降（砂轮祛魔页、铁砧书附魔页尤其明显）；
2. 四族页面被快速参考页接替；单独关掉某个 `skip*` 并重启，那一族应恢复原版；
3. `[jei]` 全部关掉 == JEI 原版行为；
4. 日志无 `Mixin apply ... failed` / `NoSuchMethodError`。

阶段 2：

5. 进世界后立刻能移动/开背包，JEI 覆盖层晚几秒出现；日志出现「JEI 已在后台完成加载，用时 N ms」；
6. 进世界后马上退出（后台未完成）不应崩；连续进出 3 次正常；
7. 若出现后台加载失败，日志会有 ERROR + 「改为主线程重新加载」，功能应仍可用（只是失去加速）。

---

## 11. 快速参考页（已实现）

目标：裁掉四族「物品 × 附魔 × 等级」展开后，用**条数只随附魔数量增长**的页面承载同样的信息。

采用方案 A（JEI 原生分类，jei_commands 代理页的同款思路）：

| 文件 | 作用 |
|---|---|
| `jei/reference/EnchantmentReference` | 一条记录 = 一个附魔：附魔名 / 最高等级 / 代表物品 / 基础等级代价 / 冲突附魔 |
| `jei/reference/EnchantmentReferences` | 从注册表构建两类页面数据（先算一次可附魔物品，再逐附魔挑代表物品） |
| `jei/reference/ReferenceRenderer` | 统一的 5 行文本绘制 + 附魔书/附魔物品堆叠构建 |
| `jei/reference/AnvilReferenceCategory` | `better_experience:anvil_reference`，铁砧页 |
| `jei/reference/GrindstoneReferenceCategory` | `better_experience:grindstone_reference`，砂轮页 |
| `jei/reference/JeiReferencePlugin` | 注册分类/配方/催化剂，并在运行时隐藏被完全替代的原版分类 |

页面内容（每页一个附魔，五行文字 + 物品槽）：

```
附魔：锋利
最高等级：5
适配物品：铁剑、钻石剑、下界合金剑
经验代价：附魔书合成基础 1~21 级      （砂轮页：不消耗，操作后返还少量经验）
可与已有附魔合并：否（与 锋利、节节杀手 冲突）
        [附魔书][物品][物品][物品]        [附魔后的物品]
```

**开关语义**（对应你的第 2 条要求）：

- `quickReferencePages = true`（默认）：按四个 `skip*` 裁剪对应配方；被裁的族由快速参考页接替；某一族的「合成 + 修理」两半都被裁时，隐藏原版分类（`IRecipeManager.hideRecipeCategory(RecipeTypes.ANVIL/GRINDSTONE)`）。
- `quickReferencePages = false`：**整套退回 JEI 原版**——不裁剪、不隐藏、不注册快速参考页。不会出现「页面被裁掉却没有替代页」的中间状态。
- 只关掉某族一个 `skip*`：该族保留原版页面（其中未被裁的那一半仍然在），快速参考页照旧提供全量摘要。

---

## 12. 当前待办

1. 构建 → 实机验证（清单 §10.2）；
2. FastJEI 已由作者手动禁用（`fastjei-2.5-all.jar.disabled`）；若后台启动出现问题，把
   `[jei].asyncStart` 置 false 或把 FastJEI 改名回来对比；
3. 可选：并行搜索 / 工具提示扫描（FastJEI 的 gen2–gen3 特性，本包 JEI 版本已部分内置）。
