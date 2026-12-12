package com.frnc.better_experience.jei.reference;

import com.frnc.better_experience.BetterExperience;
import com.frnc.better_experience.BetterExperienceClientConfig;
import com.frnc.better_experience.jei.JeiPerf;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.recipe.vanilla.IJeiAnvilRecipe;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;

import java.util.List;

/**
 * 快速参考页的注册入口。
 *
 * <p>铁砧页已经替换为 JEI Commands 同款的「合并速查页」实现
 * （{@link AbstractMergedInfoCategory} + {@link JeiAnvilInfoCategory}）：
 * 一页内按附魔列出全部等级、可附魔物品网格、修理材料与同名工具合并，
 * 不再为每个物品 × 附魔 × 等级生成独立页面。砂轮页暂时保留原实现。</p>
 *
 * <p>开关语义：{@code [jei].quickReferencePages} 是总开关。</p>
 * <ul>
 *   <li><b>打开</b>：按四个 {@code skip*} 子开关裁剪对应的 JEI 合成配方；若某一族被裁，
 *       同时用本模组的快速参考页替代原版页面；某一族的「合成/修理」两半都被裁时，
 *       直接把原版分类从 JEI 里隐藏（{@link IRecipeManager#hideRecipeCategory}）。</li>
 *   <li><b>关闭</b>：整套退回 JEI 原版——不裁剪、不隐藏、不注册快速参考页。</li>
 * </ul>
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
                new JeiAnvilInfoCategory(helper),
                new GrindstoneReferenceCategory(helper));
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration)
    {
        if (!active())
        {
            return;
        }

        registration.addRecipes(JeiAnvilInfoCategory.RECIPE_TYPE, JeiAnvilInfoCategory.buildEnchantEntries());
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
        registration.addRecipeCatalyst(Items.ANVIL, JeiAnvilInfoCategory.RECIPE_TYPE);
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

        // 修理材料表依赖 JEI 已经生成的铁砧修理配方，所以只能在 runtime 可用后补充。
        List<IJeiAnvilRecipe> anvilRecipes = manager.createRecipeLookup(RecipeTypes.ANVIL).get().toList();
        manager.addRecipes(JeiAnvilInfoCategory.RECIPE_TYPE, JeiAnvilInfoCategory.buildRepairEntries(anvilRecipes));

        // 代理机制：隐藏快速参考页已经覆盖的「附魔书合成」配方，其余（修理等）留在原版页。
        List<IJeiAnvilRecipe> visible = manager.createRecipeLookup(RecipeTypes.ANVIL).get().toList();
        List<IJeiAnvilRecipe> toHide = JeiAnvilInfoCategory.recipesToHide(visible);
        if (!toHide.isEmpty())
        {
            manager.hideRecipes(RecipeTypes.ANVIL, toHide);
        }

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
