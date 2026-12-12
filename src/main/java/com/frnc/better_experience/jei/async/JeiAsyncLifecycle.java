package com.frnc.better_experience.jei.async;

import com.frnc.better_experience.BetterExperience;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 退出世界时的安全网：如果 JEI 还在后台加载，先把它掐掉再卸载世界。
 *
 * <p>{@code JeiStarter#stop()} 也会做同样的等待，但世界退出不一定会走到那里；
 * 这里兜一层，避免后台线程在 Level / 注册表被释放后继续读它们。</p>
 */
@Mod.EventBusSubscriber(modid = BetterExperience.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class JeiAsyncLifecycle
{
    private JeiAsyncLifecycle()
    {
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event)
    {
        AsyncJeiStart.cancelAndWait();
    }
}
