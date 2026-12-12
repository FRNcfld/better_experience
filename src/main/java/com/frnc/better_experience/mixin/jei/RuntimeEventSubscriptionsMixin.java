package com.frnc.better_experience.mixin.jei;

import com.frnc.better_experience.jei.async.AsyncJeiStart;
import mezz.jei.common.Internal;
import mezz.jei.forge.events.RuntimeEventSubscriptions;
import net.minecraftforge.eventbus.api.Event;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.function.Consumer;

/**
 * 后台加载期间，JEI 的运行时事件订阅要等 runtime 真正交接完成再放行。
 *
 * <p>JEI 在启动过程中会注册一个「runtime 可用」事件的消费者；后台线程先跑完注册、
 * 主线程稍后才执行 {@code Internal.setRuntime(...)}。如果消费者在 runtime 还为空时被触发，
 * 插件会拿到半成品 runtime。这里把注册的 Consumer 包一层：</p>
 * <ul>
 *   <li>runtime 已存在 → 正常放行（不在后台线程时直接执行）；</li>
 *   <li>仍在后台线程 → 投递到主线程再执行；</li>
 *   <li>runtime 还不存在 → 丢弃该事件（后续 setRuntime 时会再发一次）。</li>
 * </ul>
 */
@Mixin(value = RuntimeEventSubscriptions.class, remap = false)
public abstract class RuntimeEventSubscriptionsMixin
{
    @ModifyVariable(method = "register", at = @At("HEAD"), argsOnly = true)
    private static Consumer<Event> betterExperience$deferRuntimeEvent(Consumer<Event> consumer)
    {
        return event -> {
            if (!AsyncJeiStart.inWorker())
            {
                consumer.accept(event);
                return;
            }

            if (Internal.getOptionalJeiRuntime().isEmpty())
            {
                return;
            }

            AsyncJeiStart.onRenderThread(() -> consumer.accept(event));
        };
    }
}
