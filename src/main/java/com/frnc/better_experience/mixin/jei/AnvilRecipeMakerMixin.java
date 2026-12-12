package com.frnc.better_experience.mixin.jei;

import com.frnc.better_experience.jei.JeiPerf;
import mezz.jei.library.plugins.vanilla.anvil.AnvilRecipeMaker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.stream.Stream;

/**
 * 裁剪 JEI 自动生成的铁砧配方（两族）。
 *
 * <p>JEI 在 {@code AnvilRecipeMaker#getAnvilRecipes()} 里把两类「合成出来的配方」拼进列表：</p>
 * <ul>
 *   <li>{@code getBookEnchantmentRecipes()}：附魔书 + 物品 → 附魔物品，
 *       按「可附魔物品 × 附魔 × 等级」展开，是本模组要裁掉的最大一族；</li>
 *   <li>{@code getRepairRecipes()}：原版固定的修理材料组，条数不多，但同样可以省掉。</li>
 * </ul>
 *
 * <p>两个方法都是 {@code private}，只被本类的 {@code getAnvilRecipes()} 调用，
 * 因此返回空流不会影响别的 mod；裁剪后 JEI 的铁砧分类仍然存在（只是没有合成配方）。
 * 这两项在 {@code [jei]} 里各有独立开关，可单独把某一族的 JEI 页面要回来。</p>
 *
 * <p>JEI 是模组类，方法名不做 SRG 重映射，所以 {@code remap = false} 直接按字面名匹配；
 * JEI 只是 compileOnly，运行期未安装时目标类解析不到，本 mixin 自然不生效。</p>
 */
@Mixin(AnvilRecipeMaker.class)
public abstract class AnvilRecipeMakerMixin
{
    @Inject(
            method = "getBookEnchantmentRecipes()Ljava/util/stream/Stream;",
            at = @At("HEAD"),
            cancellable = true,
            require = 0,
            remap = false
    )
    private void betterExperience$skipBookEnchantmentRecipes(CallbackInfoReturnable<Stream<?>> cir)
    {
        if (!JeiPerf.jeiCompatible() || !JeiPerf.trimAnvilEnchant())
        {
            return;
        }
        cir.setReturnValue(Stream.empty());
    }

    @Inject(
            method = "getRepairRecipes()Ljava/util/stream/Stream;",
            at = @At("HEAD"),
            cancellable = true,
            require = 0,
            remap = false
    )
    private void betterExperience$skipRepairRecipes(CallbackInfoReturnable<Stream<?>> cir)
    {
        if (!JeiPerf.jeiCompatible() || !JeiPerf.trimAnvilRepair())
        {
            return;
        }
        cir.setReturnValue(Stream.empty());
    }
}
