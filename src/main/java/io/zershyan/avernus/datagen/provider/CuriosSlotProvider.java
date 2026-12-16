package io.zershyan.avernus.datagen.provider;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.zershyan.avernus.Avernus;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.DataProvider;
import net.minecraft.data.PackOutput;
import org.jetbrains.annotations.NotNull;

import java.util.concurrent.CompletableFuture;

/** 为玩家添加专用的 Curios 镜子槽并定义槽位；Curios 未安装时该数据不被读取。 */
public class CuriosSlotProvider implements DataProvider {
    private static final String SLOT = "mirror";
    private final PackOutput.PathProvider entities;
    private final PackOutput.PathProvider slots;

    public CuriosSlotProvider(PackOutput output) {
        this.entities = output.createPathProvider(PackOutput.Target.DATA_PACK, "curios/entities");
        this.slots = output.createPathProvider(PackOutput.Target.DATA_PACK, "curios/slots");
    }

    @Override
    public @NotNull CompletableFuture<?> run(@NotNull CachedOutput output) {
        JsonObject entity = new JsonObject();
        JsonArray entityNames = new JsonArray();
        entityNames.add("player");
        JsonArray entitySlots = new JsonArray();
        entitySlots.add("body");
        entitySlots.add(SLOT);
        entity.add("entities", entityNames);
        entity.add("slots", entitySlots);

        JsonObject slot = new JsonObject();
        slot.addProperty("order", 220);
        slot.addProperty("icon", "avernus:slot/mirror");
        JsonArray validators = new JsonArray();
        validators.add("curios:tag");
        slot.add("validators", validators);

        return CompletableFuture.allOf(
                DataProvider.saveStable(output, entity, this.entities.json(Avernus.id("player"))),
                DataProvider.saveStable(output, slot, this.slots.json(Avernus.id(SLOT))));
    }

    @Override
    public @NotNull String getName() {
        return "Avernus Curios Slots";
    }
}
