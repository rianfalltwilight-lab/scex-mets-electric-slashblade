package org.scex.sislashblade;

import java.util.List;

/** Values traced to METS master 6e80f02 BladeManager and individual Blade classes. */
public record BladeSpec(String id, long capacity, long transfer, int tier, int durability,
                        float attack, String model, String texture, String carry, int color, String art) {
    public static final List<BladeSpec> ALL = List.of(
        new BladeSpec("trblade_first",30000,128,2,141,7,"mrblade/basic","mrblade/trfirst","ninja",14276889,"drive_horizontal"),
        new BladeSpec("hyperblade_second",1000000,512,3,512,20,"mrblade/basic","mrblade/hypersecond","ninja",16744192,"energy_level_transition"),
        new BladeSpec("mrblade_final",5000000,8192,4,640,25,"mrblade/advanced","mrblade/texture","pso2",255,"high_energy_particle_flow"),
        new BladeSpec("kineticenergyblade_final",5000000,8192,4,451,20,"mrblade/advanced","mrblade/texture2","ninja",14276889,"kinetic_impact"),
        new BladeSpec("bloodrev_extra",100000000,32768,5,1280,1024,"mrblade/advanced","mrblade/texture_blood","pso2",12326679,"blood_revolution"),
        new BladeSpec("craftrev_extra",100000000,32768,5,1280,1024,"mrblade/advanced","mrblade/texture_craft","pso2",10506995,"craft_revolution"),
        new BladeSpec("fox_white",50000,256,2,160,16,"sange/sange","sange/white","default",0x3333ff,"judgement_cut"),
        new BladeSpec("fox_black",50000,256,2,160,16,"sange/sange","sange/black","default",0x3333ff,"piercing"),
        new BladeSpec("fox_faerie",2000000,2048,3,540,23,"foxextra/model","foxextra/bladeFaerie","default",16711935,"slash_dimension"),
        new BladeSpec("fox_elf",2000000,2048,3,540,23,"foxextra/model","foxextra/bladeElf","default",0x3333ff,"spear")
    );
}
