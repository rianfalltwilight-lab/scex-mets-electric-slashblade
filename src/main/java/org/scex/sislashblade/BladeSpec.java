package org.scex.sislashblade;

import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.Locale;
import mods.flammpfeil.slashblade.client.renderer.CarryType;
import net.minecraft.resources.ResourceLocation;

/** Values traced to METS master 6e80f02 BladeManager and individual Blade classes. */
public record BladeSpec(String id, long capacity, long transfer, int tier, int durability,
                        float attack, String model, String texture, CarryType carry, int color, String art) {
    public static final List<BladeSpec> ALL = List.of(
        new BladeSpec("trblade_first",30000,128,2,141,7,"mrblade/basic","mrblade/trfirst",CarryType.NINJA,14276889,"drive_horizontal"),
        new BladeSpec("hyperblade_second",1000000,512,3,512,20,"mrblade/basic","mrblade/hypersecond",CarryType.NINJA,16744192,"energy_level_transition"),
        new BladeSpec("mrblade_final",5000000,8192,4,640,25,"mrblade/advanced","mrblade/texture",CarryType.PSO2,255,"high_energy_particle_flow"),
        new BladeSpec("kineticenergyblade_final",5000000,8192,4,451,20,"mrblade/advanced","mrblade/texture2",CarryType.NINJA,14276889,"kinetic_impact"),
        new BladeSpec("bloodrev_extra",100000000,32768,5,1280,1024,"mrblade/advanced","mrblade/texture_blood",CarryType.PSO2,12326679,"blood_revolution"),
        new BladeSpec("craftrev_extra",100000000,32768,5,1280,1024,"mrblade/advanced","mrblade/texture_craft",CarryType.PSO2,10506995,"craft_revolution"),
        new BladeSpec("fox_white",50000,256,2,160,16,"sange/sange","sange/white",CarryType.DEFAULT,0x3333ff,"judgement_cut"),
        new BladeSpec("fox_black",50000,256,2,160,16,"sange/sange","sange/black",CarryType.DEFAULT,0x3333ff,"piercing"),
        new BladeSpec("fox_faerie",2000000,2048,3,540,23,"foxextra/model","foxextra/bladeFaerie",CarryType.DEFAULT,16711935,"slash_dimension"),
        new BladeSpec("fox_elf",2000000,2048,3,540,23,"foxextra/model","foxextra/bladeElf",CarryType.DEFAULT,0x3333ff,"spear")
    );
    public static BladeSpec forId(String id) {
        return ALL.stream().filter(spec -> spec.id().equals(id)).findFirst().orElseThrow();
    }
    public boolean basic() { return List.of("trblade_first", "fox_white", "fox_black").contains(id); }
    public ResourceLocation artId() {
        String namespace = List.of("drive_horizontal", "judgement_cut", "piercing").contains(art) ? "slashblade" : SISlashBlade.MOD_ID;
        return ResourceLocation.fromNamespaceAndPath(namespace, art);
    }
    public ResourceLocation modelId() { return resource(model, ".obj"); }
    public ResourceLocation textureId() { return resource(texture, ".png"); }
    private static ResourceLocation resource(String path, String extension) {
        return ResourceLocation.fromNamespaceAndPath(path.startsWith("sange/") ? "slashblade" : SISlashBlade.MOD_ID,
            "model/named/" + path.toLowerCase(Locale.ROOT) + extension);
    }
    public List<ResourceLocation> effects() {
        String effect = switch (id) {
            case "mrblade_final" -> "mrblade";
            case "kineticenergyblade_final" -> "kinetic";
            case "fox_faerie", "fox_elf" -> "fox";
            case "bloodrev_extra" -> "blood";
            case "craftrev_extra" -> "craft";
            default -> "";
        };
        return effect.isEmpty() ? List.of() : List.of(SISlashBlade.id(effect));
    }
    public Map<ResourceLocation, Integer> enchantments() {
        boolean ultimate = List.of("bloodrev_extra", "craftrev_extra").contains(id);
        boolean fox = List.of("fox_faerie", "fox_elf").contains(id);
        Map<ResourceLocation, Integer> values = new LinkedHashMap<>();
        values.put(ResourceLocation.withDefaultNamespace("power"), basic() ? 1 : id.equals("hyperblade_second") ? 2 : ultimate ? 12 : 3);
        if (!basic() && !id.equals("hyperblade_second")) {
            values.put(ResourceLocation.withDefaultNamespace("unbreaking"), ultimate ? 12 : 3);
            values.put(ResourceLocation.withDefaultNamespace("sharpness"), ultimate ? 12 : fox ? 6 : 3);
        }
        if (ultimate || fox) values.put(ResourceLocation.withDefaultNamespace("looting"), 3);
        return Map.copyOf(values);
    }
}
