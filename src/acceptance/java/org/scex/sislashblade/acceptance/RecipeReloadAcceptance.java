package org.scex.sislashblade.acceptance;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.PackType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.client.event.RecipesUpdatedEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.scex.sislashblade.SISlashBlade;

/** 一个临时数据包的真实服务端 reload → 客户端配方同步 → tooltip → 恢复。 */
final class RecipeReloadAcceptance {
    private int phase,ticks,events,eventBefore;
    private volatile boolean modifiedReady,restoredReady;
    private volatile Throwable asyncFailure;
    private Throwable failure;
    private List<String> originalIds;
    private Path temporary;
    private String packId;
    private boolean restoreRequested,done,changedSeen,restoredSeen;
    private final Map<String,Object> report=new LinkedHashMap<>();
    RecipeReloadAcceptance(){NeoForge.EVENT_BUS.addListener((RecipesUpdatedEvent event)->events++);}
    boolean done(){return done;}
    Throwable failure(){return failure;}
    Map<String,Object> report(){return new LinkedHashMap<>(report);}
    void tick(Minecraft mc) {
        if(done)return;
        var server=mc.getSingleplayerServer();
        try {
            InputScenario.check(server!=null,"配方热重载需要真实集成服务器");
            if(asyncFailure!=null){var error=asyncFailure;asyncFailure=null;throw new IllegalStateException("服务端配方热重载失败",error);}
            InputScenario.check(++ticks<1200,"客户端配方热重载同步超时");
            if(phase==0) {
                requireTooltip(mc,70);eventBefore=events;ticks=0;phase=1;
                server.execute(()->prepare(server));
            } else if(phase==1 && modifiedReady && events>eventBefore) {
                requireTooltip(mc,71);changedSeen=true;report.put("modified_tooltip_kill",71);requestRestore(server);
            } else if(phase==2 && restoredReady && (events>eventBefore || originalIds==null)) {
                requireTooltip(mc,70);restoredSeen=true;finish();
            }
        } catch(Throwable error) {
            if(failure==null)failure=error;
            if(!restoreRequested && server!=null)requestRestore(server);
            else if(phase==2)finish();
        }
    }
    private void requireTooltip(Minecraft mc,int kills) {
        var stack=SISlashBlade.BLADES.get("trblade_first").get().getDefaultInstance();
        var lines=stack.getTooltipLines(Item.TooltipContext.of(mc.level),mc.player,TooltipFlag.NORMAL);
        var values=new ArrayList<Integer>();
        for(var line:lines)if(line.getContents() instanceof TranslatableContents translated
                && translated.getKey().equals("tooltip.si_slashblade.recipe.requirement")) {
            var arguments=translated.getArgs();
            if(arguments.length>=2 && arguments[1] instanceof Number number)values.add(number.intValue());
        }
        InputScenario.check(values.equals(List.of(kills)),"实际 tooltip 的配方门槛错误：期望 "+kills+"，得到 "+values);
    }
    private void prepare(MinecraftServer server) {
        try {
            originalIds=List.copyOf(server.getPackRepository().getSelectedIds());
            Path directory=server.getWorldPath(LevelResource.DATAPACK_DIR).toAbsolutePath().normalize();
            temporary=directory.resolve("scex-input-reload-"+UUID.randomUUID()).normalize();
            InputScenario.check(temporary.getParent().equals(directory) && !Files.exists(temporary),"临时数据包目录无效");
            Path recipe=temporary.resolve("data/si_slashblade/recipe/trblade_first.json");Files.createDirectories(recipe.getParent());
            var root=new com.google.gson.JsonObject();var pack=new com.google.gson.JsonObject();root.add("pack",pack);
            pack.addProperty("pack_format",net.minecraft.SharedConstants.getCurrentVersion().getPackVersion(PackType.SERVER_DATA));
            pack.addProperty("description","SCEX temporary recipe reload acceptance");
            Files.writeString(temporary.resolve("pack.mcmeta"),root.toString());
            try(var reader=new java.io.InputStreamReader(server.getResourceManager().getResource(SISlashBlade.id("recipe/trblade_first.json")).orElseThrow().open(),StandardCharsets.UTF_8)) {
                var data=JsonParser.parseReader(reader).getAsJsonObject();
                var request=data.getAsJsonObject("key").getAsJsonObject("B").getAsJsonObject("request");
                InputScenario.check(request.get("kill").getAsInt()==70,"真实服务端基线门槛不是70");request.addProperty("kill",71);
                Files.writeString(recipe,new GsonBuilder().setPrettyPrinting().create().toJson(data));
            }
            packId="file/"+temporary.getFileName();server.getPackRepository().reload();
            var selected=new ArrayList<>(originalIds);selected.add(packId);
            server.reloadResources(selected).whenComplete((ignored,error)->{if(error!=null)asyncFailure=error;else modifiedReady=true;});
        } catch(Throwable error){asyncFailure=error;}
    }
    private void requestRestore(MinecraftServer server) {
        restoreRequested=true;phase=2;eventBefore=events;ticks=0;
        server.execute(()->{
            try {
                if(originalIds==null){restoredReady=true;return;}
                server.reloadResources(originalIds).whenComplete((ignored,error)->server.execute(()->{
                    if(error!=null){asyncFailure=error;return;}
                    try {
                        InputScenario.check(List.copyOf(server.getPackRepository().getSelectedIds()).equals(originalIds),"原数据包选择及优先顺序未恢复");
                        if(temporary!=null && Files.exists(temporary)) {
                            Path root=server.getWorldPath(LevelResource.DATAPACK_DIR).toAbsolutePath().normalize();
                            InputScenario.check(temporary.getParent().equals(root) && temporary.getFileName().toString().startsWith("scex-input-reload-"),"拒绝删除不属于本测试的数据包");
                            for(String file:List.of("data/si_slashblade/recipe/trblade_first.json","pack.mcmeta","data/si_slashblade/recipe","data/si_slashblade","data",""))Files.deleteIfExists(file.isEmpty()?temporary:temporary.resolve(file));
                        }
                        server.getPackRepository().reload();restoredReady=true;
                    }catch(Throwable cleanup){asyncFailure=cleanup;}
                }));
            } catch(Throwable error){asyncFailure=error;}
        });
    }
    private void finish() {
        report.put("success",failure==null && changedSeen && restoredSeen && restoredReady);
        report.put("modified_tooltip_seen",changedSeen);report.put("restored_tooltip_seen",restoredSeen);
        report.put("recipes_updated_events",events);report.put("temporary_pack_removed",temporary==null || !Files.exists(temporary));
        report.put("original_selection_restored",restoredReady);if(failure!=null)report.put("failure",failure.toString());
        done=true;
    }
}
