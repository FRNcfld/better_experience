package com.frnc.better_experience.jei;

import com.frnc.better_experience.BetterExperienceClientConfig;
import com.mojang.logging.LogUtils;
import net.minecraftforge.fml.ModContainer;
import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;

/**
 * JEI 性能整合的运行时开关与版本门。
 *
 * <p>本模组对 JEI 的改动全部是「客户端可选优化」: JEI 没装、版本不匹配、或玩家把
 * {@code [jei]} 配置全关时，所有 mixin 都必须原样放行（不拦、不改）。这里集中放
 * 三个判断，避免每个 mixin 各写一遍。</p>
 *
 * <p>版本门按整合包锁定的 JEI 15.75.x 写死。JEI 每次大版本都会改内部类的私有方法，
 * 与其像 jei_commands 那样「部分 gate」把别人整挂，不如整模块只认一个版本：
 * 版本一换就整体禁用并在日志里说清楚。</p>
 */
public final class JeiPerf
{
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 整合包锁定的 JEI 版本前缀。 */
    private static final String EXPECTED_JEI_PREFIX = "15.75.";

    private static Boolean active;

    private JeiPerf()
    {
    }

    /** JEI 已加载且版本匹配（不关心配置开关）。 */
    public static boolean jeiCompatible()
    {
        if (active == null)
        {
            active = computeCompatible();
        }
        return active;
    }

    private static boolean computeCompatible()
    {
        if (!ModList.get().isLoaded("jei"))
        {
            return false;
        }

        String version = ModList.get().getModContainerById("jei")
                .map(ModContainer::getModInfo)
                .map(info -> info.getVersion().toString())
                .orElse("");

        if (!version.startsWith(EXPECTED_JEI_PREFIX))
        {
            LOGGER.warn("[BetterExperience] JEI 性能整合已禁用: 当前 JEI 版本 {} 不在支持范围 ({})",
                    version, EXPECTED_JEI_PREFIX + "x");
            return false;
        }
        return true;
    }

    /** 配置变更后重新做一次版本判定（主要给开发环境热改配置用）。 */
    public static void reset()
    {
        active = null;
    }

    /** 四类配方裁剪里任意一类被打开。 */
    public static boolean anyRecipeTrimEnabled()
    {
        return trimAnvilEnchant() || trimAnvilRepair()
                || trimGrindstoneDisenchant() || trimGrindstoneRepair();
    }

    // 四个「最终生效」的裁剪判断 = quickReferencePages 总开关 && 各族的子开关。
    // 总开关关闭时整套退回 JEI 原版（配方照常生成、原版页面照常显示），
    // 避免出现「页面被裁掉却没有替代页」的中间状态。

    public static boolean trimAnvilEnchant()
    {
        return BetterExperienceClientConfig.quickReferencePages
                && BetterExperienceClientConfig.skipAnvilEnchantmentRecipes;
    }

    public static boolean trimAnvilRepair()
    {
        return BetterExperienceClientConfig.quickReferencePages
                && BetterExperienceClientConfig.skipAnvilRepairRecipes;
    }

    public static boolean trimGrindstoneDisenchant()
    {
        return BetterExperienceClientConfig.quickReferencePages
                && BetterExperienceClientConfig.skipGrindstoneDisenchantingRecipes;
    }

    public static boolean trimGrindstoneRepair()
    {
        return BetterExperienceClientConfig.quickReferencePages
                && BetterExperienceClientConfig.skipGrindstoneRepairRecipes;
    }

    /** 异步启动是否启用（配置 + 版本门）。 */
    public static boolean asyncStartEnabled()
    {
        return BetterExperienceClientConfig.jeiAsyncStart && jeiCompatible();
    }

    /** 该 JEI 插件是否必须留在主线程执行（{@code [jei].renderThreadPlugins}）。 */
    public static boolean isRenderThreadPlugin(net.minecraft.resources.ResourceLocation pluginUid)
    {
        return pluginUid != null
                && BetterExperienceClientConfig.jeiRenderThreadPlugins.contains(pluginUid.toString());
    }

    /**
     * 记录一个阶段的耗时。只有 {@code [jei].logTimings = true} 时才输出，
     * 避免正常游玩刷日志。
     */
    public static void logTiming(String phase, long startNanos)
    {
        if (!BetterExperienceClientConfig.logTimings)
        {
            return;
        }
        long millis = (System.nanoTime() - startNanos) / 1_000_000L;
        LOGGER.info("[BetterExperience] JEI {} 耗时 {} ms", phase, millis);
    }
}
