package com.frnc.better_experience.jei.reference;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;

import java.util.List;

/**
 * 快速参考页的一条记录：一个附魔一行。
 *
 * <p>原版 JEI 的铁砧/砂轮页是按「物品 × 附魔 × 等级」展开的（大包可到几十万条），
 * 这里压缩成「一个附魔一条」，条数只随附魔数量增长，用来承载同样的信息：</p>
 * <ul>
 *   <li>附魔名（{@link #enchantment()}）；</li>
 *   <li>最高等级（{@link #maxLevel()}）；</li>
 *   <li>适配物品，最多取 3 个代表物品（{@link #sampleItems()}）；</li>
 *   <li>经验代价，铁砧用基础等级代价区间（{@link #minCost()}~{@link #maxCost()}），砂轮恒为 0；</li>
 *   <li>能否与已有附魔合并，冲突附魔最多列 3 个（{@link #conflicts()}）。</li>
 * </ul>
 */
public record EnchantmentReference(
        Enchantment enchantment,
        int maxLevel,
        List<ItemStack> sampleItems,
        int minCost,
        int maxCost,
        List<Enchantment> conflicts)
{
}
