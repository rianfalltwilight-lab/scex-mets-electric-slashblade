package org.scex.sislashblade.combat;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** Opt-in, current-thread observations; no world/entity references survive a measurement. */
public final class CombatMetrics {
    enum Counter {SOURCE_RESOLVES,SOURCE_SLOT_READS,SOURCE_CACHE_HITS,SOURCE_GLOBAL_SEARCHES,SOURCE_ENTITY_VISITS,SOURCE_CONTAINER_SLOTS,LOADED_SEGMENT_CHECKS,BLOCK_RAYS,TARGET_QUERIES}
    private static final ThreadLocal<Scope> ACTIVE=new ThreadLocal<>();
    private CombatMetrics() {}
    public static Scope measure() {var scope=new Scope(ACTIVE.get());ACTIVE.set(scope);return scope;}
    static void count(Counter counter) {var scope=ACTIVE.get();if(scope!=null)scope.counts.merge(counter,1L,Long::sum);}
    public static final class Scope implements AutoCloseable {
        private final Scope previous;
        private final EnumMap<Counter,Long> counts=new EnumMap<>(Counter.class);
        private Scope(Scope previous) {this.previous=previous;}
        public Map<String,Long> snapshot() {
            var result=new LinkedHashMap<String,Long>();
            for(var counter:Counter.values())result.put(counter.name().toLowerCase(java.util.Locale.ROOT),counts.getOrDefault(counter,0L));
            return Map.copyOf(result);
        }
        @Override public void close() {if(previous==null)ACTIVE.remove();else ACTIVE.set(previous);}
    }
}
