package io.zershyan.avernus.gametest;

import io.zershyan.avernus.Avernus;
import io.zershyan.avernus.api.AvernusApi;
import io.zershyan.avernus.compat.AvernusCompatFactory;
import io.zershyan.avernus.realm.RealmManager;
import io.zershyan.avernus.registry.AvernusItems;
import io.zershyan.avernus.registry.AvernusRealmAspects;
import io.zershyan.avernus.registry.AvernusRealmTraits;
import io.zershyan.avernus.api.realm.MirrorForm;
import io.zershyan.avernus.api.realm.RealmResult;
import io.zershyan.avernus.registry.realm_trait.builder.RealmTrait;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.inventory.SmithingMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.RegistryObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@PrefixGameTestTemplate(false)
@GameTestHolder(Avernus.MODID)
public final class GameplayAcceptanceScenarios {
    @GameTest(templateNamespace = "avernus", template = "empty", batch = "re_audit_path_target", timeoutTicks = 250)
    public static void groundNavigationAcceptsVirtualAirAtGoal(GameTestHelper helper) {
        for (int x = 3; x <= 9; x++) for (int z = 2; z <= 12; z++) helper.setBlock(x, 1, z, Blocks.STONE);
        for (int y = 2; y <= 6; y++) helper.setBlock(6, y, 10, Blocks.STONE);
        var owner = helper.spawnWithNoFreeWill(EntityType.PIG, new Vec3(6.5, 2.0, 3.5));
        var walker = helper.spawnWithNoFreeWill(EntityType.PIG, new Vec3(6.5, 2.0, 6.5));
        var level = helper.getLevel();
        var form = new MirrorForm(AvernusRealmAspects.UMBRAL.getId(), List.of());
        helper.assertTrue(RealmManager.open(owner, form) == RealmResult.OPENED, "测试领域应开启");
        var realm = Objects.requireNonNull(RealmManager.find(level.getServer(), owner.getUUID()));
        BlockPos target = helper.absolutePos(new BlockPos(6, 2, 10));
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(realm.covers(target.getX(), target.getZ(), level.getGameTime()), "目标列须已覆盖"))
                .thenExecute(() -> {
                    try {
                        helper.assertTrue(walker.onGround(), "寻路生物须已站稳");
                        var path = walker.getNavigation().createPath(target, 0);
                        helper.assertTrue(path != null && target.equals(path.getTarget()) && path.canReach(),
                                "有效空气列的地面目标不能被真实石柱抬高：目标=" + target + "，计算目标=" + (path == null ? "无" : path.getTarget()));
                    } finally {
                        RealmManager.emergencyClose(level, realm);
                    }
                }).thenSucceed();
    }

    @GameTest(templateNamespace = "avernus", template = "empty", batch = "re_audit_recipes", timeoutTicks = 250)
    public static void recipesPreserveNameAndRejectConflicts(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = testPlayer(helper);
        var smith = new SmithingMenu(1, player.getInventory());
        var empty = new ItemStack(AvernusItems.UMBRAL_MIRROR.get());
        var name = Component.literal("复审镜");
        empty.setHoverName(name);
        helper.assertTrue(smith.getSlot(0).mayPlace(new ItemStack(Items.FEATHER)) && smith.getSlot(1).mayPlace(empty), "应能放入羽毛和镜子");
        player.getInventory().setItem(0, empty);
        player.getInventory().setItem(1, new ItemStack(sigil(AvernusRealmTraits.WEAK_WATER), 2));
        helper.assertTrue(!smith.quickMoveStack(player, 31).isEmpty() && !smith.quickMoveStack(player, 32).isEmpty(), "快捷移入失败");
        var weakWater = AvernusRealmTraits.WEAK_WATER.getId();
        var output = smith.quickMoveStack(player, smith.getResultSlot());
        helper.assertTrue(AvernusApi.isMirror(output) && hasTrait(output, weakWater) && output.getHoverName().equals(name), "模板留空应添加弱水并保留名字");
        helper.assertTrue(smith.getSlot(2).getItem().getCount() == 1 && !smith.getSlot(1).hasItem(), "快捷取出时只消耗一份材料和输入镜");
        smith.getSlot(1).set(output.copy());
        helper.assertFalse(smith.getSlot(3).hasItem(), "重复添加弱水不得有结果");
        smith.getSlot(2).set(new ItemStack(sigil(AvernusRealmTraits.BOUNDLESS)));
        helper.assertFalse(smith.getSlot(3).hasItem(), "弱水和无垠不能共存");
        smith.getSlot(2).set(new ItemStack(sigil(AvernusRealmTraits.WEAK_WATER)));
        smith.getSlot(0).set(new ItemStack(Items.FEATHER));
        var stripped = smith.quickMoveStack(player, 3);
        helper.assertTrue(AvernusApi.isMirror(stripped) && !hasTrait(stripped, weakWater)
                && stripped.getHoverName().equals(name), "添加羽毛应移除弱水并保留名字");
        helper.assertTrue(!smith.getSlot(0).hasItem() && !smith.getSlot(1).hasItem() && !smith.getSlot(2).hasItem(), "拆除必须消耗三种输入");
        var menu = new net.minecraft.world.inventory.AbstractContainerMenu(null, -1) {
            @Override
            public ItemStack quickMoveStack(net.minecraft.world.entity.player.Player p, int index) {
                return ItemStack.EMPTY;
            }

            @Override
            public boolean stillValid(net.minecraft.world.entity.player.Player p) {
                return true;
            }
        };
        var input = new TransientCraftingContainer(menu, 3, 3);
        for (int i = 0; i < 9; i++) input.setItem(i, i == 4 ? output : new ItemStack(Items.BLAZE_POWDER));
        var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level).orElseThrow();
        var infernal = recipe.assemble(input, level.registryAccess());
        helper.assertTrue(infernal.is(AvernusItems.INFERNAL_MIRROR.get()) && hasTrait(infernal, weakWater) && infernal.getHoverName().equals(name), "工作台只改境相");
        helper.succeed();
    }

    @GameTest(templateNamespace = "avernus", template = "empty", batch = "re_audit_curios_body", timeoutTicks = 250)
    public static void optionalCuriosFindsOnlyWornChestMirror(GameTestHelper helper) {
        var player = testPlayer(helper);
        var mirror = new ItemStack(AvernusItems.UMBRAL_MIRROR.get());
        player.getInventory().setItem(0, mirror);
        if (!AvernusCompatFactory.CURIOS.isModLoaded()) {
            helper.assertTrue(AvernusCompatFactory.CURIOS.findWornMirror(player).isEmpty(), "未装 Curios 时只降级为空");
            helper.succeed();
            return;
        }
        CuriosFixture.verify(helper, player, mirror);
    }

    private static net.minecraftforge.common.util.FakePlayer testPlayer(GameTestHelper helper) {
        return net.minecraftforge.common.util.FakePlayerFactory.get(helper.getLevel(),
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "test-player"));
    }

    private static Item sigil(RegistryObject<RealmTrait> trait) {
        return AvernusItems.SIGILS.get(trait).get();
    }

    private static boolean hasTrait(ItemStack stack, ResourceLocation trait) {
        return AvernusApi.formOf(stack).map(form -> form.hasTrait(trait)).orElse(false);
    }

    private static final class CuriosFixture {
        static void verify(GameTestHelper helper, net.minecraft.world.entity.player.Player player, ItemStack mirror) {
            var stack = new ItemStack(AvernusItems.SILENT_MIRROR.get());
            var inventory = top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(player).orElse(null);
            helper.assertTrue(inventory != null, "应取得 Curios 物品处理器");
            var slot = inventory.getStacksHandler("mirror").orElse(null);
            helper.assertTrue(slot != null, "应有镜子槽");
            helper.assertTrue(slot.getStacks().getSlots() > 0 && slot.getStacks().isItemValid(0, stack), "数据生成的标签和槽允许佩戴镜子");
            var head = inventory.getStacksHandler("head").orElseThrow();
            helper.assertTrue(head.getStacks().getSlots() > 0 && head.getStacks().isItemValid(0, mirror), "测试须允许额外的头饰槽佩戴镜子");
            slot.getStacks().setStackInSlot(0, stack);
            helper.assertTrue(ItemStack.matches(AvernusCompatFactory.CURIOS.findWornMirror(player), stack), "镜子槽独占时应返回胸前镜子的形态");
            slot.getStacks().setStackInSlot(0, ItemStack.EMPTY);
            if (slot.getCosmeticStacks().getSlots() > 0) {
                slot.getCosmeticStacks().setStackInSlot(0, stack);
                helper.assertTrue(AvernusCompatFactory.CURIOS.findWornMirror(player).isEmpty(), "装饰槽不生效");
            }
            helper.runAfterDelay(2, () -> {
                slot.getStacks().setStackInSlot(0, ItemStack.EMPTY);
                head.getStacks().setStackInSlot(0, mirror.copy());
                helper.runAfterDelay(2, () -> {
                    var found = AvernusCompatFactory.CURIOS.findWornMirror(player);
                    helper.assertTrue(found.isEmpty(), "仅头饰佩戴镜子却被镜子槽查找返回：" + found);
                    helper.succeed();
                });
            });
        }
    }
}
