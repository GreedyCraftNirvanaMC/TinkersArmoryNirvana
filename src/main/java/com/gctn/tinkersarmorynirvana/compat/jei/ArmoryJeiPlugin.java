/* SPDX-License-Identifier: LGPL-3.0-or-later */
package com.gctn.tinkersarmorynirvana.compat.jei;

import com.gctn.tinkersarmorynirvana.ArmoryContent;
import com.gctn.tinkersarmorynirvana.api.ArmoryRegistry;
import com.gctn.tinkersarmorynirvana.armor.ArmorData;
import com.gctn.tinkersarmorynirvana.armor.ArmorPartItem;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.ingredients.subtypes.ISubtypeInterpreter;
import mezz.jei.api.ingredients.subtypes.UidContext;
import mezz.jei.api.registration.ISubtypeRegistration;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

@JeiPlugin
public final class ArmoryJeiPlugin implements IModPlugin {
    @Override public ResourceLocation getPluginUid() { return ArmoryContent.id("jei"); }

    @Override public void registerItemSubtypes(ISubtypeRegistration registration) {
        var materials = new Materials();
        ArmoryContent.PARTS.values().forEach(part -> registration.registerSubtypeInterpreter(part.get(), materials));
        ArmoryContent.ARMORS.values().forEach(armor -> registration.registerSubtypeInterpreter(armor.get(), materials));
    }

    private static final class Materials implements ISubtypeInterpreter<ItemStack> {
        @Override public Object getSubtypeData(ItemStack stack, UidContext context) {
            String key = key(stack);
            return key.isEmpty() ? null : key;
        }

        @Override public String getLegacyStringSubtypeInfo(ItemStack stack, UidContext context) { return key(stack); }

        private static String key(ItemStack stack) {
            if (stack == null || stack.isEmpty()) { return ""; }
            if (stack.getItem() instanceof ArmorPartItem) { return material(ArmorPartItem.material(stack)); }
            // 只按组装顺序区分三种材料，避免耐久、强化、升级和背包内容影响配方匹配。
            var data = ArmorData.read(stack);
            String core = material(data.getString("Core"));
            String plates = material(data.getString("Plates"));
            String trim = material(data.getString("Trim"));
            if (core.isEmpty() || plates.isEmpty() || trim.isEmpty()) { return ""; }
            // 材料 ID 可含命名空间分隔符，沿用匠魂工具的长度前缀编码。
            return encode(core) + encode(plates) + encode(trim);
        }

        private static String material(String id) {
            if (id == null || id.isBlank()) { return ""; }
            return id.indexOf(':') < 0 ? id : ArmoryRegistry.materialId(id);
        }
        private static String encode(String id) { return id.length() + ":" + id; }
    }
}
