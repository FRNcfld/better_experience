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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 砂轮「快速参考」页：一个附魔一条记录。
 *
 * <p>原版 JEI 的砂轮祛魔页按「可损坏物品 × 附魔」展开，是四族里最大的一族；
 * 这里压成「一个附魔一条」，只展示能看懂的摘要：附魔名、最高等级、适配物品、
 * 是否消耗经验（砂轮不消耗）、以及能否与已有附魔合并。</p>
 */
public class GrindstoneReferenceCategory implements IRecipeCategory<EnchantmentReference>
{
    private static final int WIDTH = 176;
    private static final int HEIGHT = 96;
    private static final int SLOT_Y = 72;

    public static final RecipeType<EnchantmentReference> TYPE = new RecipeType<>(
            new ResourceLocation(BetterExperience.MOD_ID, "grindstone_reference"),
            EnchantmentReference.class);

    private final IDrawable background;
    private final IDrawable icon;

    public GrindstoneReferenceCategory(IGuiHelper helper)
    {
        this.background = helper.createBlankDrawable(WIDTH, HEIGHT);
        this.icon = helper.createDrawableItemStack(Items.GRINDSTONE.getDefaultInstance());
    }

    @Override
    public RecipeType<EnchantmentReference> getRecipeType()
    {
        return TYPE;
    }

    @Override
    public Component getTitle()
    {
        return Component.translatable("jei.better_experience.category.grindstone_reference");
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
                .addItemStack(ReferenceRenderer.enchantedSampleOf(recipe));

        ItemStack clean = recipe.sampleItems().get(0).copy();
        builder.addSlot(RecipeIngredientRole.OUTPUT, 26, SLOT_Y)
                .addItemStack(clean);
    }

    @Override
    public void draw(EnchantmentReference recipe, IRecipeSlotsView slotsView, GuiGraphics graphics,
                     double mouseX, double mouseY)
    {
        ReferenceRenderer.drawLines(graphics, recipe, false);
    }
}
