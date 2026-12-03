package com.frnc.better_experience.gamma;

import com.frnc.better_experience.BetterExperienceServerConfig;

import net.minecraft.util.Mth;

/**
 * 亮度 (伽马) 扩展的<strong>运行时开关</strong>。
 *
 * <p>为什么需要一个运行时开关, 而不是直接读配置: 原版 {@code Options.gamma} 只在
 * {@code Options} 构造时创建一次, 游戏内改配置不会重建它。所以
 * {@link com.frnc.better_experience.mixin.GammaOptionsMixin} 会<strong>无条件</strong>装入带开关的
 * {@link ExtendedGammaValueSet}, 让取值范围可以随时切换; 配置项 {@code extendedGammaEnabled}
 * 只决定这个开关的<strong>初值</strong>。
 *
 * <p><strong>开关直接控制 {@code Options.gamma} 的存储值</strong>, 而不只是渲染结果:
 * <ul>
 *   <li>打开时滑块 / 热键可把值调到 1000%（取值集合恒为 0–10, 见 {@link ExtendedGammaValueSet}）;</li>
 *   <li>关闭时把存储值写回 {@link #baselineGamma()} —— 玩家最后一次在关闭状态下设定的原版范围内亮度。
 *       因此视频设置里的滑块和 options.txt 也会回到原版范围, 而不是"值仍停在 1000%、只是不生效";</li>
 *   <li>关闭前记住当时的扩展值, 重新打开时原样恢复 —— 来回切不会丢玩家调好的亮度;</li>
 *   <li>关闭期间「调整亮度」热键也不放行 (见 {@code gamma/client/KeyInputHandler}):
 *       "关了还能调"会让玩家以为自己没关成功。</li>
 * </ul>
 *
 * <p><strong>基准只在关闭状态下校准</strong>, 打开时不动。这一点很关键: 打开扩展后把值从 50% 一路滚到
 * 1000% 的过程中必然经过 100% 附近, 若那时也校准, 关闭时就会"回到"接近 100%（原版最亮),
 * 看起来就像开关没作用。
 *
 * <p>除了改存储值, {@link com.frnc.better_experience.mixin.GammaLightTextureMixin} 还在
 * {@code LightTexture#updateLightTexture} (原版唯一把 {@code options.gamma()} 用于渲染的地方)
 * 把关闭状态下仍超出 100% 的值换成基准。它负责两条兜底路径: 启动时配置为关闭而 options.txt
 * 还留着扩展值（首 tick 写回之前）, 以及关闭期间在界面里把滑块拖到 100% 以上。
 *
 * <p>与其他功能的热键开关一致: 开关状态是会话级的, 热键切换只改内存态, 不写回配置文件。
 *
 * <p><strong>「按住热键 + 滚轮」调值</strong>走 {@link #step(double, double)}: 它只算新值、只改存储值,
 * 与拖动滑块完全等价 (同样不碰开关)。<strong>开关关闭时这条入口整体不放行</strong> (由调用方提前返回)。
 * 这条入口不依赖任何界面, 所以 Sodium / Rubidium / Embeddium
 * 的视频设置界面也能用 —— 那些界面里的滑块上限仍是 0–100%, 热键是那里唯一能调到 1000% 的途径。
 *
 * <p><strong>不要再为了"让那些界面的滑块也能拖到 1000%"去改写 Sodium 系的界面类。</strong>
 * 曾有一版正是这么做的 (ASM 改写 {@code SodiumGameOptionPages} 里亮度滑块的上限常量), 实测在
 * <strong>Embeddium 0.3.31</strong> 下会让视频设置界面<strong>完全打不开</strong>: 点击有按压动画、
 * 随后无任何反应, 且无异常、无日志 (去掉那次改写即恢复正常)。上游 GJEB 也从不改 Embeddium 的界面类
 * (它只在 sodium / rubidium 下改, 而它支持的 Embeddium 1.x 用的是 Embeddium 自己的页面类)。
 * 该兼容层现已整层移除, 调值一律走热键。
 */
public final class ExtendedGamma
{
    /** 原版亮度上限 (100%) */
    public static final double VANILLA_MAX_GAMMA = 1.0D;

    /**
     * 「按住热键 + 滚轮」每格改变多少伽马值 —— {@code 0.1} 即 <strong>10 个百分点</strong> (1.0 = 100%)。
     *
     * <p>取值是按"两头都不难受"定的: 原版常用的 0–100% 段有 10 格, 全程 0–1000% 共 100 格。
     * 想要更细就调小 (0.05 会让全程变 200 格), 想更快就调大。
     */
    public static final double SCROLL_STEP = 0.1D;

    private static boolean enabled = BetterExperienceServerConfig.extendedGammaEnabled;

    /** 「关掉扩展后回退到哪个亮度」还没被校准过时的兜底值 —— 原版 {@code Options.gamma} 的构造初值 */
    private static final double FALLBACK_BASELINE = 0.5D;

    /**
     * 「关掉扩展后写回哪个亮度」, 即玩家最后一次在<strong>关闭状态下</strong>设定的原版范围内的值。
     *
     * <p>为什么不是 {@code min(stored, 1.0)}: 存储值被热键调到 10.0 之后, {@code min(10.0, 1.0) = 1.0} ——
     * 而 <strong>1.0 恰好是原版最亮</strong>。于是"关掉扩展"这个动作反而把画面顶到最亮, 看起来就像开关没作用。
     * 玩家真正期望的是"回到我开扩展之前用的那个亮度", 所以这里记的是那个值。
     *
     * <p>由 {@link #syncBaseline(double)} 在<strong>关闭状态</strong>下校准, 详见 {@link #effectiveGamma(double)}。
     */
    private static double vanillaBaseline = FALLBACK_BASELINE;

    /** 关闭前记住的扩展值, 重新打开时恢复; {@code -1} 表示还没记过 */
    private static double savedExtendedGamma = -1.0D;

    private ExtendedGamma()
    {
    }

    /**
     * 游戏内切换。返回切换后应写入 {@code Options.gamma} 的亮度值 —— 调用方负责写进去。
     *
     * <p>关闭时先把当前值记下来, 再把存储值换成 {@link #baselineGamma()} (原版范围内的基准);
     * 打开时恢复关闭前记住的值。这样开关直接控制的是伽马值本身, 滑块与 options.txt 都会跟着变。
     *
     * @param stored 切换前的存储值 (0.0–{@link ExtendedGammaValueSet#MAX_GAMMA})
     * @return 切换后应写入 {@code Options.gamma} 的值
     */
    public static double toggle(double stored)
    {
        if (enabled)
        {
            savedExtendedGamma = stored;

            // 切换前就已经在原版范围内, 说明这个值本身就是玩家想要的"原版亮度", 直接拿它当基准。
            // 只有超出 100% 的扩展值才需要沿用之前的基准 (否则会回退到 100% 最亮)
            if (stored <= VANILLA_MAX_GAMMA)
            {
                vanillaBaseline = stored;
            }

            enabled = false;
            return vanillaBaseline;
        }

        enabled = true;
        return savedExtendedGamma >= 0.0D ? savedExtendedGamma : stored;
    }

    /** 当前开关状态 (供滚轮调值时的回显判断用) */
    public static boolean isEnabled()
    {
        return enabled;
    }

    /**
     * 滚轮步进一次, 把结果钳制在 0.0–{@link ExtendedGammaValueSet#MAX_GAMMA}。
     *
     * <p>只算新值, <strong>不碰开关、也不写任何地方</strong>: 与拖动滑块完全等价, 调用方负责写进
     * {@code Options.gamma} 与回显。
     *
     * @param current 当前存储值 (0.0–10.0)
     * @param notches 滚轮格数 (正为向上/变大, 负为向下/变小; 已按原版灵敏度归一化)
     */
    public static double step(double current, double notches)
    {
        if (notches == 0.0D) return current;

        return Mth.clamp(current + notches * SCROLL_STEP, 0.0D, ExtendedGammaValueSet.MAX_GAMMA);
    }

    /**
     * 实际用于渲染的亮度值 (由 {@code GammaLightTextureMixin} 调用)。
     *
     * <p>开关打开时原样返回存储值; 关闭时返回基准, 并<strong>只在关闭状态下</strong>用存储值校准基准:
     * <ul>
     *   <li>关闭期间玩家把原版滑块调到 0.8 → 基准跟着变成 0.8 → 下次关掉扩展回到的就是 0.8;</li>
     *   <li>打开期间存储值被热键调到 10.0 会经过 100% 附近, 但那时不校准 → 关闭时回到的仍是
     *       打开扩展之前的值, 而不是被顶到 100% 最亮。</li>
     * </ul>
     *
     * @param stored 滑块上设置的值 (0.0–{@link ExtendedGammaValueSet#MAX_GAMMA})
     * @return 开关打开时原样返回; 关闭时返回 {@link #baselineGamma()}
     */
    public static double effectiveGamma(double stored)
    {
        if (enabled)
        {
            return stored;
        }

        syncBaseline(stored);
        return vanillaBaseline;
    }

    /** 关掉扩展后<strong>实际生效</strong>的亮度 (供切换热键写值与回显) */
    public static double baselineGamma()
    {
        return vanillaBaseline;
    }

    /**
     * 启动时用 options.txt 里读到的值校准一次基准 —— 即使扩展是开着的。
     *
     * <p>那个值可能就是上次关闭扩展时写回的原版亮度。不校准的话, 本会话里基准会停在兜底值,
     * 玩家把扩展打开后一路调高再关掉时, 就回不到上次的原版亮度了。扩展打开期间也不会有别的校准机会
     * (见 {@link #effectiveGamma(double)} 有意不在打开状态下校准), 所以必须在启动时补这一次。
     *
     * @param stored 启动时 {@code Options.gamma} 的存储值
     */
    public static void initializeBaseline(double stored)
    {
        syncBaseline(stored);
    }

    /**
     * 用存储值校准基准, 但<strong>只接受原版范围内的值</strong>。
     *
     * <p>超过 100% 的存储值代表的是"扩展开着时"的亮度, 拿它当"关掉后要回到的亮度"就违背了这个功能的语义 ——
     * 而且那个值在原版管线下本来就会被继续拉亮 (光照管线里的 lerp 权重并不封顶, 只有最终颜色被钳到 1.0),
     * 回退到它等于没回退。
     */
    private static void syncBaseline(double stored)
    {
        if (stored >= 0.0D && stored <= VANILLA_MAX_GAMMA)
        {
            vanillaBaseline = stored;
        }
    }
}
