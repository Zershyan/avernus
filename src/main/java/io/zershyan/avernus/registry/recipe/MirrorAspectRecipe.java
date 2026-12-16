package io.zershyan.avernus.registry.recipe;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.zershyan.avernus.registry.AvernusItems;
import io.zershyan.avernus.registry.AvernusRecipes;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapedRecipePattern;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;

import java.util.Map;

/** 工作台切换境相：中心任意镜子，周围八格同种材料，产出另一境相的镜子并保留境印、名字等全部组件。 */
public class MirrorAspectRecipe extends ShapedRecipe {
    private static final int CENTER = 4;

    private final Ingredient material;
    private final Ingredient mirror;

    public MirrorAspectRecipe(Ingredient material, ItemStack result) {
        this(material, Ingredient.of(AvernusItems.MIRRORS), result);
    }

    public MirrorAspectRecipe(Ingredient material, Ingredient mirror, ItemStack result) {
        super("mirror_aspect", CraftingBookCategory.EQUIPMENT, ShapedRecipePattern.of(
                Map.of('M', material, 'X', mirror), "MMM", "MXM", "MMM"), result);
        this.material = material;
        this.mirror = mirror;
    }

    public Ingredient material() {
        return material;
    }

    public Ingredient mirror() {
        return mirror;
    }

    private ItemStack result() {
        return getResultItem(null);
    }

    @Override
    public boolean matches(@NotNull CraftingInput input, @NotNull Level level) {
        return super.matches(input, level) && !input.getItem(CENTER).is(result().getItem());
    }

    @Override
    public @NotNull ItemStack assemble(CraftingInput input, HolderLookup.@NotNull Provider registries) {
        return input.getItem(CENTER).transmuteCopy(result().getItem(), 1);
    }

    @Override
    public @NotNull RecipeSerializer<?> getSerializer() {
        return AvernusRecipes.MIRROR_ASPECT.get();
    }

    public static final MapCodec<MirrorAspectRecipe> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Ingredient.CODEC_NONEMPTY.fieldOf("material").forGetter(MirrorAspectRecipe::material),
            ItemStack.STRICT_CODEC.fieldOf("result").forGetter(MirrorAspectRecipe::result)
    ).apply(instance, MirrorAspectRecipe::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, MirrorAspectRecipe> STREAM_CODEC = StreamCodec.composite(
            Ingredient.CONTENTS_STREAM_CODEC, MirrorAspectRecipe::material,
            // 网络包里发送已解析的物品列表：客户端在标签同步前就会读取中心格，直接用标签会缓存成空列表
            Ingredient.CONTENTS_STREAM_CODEC, MirrorAspectRecipe::mirror,
            ItemStack.STREAM_CODEC, MirrorAspectRecipe::result,
            MirrorAspectRecipe::new);
}
