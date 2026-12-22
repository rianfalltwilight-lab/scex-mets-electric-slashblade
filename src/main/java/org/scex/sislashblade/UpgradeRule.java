package org.scex.sislashblade;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

/** Approved default upgrades; server recipe reloads remain authoritative at runtime. */
public record UpgradeRule(String output, String previous, int kills, int souls, int refine,
                          List<String> pattern, Map<Character, ResourceLocation> materials) {
    public UpgradeRule {
        pattern = List.copyOf(pattern);
        materials = Map.copyOf(materials);
    }

    public static final List<UpgradeRule> ALL = defaults();

    public static UpgradeRule forBlade(String id) {
        return ALL.stream().filter(rule -> rule.output().equals(id)).findFirst().orElseThrow();
    }

    public ResourceLocation inputItem() {
        return previous == null ? ResourceLocation.parse("slashblade:slashblade") : SISlashBlade.id(previous);
    }

    public Map<ResourceLocation, Integer> requiredEnchantments() {
        return previous == null ? Map.of() : BladeSpec.forId(previous).enchantments();
    }

    private static ResourceLocation normal(String path) { return ResourceLocation.parse("mio_icif:normal/item_" + path); }
    private static ResourceLocation resource(String path) { return ResourceLocation.parse("mio_icif:resource/item_" + path); }

    private static List<UpgradeRule> defaults() {
        var rules = new ArrayList<UpgradeRule>();
        rules.add(starter("trblade_first", "iron", "adv_lithium_battery"));
        rules.add(starter("fox_white", "golden", "lithium_battery"));
        rules.add(starter("fox_black", "tin", "lithium_battery"));
        rules.add(new UpgradeRule("hyperblade_second", "trblade_first", 300, 0, 0,
            List.of("CYC", "XBX", "CLC"), Map.of('X', resource("alloy_plate"), 'Y', normal("advcircuit"),
                'L', normal("crystal_lev0"), 'C', resource("niobium_titanium_plate"))));
        rules.add(new UpgradeRule("mrblade_final", "hyperblade_second", 1000, 0, 6,
            List.of("CAC", "YBY", "CLC"), Map.of('A', normal("super_circuit"), 'C', resource("iridium_plate"),
                'Y', resource("niobium_titanium_plate"), 'L', normal("lapotron_crystal_lev0"))));
        rules.add(new UpgradeRule("kineticenergyblade_final", "hyperblade_second", 1000, 0, 6,
            List.of("CYC", "XBX", "CLC"), Map.of('Y', normal("super_circuit"), 'C', resource("iridium_plate"),
                'X', ResourceLocation.parse("mio_icif:kugenerator/block_manual_kinetic_generator"),
                'L', normal("lapotron_crystal_lev0"))));
        rules.add(ultimate("bloodrev_extra", "mrblade_final", 1500, 10, ResourceLocation.parse("minecraft:nether_star")));
        rules.add(ultimate("craftrev_extra", "kineticenergyblade_final", 1600, 12, SISlashBlade.id("iridium_reflector_component")));
        rules.add(fox("fox_faerie", "fox_white", "diamond_block"));
        rules.add(fox("fox_elf", "fox_black", "emerald_block"));
        return List.copyOf(rules);
    }

    private static UpgradeRule starter(String id, String casing, String battery) {
        return new UpgradeRule(id, null, 70, 0, 0, List.of("XAX", "XBX", "CAC"),
            Map.of('X', resource(casing + "_casing"), 'A', normal("circuit"), 'C', normal(battery)));
    }

    private static UpgradeRule ultimate(String id, String previous, int kills, int refine, ResourceLocation end) {
        return new UpgradeRule(id, previous, kills, 5000, refine, List.of("XXC", "YBY", "CZZ"),
            Map.of('X', resource("super_iridium_compress_plate"), 'Z', resource("nano_living_metal"),
                'Y', normal("super_lapotron_crystal"), 'C', end));
    }

    private static UpgradeRule fox(String id, String previous, String block) {
        return new UpgradeRule(id, previous, 600, 6000, 6, List.of("CYC", "XBX", "CLC"),
            Map.of('X', ResourceLocation.withDefaultNamespace(block), 'Y', normal("advcircuit"),
                'L', normal("crystal_lev0"), 'C', resource("niobium_titanium_plate")));
    }
}
