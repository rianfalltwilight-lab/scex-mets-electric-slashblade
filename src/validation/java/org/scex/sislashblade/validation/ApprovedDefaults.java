package org.scex.sislashblade.validation;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.TreeMap;
import java.util.TreeSet;
import mods.flammpfeil.slashblade.capability.slashblade.BladeStateAccess;
import mods.flammpfeil.slashblade.recipe.SlashBladeShapedRecipe;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import org.scex.sislashblade.BladeSpec;

/** 人工批准基准；不从被测 BladeSpec、配方或数据生成器推导预期。 */
public final class ApprovedDefaults {
    private static final JsonObject BLADES=load();
    private ApprovedDefaults() {}
    private static JsonObject load() {
        var input=ApprovedDefaults.class.getResourceAsStream("/si-slashblade-approved-defaults.json");
        if(input==null)throw new IllegalStateException("缺少独立默认规则基准");
        try(var reader=new InputStreamReader(input,StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject().getAsJsonObject("blades");
        } catch(java.io.IOException error) {throw new IllegalStateException(error);}
    }
    private static void check(boolean passed,String message) {if(!passed)throw new AssertionError(message);}
    public static void inventory(List<BladeSpec> specs) {
        var ids=specs.stream().map(BladeSpec::id).collect(java.util.stream.Collectors.toSet());
        check(ids.equals(BLADES.keySet()) && specs.size()==BLADES.size(),"注册刀清单偏离批准基准");
    }
    public static void blade(BladeSpec spec,ItemStack stack) {
        var expected=BLADES.getAsJsonObject(spec.id());
        check(spec.capacity()==expected.get("capacity").getAsLong() && spec.transfer()==expected.get("transfer").getAsLong()
            && spec.tier()==expected.get("tier").getAsInt() && spec.durability()==expected.get("durability").getAsInt()
            && spec.attack()==expected.get("attack").getAsFloat(),"刀基础参数偏离批准基准："+spec.id());
        var state=BladeStateAccess.of(stack).orElseThrow();
        check(state.getSlashArtsKey().toString().equals(expected.get("art").getAsString()),"默认 SA 错误："+spec.id());
        var effects=new TreeSet<String>();expected.getAsJsonArray("effects").forEach(value->effects.add(value.getAsString()));
        check(effects.equals(state.getSpecialEffects().stream().map(Object::toString).collect(java.util.stream.Collectors.toSet())),"默认 SE 错误："+spec.id());
        var enchantments=new TreeMap<String,Integer>();
        stack.getEnchantments().entrySet().forEach(entry->enchantments.put(entry.getKey().unwrapKey().orElseThrow().location().toString(),entry.getIntValue()));
        var approved=new TreeMap<String,Integer>();expected.getAsJsonObject("enchantments").entrySet().forEach(entry->approved.put(entry.getKey(),entry.getValue().getAsInt()));
        check(enchantments.equals(approved),"默认附魔偏离批准基准："+spec.id()+" / "+enchantments);
    }
    public static void ingredient(String id,ItemStack input,SlashBladeShapedRecipe recipe,CraftingInput grid,ServerLevel world) {
        var expected=BLADES.getAsJsonObject(id).getAsJsonObject("input");
        var state=BladeStateAccess.of(input).orElseThrow();
        check(BuiltInRegistries.ITEM.getKey(input.getItem()).toString().equals(expected.get("item").getAsString()),"升级前置物品错误："+id);
        check(state.getKillCount()==expected.get("kill").getAsInt() && state.getProudSoulCount()==expected.get("proud_soul").getAsInt()
            && state.getRefine()==expected.get("refine").getAsInt(),"升级展示门槛偏离批准基准："+id);
        String previousName=state.getTranslationKey(),name=expected.get("name").getAsString();
        check(name.equals("slashblade:none")?previousName.isBlank():previousName.equals("item."+name.replace(':','.')),"前置铭刀展示错误："+id);
        try {
            state.setTranslationKey("item.si_slashblade.invalid_contract_name");
            check(!recipe.matches(grid,world),"前置铭刀限制失效："+id);
        } finally {state.setTranslationKey(previousName);}
        var original=input.getOrDefault(DataComponents.ENCHANTMENTS,net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY);
        for(var entry:expected.getAsJsonObject("enchantments").entrySet()) {
            var key=ResourceKey.create(Registries.ENCHANTMENT,ResourceLocation.parse(entry.getKey()));
            var enchantment=world.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(key);
            try {
                EnchantmentHelper.updateEnchantments(input,mutable->mutable.set(enchantment,entry.getValue().getAsInt()-1));
                check(!recipe.matches(grid,world),"前置附魔门槛失效："+id+" / "+entry.getKey());
            } finally {input.set(DataComponents.ENCHANTMENTS,original);}
        }
    }
}
