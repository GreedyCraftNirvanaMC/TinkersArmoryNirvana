/* SPDX-License-Identifier: LGPL-3.0-or-later */
package com.gctn.tinkersarmorynirvana.station;

import com.gctn.tinkersarmorynirvana.ArmoryContent;
import com.gctn.tinkersarmorynirvana.api.ArmorExtensions;
import com.gctn.tconstruct.TinkersNirvana;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.config.ModConfigs;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.function.IntSupplier;

public class ArmoryStationBlockEntity extends BaseContainerBlockEntity {
    private NonNullList<ItemStack> items = NonNullList.withSize(6, ItemStack.EMPTY);
    private ItemStack deconstructing = ItemStack.EMPTY;
    private final NonNullList<ItemStack> partPreview = NonNullList.withSize(6, ItemStack.EMPTY);
    private int selection;
    public ArmoryStationBlockEntity(BlockPos pos, BlockState state) { super(ArmoryContent.STATION_ENTITY.get(), pos, state); }
    public boolean forge() { return getBlockState().is(ArmoryContent.FORGE.get()); }
    @Override public int getContainerSize() { return 6; }
    @Override protected NonNullList<ItemStack> getItems() { return items; }
    @Override protected void setItems(NonNullList<ItemStack> items) { this.items = items; }
    @Override protected Component getDefaultName() { return Component.translatable(forge() ? "block.conarm.armorforge" : "block.conarm.armorstation"); }
    @Override protected AbstractContainerMenu createMenu(int id, Inventory inventory) { return new ArmoryMenu(id, inventory, this); }
    public int selection() { return selection; }
    public void selection(int value) { if (ArmoryStationLayout.valid(value) && !deconstructing()) { selection = value; setChanged(); } }
    public boolean deconstructing() { return !deconstructing.isEmpty(); }
    public ItemStack source() { return deconstructing; }
    public ItemStack preview(int slot) { return partPreview.get(slot); }
    public boolean canDeconstruct(ItemStack stack) {
        if (!com.gctn.tconstruct.Config.DECONSTRUCT_TOOLS.get() || selection != 0 || deconstructing() || !isEmpty()
                || !com.gctn.tinkersarmorynirvana.armor.ArmorData.initialized(stack)
                || com.gctn.tinkersarmorynirvana.armor.ArmorData.broken(stack) || stack.isDamaged()
                || !UpgradeRequirements.metBy(stack)) { return false; }
        // 分解会丢弃强化；有实际配件库存的护甲必须先取空，避免把玩家的物品一起销毁。
        var inventories = com.gctn.tinkersarmorynirvana.armor.ArmorStorage.read(stack).getCompound("Inventories");
        for (String key : inventories.getAllKeys()) { if (!inventories.getCompound(key).isEmpty()) { return false; } }
        return true;
    }

    private static final class UpgradeRequirements {
        // 首次检查时匠魂已加载公共配置。保留配置项引用以跟随重载，兼容没有这两个字段的旧版 1.0.8。
        private static final IntSupplier XP = requirement("tools.deconstructXPRequirement");
        private static final IntSupplier LEVEL = requirement("tools.deconstructLevelRequirement");

        private static IntSupplier requirement(String path) {
            for (var config : ModConfigs.getModConfigs(TinkersNirvana.MODID)) {
                if (config.getType() == ModConfig.Type.COMMON && config.getSpec() instanceof ModConfigSpec spec
                        && spec.getValues().get(path) instanceof ModConfigSpec.IntValue value) { return value; }
            }
            return () -> 0;
        }

        private static boolean metBy(ItemStack stack) {
            int xp = XP.getAsInt(), level = LEVEL.getAsInt();
            if ((xp == 0 && level == 0) || !ModList.get().isLoaded("tinkerstoolupgrade")) { return true; }
            // 升级后只计算尚未花掉的经验。已装附属但尚未获得进度的护甲按零级、零经验处理。
            var progress = ArmorExtensions.read(stack, "tinkerstoolupgrade:progression");
            return (xp == 0 || progress.getLong("Experience") >= xp) && (level == 0 || progress.getInt("Level") >= level);
        }
    }

    public boolean beginDeconstruction(ItemStack stack) {
        if (!canDeconstruct(stack)) { return false; }
        deconstructing = stack.copyWithCount(1); rebuildPreview(); setChanged(); return true;
    }
    private void rebuildPreview() {
        partPreview.clear();
        if (!com.gctn.tinkersarmorynirvana.armor.ArmorData.initialized(deconstructing)) { return; }
        var data = com.gctn.tinkersarmorynirvana.armor.ArmorData.read(deconstructing);
        var armor = (com.gctn.tinkersarmorynirvana.armor.ModularArmorItem) deconstructing.getItem();
        String core = switch (armor.getEquipmentSlot()) { case HEAD -> "helmet_core"; case CHEST -> "chest_core"; case LEGS -> "leggings_core"; default -> "boots_core"; };
        String[] parts = {core, "armor_plate", "armor_trim"}, keys = {"Core", "Plates", "Trim"};
        for (String key : keys) { if (com.gctn.tinkersarmorynirvana.api.ArmoryRegistry.material(data.getString(key)) == null) { return; } }
        for (int i = 0; i < 3; i++) { partPreview.set(i, ArmoryContent.PARTS.get(parts[i]).get().create(data.getString(keys[i]))); }
    }
    public ItemStack cancelDeconstruction() {
        ItemStack result = deconstructing; deconstructing = ItemStack.EMPTY; partPreview.clear(); setChanged(); return result;
    }
    public void takeDeconstructedParts() {
        if (!deconstructing()) { return; }
        // 所有预览部件一次性实化，同时销毁唯一原件。其余槽位中的预览从来不是额外的真实库存。
        for (int i = 0; i < 6; i++) { items.set(i, partPreview.get(i).copy()); }
        deconstructing = ItemStack.EMPTY; partPreview.clear(); setChanged();
    }
    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries); ContainerHelper.saveAllItems(tag, items, registries);
        tag.putInt("Selection", selection);
        if (!deconstructing.isEmpty()) { tag.put("DeconstructingStack", deconstructing.save(registries)); }
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries); items = NonNullList.withSize(6, ItemStack.EMPTY); ContainerHelper.loadAllItems(tag, items, registries);
        selection = ArmoryStationLayout.valid(tag.getInt("Selection")) ? tag.getInt("Selection") : 0;
        deconstructing = ItemStack.parseOptional(registries, tag.getCompound("DeconstructingStack")); rebuildPreview();
    }
    @Override public boolean canPlaceItem(int slot, ItemStack stack) { return slot >= 0 && slot < 6 && !deconstructing(); }
}
