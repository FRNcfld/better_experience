package com.frnc.better_experience.mixin.jei;

import com.frnc.better_experience.jei.JeiPerf;
import mezz.jei.api.runtime.IIngredientManager;
import mezz.jei.common.platform.IPlatformRecipeHelper;
import mezz.jei.library.plugins.vanilla.grindstone.GrindstoneRecipeMaker;
import net.minecraft.world.inventory.GrindstoneMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.stream.Stream;

/**
 * 裁剪 JEI 自动生成的砂轮配方（两族）。
 *
 * <p>JEI 在 {@code GrindstoneRecipeMaker#getGrindstoneRecipes(...)} 里拼两类合成配方：</p>
 * <ul>
 *   <li>{@code getDisenchantRecipes(...)}：可损坏物品 × 附魔 → 祛魔产物，四族里最大的一族；</li>
 *   <li>{@code getRepairRecipes(...)}：两件同类物品 → 修理产物。</li>
 * </ul>
 *
 * <p>两个方法都是 {@code private static}，且只被本类的 {@code getGrindstoneRecipes(...)} 调用；
 * 返回空流不影响其它 mod。裁剪后砂轮分类页仍在，只是没有合成配方。
 * 两项在 {@code [jei]} 里各有独立开关。</p>
 *
 * <p>注意：这两个方法带参数（{@code IPlatformRecipeHelper} / {@code GrindstoneMenu} 等），
 * 注入用的 handler 必须逐一列出同样的参数类型，最后一个参数才是回调信息。</p>
 */
@Mixin(GrindstoneRecipeMaker.class)
public abstract class GrindstoneRecipeMakerMixin
{
    @Inject(
            method = "getDisenchantRecipes",
            at = @At("HEAD"),
            cancellable = true,
            require = 0,
            remap = false
    )
    private static void betterExperience$skipDisenchantRecipes(
            IPlatformRecipeHelper recipeHelper,
            GrindstoneMenu grindstoneMenu,
            CallbackInfoReturnable<Stream<?>> cir)
    {
        if (!JeiPerf.jeiCompatible() || !JeiPerf.trimGrindstoneDisenchant())
        {
            return;
        }
        cir.setReturnValue(Stream.empty());
    }

    @Inject(
            method = "getRepairRecipes",
            at = @At("HEAD"),
            cancellable = true,
            require = 0,
            remap = false
    )
    private static void betterExperience$skipRepairRecipes(
            IPlatformRecipeHelper recipeHelper,
            IIngredientManager ingredientManager,
            GrindstoneMenu grindstoneMenu,
            CallbackInfoReturnable<Stream<?>> cir)
    {
        if (!JeiPerf.jeiCompatible() || !JeiPerf.trimGrindstoneRepair())
        {
            return;
        }
        cir.setReturnValue(Stream.empty());
    }
}
