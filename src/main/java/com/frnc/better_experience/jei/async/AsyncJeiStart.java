package com.frnc.better_experience.jei.async;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;

/**
 * JEI 后台启动的状态机。
 *
 * <p>原理：{@code JeiStarter#start()} 的 HEAD 被 mixin 拦截；主线程第一次进入时不起加载，
 * 而是起一个 daemon 线程再调用一次 {@code start()}（本类的 {@link #inWorker()} 为真，
 * mixin 放行），主线程那次调用直接 cancel。于是 JEI 的插件加载、分类与配方注册都在后台跑。</p>
 *
 * <p>JEI 内部有三处必须回到主线程：</p>
 * <ul>
 *   <li>{@code PluginCaller.callOnPlugins(...)} 的运行时交接（发送 IJeiRuntime）；</li>
 *   <li>{@code Internal.setRuntime(...)}；</li>
 *   <li>{@code JeiStarter.verifyClientRecipes(...)}。</li>
 * </ul>
 * 这些点由 mixin 用 {@link #onRenderThread(Runnable)} 投递回主线程并同步等待。
 * 另外白名单插件（默认 KubeJS 与 Spore 的 JEI 插件）的每一次回调也走这条路。</p>
 *
 * <p>失败策略：后台线程抛任何异常 → 放弃本次后台结果（{@code abandon}），
 * 然后在主线程同步重跑一次 {@code start()}，并置位 {@link #syncFallback()}
 * 让这一轮不再被拦截。宁可退化成原版，也不把半初始化的 JEI 留给玩家。</p>
 */
public final class AsyncJeiStart
{
    private static final Logger LOGGER = LogUtils.getLogger();

    private static final ThreadLocal<Boolean> IN_WORKER = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private static volatile Thread worker;
    private static volatile boolean cancelled;
    private static volatile boolean syncFallback;

    private AsyncJeiStart()
    {
    }

    /** 当前线程是不是后台加载线程。 */
    public static boolean inWorker()
    {
        return IN_WORKER.get();
    }

    /** 是否正在「失败后退回主线程重跑」的窗口里；此期间不再拦截 start()。 */
    public static boolean syncFallback()
    {
        return syncFallback;
    }

    /**
     * @param task        实际执行的任务（通常是 {@code JeiStarter::start}）
     * @param abandon     取消/失败时的清理动作（通知 JEI 放弃本次启动）
     * @param stillWanted 启动前检查是否还应该继续（返回 false 表示不再需要）
     */
    public static void launch(Runnable task, Runnable abandon, BooleanSupplier stillWanted)
    {
        cancelAndWait();
        cancelled = false;
        final long begin = System.nanoTime();

        Thread thread = new Thread(() -> runInWorker(task, begin, abandon, stillWanted), "BetterExperience JEI start");
        thread.setDaemon(true);
        worker = thread;
        thread.start();
    }

    private static void runInWorker(Runnable task, long begin, Runnable abandon, BooleanSupplier stillWanted)
    {
        IN_WORKER.set(Boolean.TRUE);
        try
        {
            task.run();
            LOGGER.info("[BetterExperience] JEI 已在后台完成加载，用时 {} ms",
                    (System.nanoTime() - begin) / 1_000_000L);
        }
        catch (Abort abort)
        {
            abandon.run();
            LOGGER.info("[BetterExperience] 后台 JEI 加载已取消");
        }
        catch (Throwable error)
        {
            LOGGER.error("[BetterExperience] 后台 JEI 加载失败，改为在主线程重新加载", error);
            abandon.run();
            if (!cancelled)
            {
                Minecraft.getInstance().execute(() -> {
                    if (cancelled || stillWanted.getAsBoolean())
                    {
                        return;
                    }
                    syncFallback = true;
                    try
                    {
                        task.run();
                    }
                    finally
                    {
                        syncFallback = false;
                    }
                });
            }
        }
        finally
        {
            IN_WORKER.remove();
        }
    }

    /** 取消后台加载并等待线程退出；在退出世界 / 关游戏时调用，避免读到已释放的 Level。 */
    public static void cancelAndWait()
    {
        Thread thread = worker;
        if (thread == null || thread == Thread.currentThread())
        {
            return;
        }

        cancelled = true;
        boolean interrupted = false;
        while (thread.isAlive())
        {
            try
            {
                thread.join();
            }
            catch (InterruptedException e)
            {
                interrupted = true;
            }
        }
        worker = null;
        if (interrupted)
        {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * 把任务投到主线程执行并等待完成。
     *
     * <p>不在后台线程时直接执行（等价于没有异步，保持原版行为）。</p>
     */
    public static void onRenderThread(Runnable task)
    {
        if (!inWorker())
        {
            task.run();
            return;
        }

        if (cancelled)
        {
            throw new Abort();
        }

        FutureTask<Void> future = new FutureTask<>(task, null);
        Minecraft.getInstance().execute(future);

        while (true)
        {
            try
            {
                future.get(50L, TimeUnit.MILLISECONDS);
                return;
            }
            catch (TimeoutException ignored)
            {
                // 主线程还在忙（例如正在渲染加载界面），继续等
            }
            catch (InterruptedException e)
            {
                if (cancelled && future.cancel(false))
                {
                    throw new Abort();
                }
                Thread.currentThread().interrupt();
                throw new Abort();
            }
            catch (ExecutionException e)
            {
                Throwable cause = e.getCause();
                if (cause instanceof RuntimeException runtimeException)
                {
                    throw runtimeException;
                }
                if (cause instanceof Error error)
                {
                    throw error;
                }
                throw new IllegalStateException(cause);
            }
        }
    }

    /** 后台加载被取消时抛出，用来把后台线程从 JEI 的调用栈里干净地弹出来。 */
    public static final class Abort extends RuntimeException
    {
        public Abort()
        {
            super("JEI background start aborted", null, false, false);
        }
    }
}
