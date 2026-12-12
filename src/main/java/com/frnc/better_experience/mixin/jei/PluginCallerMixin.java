package com.frnc.better_experience.mixin.jei;

import com.frnc.better_experience.jei.JeiPerf;
import com.frnc.better_experience.jei.async.AsyncJeiStart;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import mezz.jei.api.IModPlugin;
import mezz.jei.library.load.PluginCaller;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.function.Consumer;

/**
 * 后台加载期间，把「白名单插件」的回调钉回主线程。
 *
 * <p>JEI 的所有插件回调都经过 {@code PluginCaller.callOnPlugins(...)}，最终是一句
 * {@code consumer.accept(plugin)}。这里把这次调用点包起来：如果当前在后台线程、
 * 且该插件 id 出现在 {@code [jei].renderThreadPlugins} 里，就把 accept 投递到主线程并等待；
 * 其余插件仍在后台执行。</p>
 *
 * <p>默认白名单：{@code kubejs:jei}（客户端脚本）与 {@code spore:jei_plugin}
 * （手术分类构造时读物品标签，标签在主线程同步后才可靠）。</p>
 */
@Mixin(value = PluginCaller.class, remap = false)
public abstract class PluginCallerMixin
{
    @WrapOperation(
            method = "callOnPlugins",
            at = @At(value = "INVOKE", target = "Ljava/util/function/Consumer;accept(Ljava/lang/Object;)V"))
    private static void betterExperience$pinRenderThreadPlugins(Consumer<Object> consumer, Object plugin,
                                                                Operation<Void> original)
    {
        if (AsyncJeiStart.inWorker()
                && plugin instanceof IModPlugin modPlugin
                && JeiPerf.isRenderThreadPlugin(modPlugin.getPluginUid()))
        {
            AsyncJeiStart.onRenderThread(() -> original.call(consumer, plugin));
            return;
        }

        original.call(consumer, plugin);
    }
}
