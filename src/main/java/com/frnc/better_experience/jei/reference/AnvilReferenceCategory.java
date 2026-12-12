package com.frnc.better_experience.jei.reference;

import com.frnc.better_experience.BetterExperience;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;

import java.util.List;

/**
 * 铁砧「快速参考」页：一个附魔一条记录，替代 JEI 按「物品 × 附魔 × 等级」展开的合成配方。
 *
 * <p>页面结构（与 jei_commands 的铁砧代理页同一思路：只列能一眼看懂的摘要，不做穷举）：</p>
 * <pre>
 * 附魔：锋利
 * 最高等级：5
 * 适配物品：铁剑、钻石剑、下界合金剑
 * 经验代价：附魔书合成基础代价 1~21 级
 * 可与已有附魔合并：否（锋利、节肢杀手 冲突）
 *                [书][剑][剑][剑]      [附魔后的剑]
 * </pre>
 */
public class AnvilReferenceCategory implements IRecipeCategory<EnchantmentReference>
{
    private static final int WIDTH = 176;
    private static final int HEIGHT = 96;
    private static final int SLOT_Y = 72;

    public static final RecipeType<EnchantmentReference> TYPE = new RecipeType<>(
            new ResourceLocation(BetterExperience.MOD_ID, "anvil_reference"),
            EnchantmentReference.class);

    private final IDrawable background;
    private final IDrawable icon;

    public AnvilReferenceCategory(IGuiHelper helper)
    {
        this.background = helper.createBlankDrawable(WIDTH, HEIGHT);
        this.icon = helper.createDrawableItemStack(Items.ANVIL.getDefaultInstance());
    }

    @Override
    public RecipeType<EnchantmentReference> getRecipeType()
    {
        return TYPE;
    }

    @Override
    public Component getTitle()
    {
        return Component.translatable("jei.better_experience.category.anvil_reference");
    }

    @Override
    public IDrawable getBackground()
    {
        return background;
    }

    @Override
    public IDrawable getIcon()
    {
        return icon;
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, EnchantmentReference recipe, IFocusGroup focuses)
    {
        builder.addSlot(RecipeIngredientRole.INPUT, 4, SLOT_Y)
                .addItemStack(ReferenceRenderer.bookOf(recipe));

        List<net.minecraft.world.item.ItemStack> samples = recipe.sampleItems();
        for (int i = 0; i < samples.size(); i++)
        {
            builder.addSlot(RecipeIngredientRole.INPUT, 26 + i * 22, SLOT_Y)
                    .addItemStack(samples.get(i));
        }

        builder.addSlot(RecipeIngredientRole.OUTPUT, 132, SLOT_Y)
                .addItemStack(ReferenceRenderer.enchantedSampleOf(recipe));
    }

    @Override
    public void draw(EnchantmentReference recipe, IRecipeSlotsView slotsView, GuiGraphics graphics,
                     double mouseX, double mouseY)
    {
        ReferenceRenderer.drawLines(graphics, recipe, true);
    }
}
