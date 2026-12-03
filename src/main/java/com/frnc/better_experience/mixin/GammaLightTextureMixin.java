package com.frnc.better_experience.mixin;

import com.frnc.better_experience.gamma.ExtendedGamma;

import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 亮度扩展开关的<strong>渲染兜底</strong>: 关闭状态下把超出原版范围的亮度换成基准值。
 *
 * <p>{@code LightTexture#updateLightTexture} 里的
 * {@code float f14 = this.minecraft.options.gamma().get().floatValue();}
 * 是全 Minecraft <strong>唯一</strong>读取 {@code options.gamma()} 的地方 (已对整个源码核实)。
 *
 * <p>开关本身会直接改存储值 (见 {@link ExtendedGamma#toggle(double)}), 所以正常情况下这里
 * 拿到的已经是在用的值, 原样返回即可。它只兜底关闭状态下存储值仍可能超出 100% 的两条路径:
 * 启动时配置为关闭而 options.txt 还留着扩展值 (首 tick 写回之前), 以及关闭期间在界面里
 * 把滑块拖到 100% 以上。这两条路径下"关了却仍然按扩展值渲染"会让人以为开关失效。
 *
 * <p><strong>为什么用 {@code ordinal = 1}</strong>: {@code updateLightTexture} 里有<strong>两处</strong>
 * {@code OptionInstance.get()} (偏移 76 和 612), 亮度那次是第二处, 所以只靠 target 无法唯一定位。
 * {@code Options.gamma()} 那次调用虽然唯一, 但 {@link OptionInstance} 是 final 类, 没法在它那里
 * 换成一个返回钳制值的包装实例, 因此只能定位到 {@code get()} 上。
 *
 * <p>因为 {@code ordinal} 是位置匹配, 处理器里额外做了一次<strong>身份校验</strong>: 只有当拿到的确实是
 * {@code options.gamma()} 那一个实例时才改写, 否则原样返回。这样即使将来 ordinal 指错, 也只会退化成
 * "不生效", 而不会把别的选项的值改坏。
 *
 * <p>目标是原版类, 方法名与成员都要经 better_experience.refmap.json 重映射到 SRG,
 * 因此<strong>不可加 {@code remap = false}</strong>。本 mixin 只对客户端有意义, 放在配置的
 * {@code client} 列表里。
 */
@Mixin(LightTexture.class)
public abstract class GammaLightTextureMixin
{
    @Redirect(method = "updateLightTexture", at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/OptionInstance;get()Ljava/lang/Object;",
            ordinal = 1))
    private Object betterExperience$applyGammaToggle(OptionInstance<?> option)
    {
        Object value = option.get();

        // 身份校验: 只处理亮度那一个选项, 其余原样返回 (见类注释)
        if (!(value instanceof Double stored) || option != Minecraft.getInstance().options.gamma())
        {
            return value;
        }

        return ExtendedGamma.effectiveGamma(stored);
    }
}
