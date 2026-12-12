package com.frnc.better_experience.mixin.jei;

import com.frnc.better_experience.jei.JeiPerf;
import com.frnc.better_experience.jei.async.AsyncJeiStart;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.function.Consumer;

/**
 * 把 JEI 的启动挪到后台线程（等价于 FastJEI 的 asyncStart）。
 *
 * <p>主线程第一次进入 {@code start()} 时不加载，起一个后台线程重新调用 {@code start()}，
 * 本次调用 cancel；后台线程里 {@link AsyncJeiStart#inWorker()} 为真，同一个注入直接放行，
 * 于是 JEI 的原逻辑原封不动地在后台跑。</p>
 *
 * <p>JEI 的 {@code start()} 里有三处必须在主线程完成，用 MixinExtras 的
 * {@link WrapOperation} 包住对应调用点并投递回主线程：</p>
 * <ul>
 *   <li>{@code PluginCaller.callOnPlugins(...)} 的第 3 次调用（发送 IJeiRuntime 给插件）；</li>
 *   <li>{@code Internal.setRuntime(...)}；</li>
 *   <li>{@code verifyClientRecipes(...)}（会读客户端配方表并弹聊天提示）。</li>
 * </ul>
 *
 * <p>{@code stop()} 的 HEAD 等待后台线程退出，避免卸载世界时后台还在读已释放的对象。</p>
 */
@Mixin(targets = "mezz.jei.library.startup.JeiStarter", remap = false)
public abstract class JeiStarterMixin
{
    @Inject(method = "start", at = @At("HEAD"), cancellable = true)
    private void betterExperience$startInBackground(CallbackInfo ci)
    {
        if (!JeiPerf.asyncStartEnabled() || AsyncJeiStart.inWorker() || AsyncJeiStart.syncFallback())
        {
            return;
        }

        // 加载界面还开着时保持原版同步启动：那时主线程本来就在等，抢后台没有意义且容易出竞态
        if (Minecraft.getInstance().getOverlay() != null)
        {
            return;
        }

        Object self = this;
        AsyncJeiStart.launch(
                () -> ((mezz.jei.library.startup.JeiStarter) self).start(),
                () -> {
                },
                () -> false);

        ci.cancel();
    }

    @Inject(method = "stop", at = @At("HEAD"))
    private void betterExperience$waitForBackgroundStart(CallbackInfo ci)
    {
        AsyncJeiStart.cancelAndWait();
    }

    @WrapOperation(
            method = "start",
            at = @At(
                    value = "INVOKE",
                    target = "Lmezz/jei/library/load/PluginCaller;callOnPlugins(Ljava/lang/String;Ljava/util/List;Ljava/util/function/Consumer;)V",
                    ordinal = 2))
    private void betterExperience$sendRuntimeOnRenderThread(String name, List<IModPlugin> plugins,
                                                            Consumer<IModPlugin> consumer, Operation<Void> original)
    {
        AsyncJeiStart.onRenderThread(() -> original.call(name, plugins, consumer));
    }

    @WrapOperation(
            method = "start",
            at = @At(value = "INVOKE", target = "Lmezz/jei/common/Internal;setRuntime(Lmezz/jei/api/runtime/IJeiRuntime;)V"))
    private void betterExperience$setRuntimeOnRenderThread(IJeiRuntime runtime, Operation<Void> original)
    {
        AsyncJeiStart.onRenderThread(() -> original.call(runtime));
    }

    @WrapOperation(
            method = "start",
            at = @At(value = "INVOKE",
                    target = "Lmezz/jei/library/startup/JeiStarter;verifyClientRecipes(Lnet/minecraft/client/Minecraft;)V"))
    private void betterExperience$verifyOnRenderThread(mezz.jei.library.startup.JeiStarter starter, Minecraft minecraft,
                                                       Operation<Void> original)
    {
        AsyncJeiStart.onRenderThread(() -> original.call(starter, minecraft));
    }
}
