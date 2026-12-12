package com.frnc.better_experience.jei.reference;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.item.EnchantedBookItem;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 快速参考页共用的绘制与堆叠构建工具。
 */
final class ReferenceRenderer
{
    private static final int TEXT_COLOR = 0x404040;
    private static final int LINE_HEIGHT = 12;

    private ReferenceRenderer()
    {
    }

    /** 在页面左上角依次画出 5 行说明：附魔 / 最高等级 / 适配物品 / 经验代价 / 可合并性。 */
    static void drawLines(GuiGraphics graphics, EnchantmentReference reference, boolean anvil)
    {
        var font = Minecraft.getInstance().font;
        int x = 4;
        int y = 4;

        graphics.drawString(font, Component.translatable(
                "jei.better_experience.reference.enchantment",
                Component.translatable(reference.enchantment().getDescriptionId())), x, y, TEXT_COLOR, false);
        y += LINE_HEIGHT;

        graphics.drawString(font, Component.translatable(
                "jei.better_experience.reference.max_level",
                reference.maxLevel()), x, y, TEXT_COLOR, false);
        y += LINE_HEIGHT;

        graphics.drawString(font, Component.translatable(
                "jei.better_experience.reference.items",
                joinItemNames(reference.sampleItems())), x, y, TEXT_COLOR, false);
        y += LINE_HEIGHT;

        Component cost = anvil
                ? Component.translatable("jei.better_experience.reference.anvil_cost",
                reference.minCost(), reference.maxCost())
                : Component.translatable("jei.better_experience.reference.grindstone_cost");
        graphics.drawString(font, cost, x, y, TEXT_COLOR, false);
        y += LINE_HEIGHT;

        Component combine = reference.conflicts().isEmpty()
                ? Component.translatable("jei.better_experience.reference.combine_yes")
                : Component.translatable("jei.better_experience.reference.combine_no",
                joinEnchantmentNames(reference.conflicts()));
        graphics.drawString(font, Component.translatable(
                "jei.better_experience.reference.combine", combine), x, y, TEXT_COLOR, false);
    }

    /** 该附魔最高等级的附魔书，作为铁砧页的「材料」槽。 */
    static ItemStack bookOf(EnchantmentReference reference)
    {
        return EnchantedBookItem.createForEnchantment(
                new EnchantmentInstance(reference.enchantment(), reference.maxLevel()));
    }

    /** 给代表物品打上该附魔（最高等级），用来说明「结果长什么样」。 */
    static ItemStack enchantedSampleOf(EnchantmentReference reference)
    {
        ItemStack stack = reference.sampleItems().get(0).copy();
        EnchantmentHelper.setEnchantments(Map.of(reference.enchantment(), reference.maxLevel()), stack);
        return stack;
    }

    private static String joinItemNames(List<ItemStack> stacks)
    {
        return truncate(stacks.stream()
                .map(stack -> stack.getHoverName().getString())
                .collect(Collectors.joining("、")));
    }

    private static String joinEnchantmentNames(List<Enchantment> enchantments)
    {
        return truncate(enchantments.stream()
                .map(enchantment -> Component.translatable(enchantment.getDescriptionId()).getString())
                .collect(Collectors.joining("、")));
    }

    /** 页面宽度只有 176 像素，过长的名字串直接截断，避免画到页面外。 */
    private static String truncate(String text)
    {
        final int maxLength = 26;
        return text.length() <= maxLength ? text : text.substring(0, maxLength - 1) + "…";
    }
}
