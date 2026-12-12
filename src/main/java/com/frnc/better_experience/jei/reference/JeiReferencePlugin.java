package com.frnc.better_experience.jei.reference;

import com.frnc.better_experience.BetterExperience;
import com.frnc.better_experience.BetterExperienceClientConfig;
import com.frnc.better_experience.jei.JeiPerf;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;

/**
 * 快速参考页的注册入口（jei_commands 代理页的替代品）。
 *
 * <p>开关语义：{@code [jei].quickReferencePages} 是总开关。</p>
 * <ul>
 *   <li><b>打开</b>：按四个 {@code skip*} 子开关裁剪对应的 JEI 合成配方；若某一族被裁，
 *       同时用本模组的快速参考页替代原版页面；某一族的「合成/修理」两半都被裁时，
 *       直接把原版分类从 JEI 里隐藏（{@link IRecipeManager#hideRecipeCategory}）。</li>
 *   <li><b>关闭</b>：整套退回 JEI 原版——不裁剪、不隐藏、不注册快速参考页。</li>
 * </ul>
 *
 * <p>这样「打开配置项用快速参考页、关闭就用回原版页面」是一个开关决定的，
 * 不会出现「页面被裁掉但没有替代页」的中间状态。</p>
 */
@JeiPlugin
public class JeiReferencePlugin implements IModPlugin
{
    private static final ResourceLocation UID =
            new ResourceLocation(BetterExperience.MOD_ID, "reference");

    @Override
    public ResourceLocation getPluginUid()
    {
        return UID;
    }

    private static boolean active()
    {
        return BetterExperienceClientConfig.quickReferencePages && JeiPerf.jeiCompatible();
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration)
    {
        if (!active())
        {
            return;
        }

        IGuiHelper helper = registration.getJeiHelpers().getGuiHelper();
        registration.addRecipeCategories(
                new AnvilReferenceCategory(helper),
                new GrindstoneReferenceCategory(helper));
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration)
    {
        if (!active())
        {
            return;
        }

        registration.addRecipes(AnvilReferenceCategory.TYPE, EnchantmentReferences.build(true));
        registration.addRecipes(GrindstoneReferenceCategory.TYPE, EnchantmentReferences.build(false));
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration)
    {
        if (!active())
        {
            return;
        }

        // 点击铁砧/砂轮物品就能打开对应的快速参考页
        registration.addRecipeCatalyst(Items.ANVIL, AnvilReferenceCategory.TYPE);
        registration.addRecipeCatalyst(Items.GRINDSTONE, GrindstoneReferenceCategory.TYPE);
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime runtime)
    {
        if (!active())
        {
            return;
        }

        IRecipeManager manager = runtime.getRecipeManager();

        // 只有「合成 + 修理」两半都被裁掉时才隐藏整个原版分类，
        // 否则保留原版页面（里面还有未被裁掉的那一半）。
        if (JeiPerf.trimAnvilEnchant() && JeiPerf.trimAnvilRepair())
        {
            manager.hideRecipeCategory(RecipeTypes.ANVIL);
        }

        if (JeiPerf.trimGrindstoneDisenchant() && JeiPerf.trimGrindstoneRepair())
        {
            manager.hideRecipeCategory(RecipeTypes.GRINDSTONE);
        }
    }
}
