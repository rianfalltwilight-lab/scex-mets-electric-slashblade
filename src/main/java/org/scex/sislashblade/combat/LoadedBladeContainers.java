package org.scex.sislashblade.combat;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

/** Index loaded chunks only; finding a launch blade never adds chunk tickets. */
public final class LoadedBladeContainers {
    private static final Map<ServerLevel,Map<Long,WeakReference<LevelChunk>>> CHUNKS=new WeakHashMap<>();
    private LoadedBladeContainers() {}
    public record Match(ItemStack stack,BlockEntity container,int slot) {}
    public static void register() {
        NeoForge.EVENT_BUS.addListener(LoadedBladeContainers::loaded);
        NeoForge.EVENT_BUS.addListener(LoadedBladeContainers::unloaded);
        NeoForge.EVENT_BUS.addListener(LoadedBladeContainers::levelUnloaded);
    }
    private static void loaded(ChunkEvent.Load event) {
        if(event.getLevel() instanceof ServerLevel level && event.getChunk() instanceof LevelChunk chunk)
            CHUNKS.computeIfAbsent(level,key->new HashMap<>()).put(chunk.getPos().toLong(),new WeakReference<>(chunk));
    }
    private static void unloaded(ChunkEvent.Unload event) {
        if(event.getLevel() instanceof ServerLevel level) {
            var chunks=CHUNKS.get(level);if(chunks!=null)chunks.remove(event.getChunk().getPos().toLong());
        }
    }
    private static void levelUnloaded(LevelEvent.Unload event) {
        if(event.getLevel() instanceof ServerLevel level)CHUNKS.remove(level);
    }
    static Match find(ServerLevel level,Predicate<ItemStack> matches) {
        var chunks=CHUNKS.get(level);if(chunks==null)return null;
        // Container reads may unpack loot and synchronously load another chunk.
        for(var reference:new java.util.ArrayList<>(chunks.values())) {
            var chunk=reference.get();if(chunk==null)continue;
            for(var block:new java.util.ArrayList<>(chunk.getBlockEntities().values())) {
                if(block.isRemoved() || !(block instanceof Container container))continue;
                // A never-opened loot container cannot contain a player's previously launched blade.
                if(block instanceof net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity loot && loot.getLootTable()!=null)continue;
                for(int i=0;i<container.getContainerSize();i++) {
                    CombatMetrics.count(CombatMetrics.Counter.SOURCE_CONTAINER_SLOTS);
                    var stack=container.getItem(i);
                    if(matches.test(stack))return new Match(stack,block,i);
                }
            }
        }
        return null;
    }
}
