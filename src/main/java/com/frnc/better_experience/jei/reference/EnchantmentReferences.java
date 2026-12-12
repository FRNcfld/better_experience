package com.frnc.better_experience.jei.reference;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * 从注册表里构建快速参考页的数据。
 *
 * <p>先把「可附魔物品」列表算一次，再给每个附魔挑最多 3 个代表物品，
 * 避免「附魔数 × 物品数」的重复扫描。找不到任何适配物品的附魔不生成条目。</p>
 */
public final class EnchantmentReferences
{
    private static final int MAX_SAMPLE_ITEMS = 3;
    private static final int MAX_CONFLICTS = 3;

    private EnchantmentReferences()
    {
    }

    /**
     * @param anvil true = 铁砧页（计算基础等级代价）；false = 砂轮页（代价固定 0）
     */
    public static List<EnchantmentReference> build(boolean anvil)
    {
        List<Enchantment> enchantments = new ArrayList<>(ForgeRegistries.ENCHANTMENTS.getValues());
        List<ItemStack> candidateItems = collectCandidateItems();

        List<EnchantmentReference> references = new ArrayList<>();

        for (Enchantment enchantment : enchantments)
        {
            if (enchantment == null)
            {
                continue;
            }

            int maxLevel = Math.max(1, enchantment.getMaxLevel());
            List<ItemStack> samples = collectSampleItems(enchantment, candidateItems);

            if (samples.isEmpty())
            {
                continue;
            }

            List<Enchantment> conflicts = collectConflicts(enchantment, enchantments);

            int minCost = anvil ? enchantment.getMinCost(1) : 0;
            int maxCost = anvil ? enchantment.getMaxCost(maxLevel) : 0;

            references.add(new EnchantmentReference(
                    enchantment, maxLevel, samples, minCost, maxCost, conflicts));
        }

        return references;
    }

    /** 可附魔物品只算一次；附魔书/书/空气不是「目标物品」。 */
    private static List<ItemStack> collectCandidateItems()
    {
        List<ItemStack> items = new ArrayList<>();

        for (var item : ForgeRegistries.ITEMS.getValues())
        {
            if (item == Items.AIR || item == Items.ENCHANTED_BOOK || item == Items.BOOK)
            {
                continue;
            }

            ItemStack stack = new ItemStack(item);
            if (!stack.isEmpty() && stack.isEnchantable())
            {
                items.add(stack);
            }
        }

        return items;
    }

    private static List<ItemStack> collectSampleItems(Enchantment enchantment, List<ItemStack> candidates)
    {
        List<ItemStack> samples = new ArrayList<>();

        for (ItemStack stack : candidates)
        {
            if (!enchantment.canEnchant(stack))
            {
                continue;
            }

            samples.add(stack);
            if (samples.size() >= MAX_SAMPLE_ITEMS)
            {
                break;
            }
        }

        return samples;
    }

    private static List<Enchantment> collectConflicts(Enchantment enchantment, List<Enchantment> all)
    {
        List<Enchantment> conflicts = new ArrayList<>();

        for (Enchantment other : all)
        {
            if (other == null || other == enchantment)
            {
                continue;
            }

            if (!enchantment.isCompatibleWith(other))
            {
                conflicts.add(other);
                if (conflicts.size() >= MAX_CONFLICTS)
                {
                    break;
                }
            }
        }

        return conflicts;
    }
}
