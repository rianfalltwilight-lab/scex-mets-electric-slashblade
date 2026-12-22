package org.scex.sislashblade.acceptance;

import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.BundlePacket;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.*;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.scex.sislashblade.SISlashBlade;

/** 仅观察真实已编码前／已解码后的包；不发送、拦截或替换任何包。 */
final class PacketProbe extends ChannelDuplexHandler {
    private final Connection connection;
    private final ConcurrentHashMap<String,AtomicLong> totals=new ConcurrentHashMap<>();
    private volatile boolean ready;
    private volatile Throwable failure;
    private volatile String marker="";
    private volatile int actorId=-1;
    private ItemStack lastHeld=ItemStack.EMPTY;
    private String lastMarker="";
    PacketProbe(Connection connection) {
        this.connection=connection;
        connection.channel().eventLoop().execute(()->{
            try {connection.channel().pipeline().addBefore("packet_handler","scex_input_probe",this);ready=true;}
            catch(Throwable error){failure=error;}
        });
    }
    boolean ready() {if(failure!=null)throw new IllegalStateException("网络探针安装失败",failure);return ready;}
    void observe(String marker,int actorId) {this.marker=marker;this.actorId=actorId;}
    private void add(String name) {totals.computeIfAbsent(name,key->new AtomicLong()).incrementAndGet();}
    @Override public void channelRead(ChannelHandlerContext context,Object message)throws Exception {record("in",message);super.channelRead(context,message);}
    @Override public void write(ChannelHandlerContext context,Object message,ChannelPromise promise)throws Exception {record("out",message);super.write(context,message,promise);}
    private void record(String direction,Object message) {
        if(message instanceof BundlePacket<?> bundle) {for(var packet:bundle.subPackets())record(direction,packet);return;}
        if(!(message instanceof Packet<?> packet))return;
        add(direction+"."+packet.getClass().getSimpleName());
        if(packet instanceof ServerboundPlayerActionPacket action && action.getAction()==ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM)add(direction+".release_use");
        if(packet instanceof ServerboundCustomPayloadPacket custom)add(direction+".payload."+custom.payload().type().id());
        if(packet instanceof ClientboundContainerSetSlotPacket slot
                && (slot.getContainerId()==0 && slot.getSlot()==36 || slot.getContainerId()==-2 && slot.getSlot()==0))held(slot.getItem(),"slot");
        if(packet instanceof ClientboundContainerSetContentPacket content && content.getContainerId()==0 && content.getItems().size()>36)held(content.getItems().get(36),"content");
        if(packet instanceof ClientboundSetEquipmentPacket equipment && equipment.getEntity()==actorId)
            for(var entry:equipment.getSlots())if(entry.getFirst()==EquipmentSlot.MAINHAND)held(entry.getSecond(),"equipment");
        if(packet instanceof ClientboundAddEntityPacket entity && entity.getData()==actorId) {
            var key=net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
            if(key.getNamespace().equals(SISlashBlade.MOD_ID))add("owned_spawn."+key.getPath());
        }
    }
    private void held(ItemStack stack,String source) {
        String current=marker;
        if(current.isEmpty() || !current.equals(stack.getOrDefault(SISlashBlade.BLADE_ID.get(),"")))return;
        add("held."+source);
        if(current.equals(lastMarker) && ItemStack.isSameItemSameComponents(lastHeld,stack))add("held.identical");
        else add("held.changed");
        lastMarker=current;lastHeld=stack.copy();
    }
    Map<String,Long> snapshot() {var result=new java.util.TreeMap<String,Long>();totals.forEach((key,value)->result.put(key,value.get()));return result;}
    static Map<String,Long> difference(Map<String,Long> after,Map<String,Long> before) {
        var result=new LinkedHashMap<String,Long>();after.forEach((key,value)->{long change=value-before.getOrDefault(key,0L);if(change!=0)result.put(key,change);});return result;
    }
    void close() {connection.channel().eventLoop().execute(()->{if(connection.channel().pipeline().context(this)!=null)connection.channel().pipeline().remove(this);});}
}
