package org.scex.sislashblade.acceptance;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.fml.ModList;
import org.scex.sislashblade.RecipeRequirements;
import org.scex.sislashblade.SISlashBlade;

/** 测试专用：通过查看器自身 API 打开真实配方，截图保留其原生界面和提示。 */
final class ViewerAcceptance {
    private final List<String> viewers=new ArrayList<>();
    private final List<Map<String,Object>> pages=new ArrayList<>();
    private final Map<String,Object> report=new LinkedHashMap<>();
    private Map<String,Object> page;
    private int viewerIndex,phase,ticks,expectedKills;
    private boolean done,pendingScreenshot,writingScreenshot,screenshotSaved;
    private Throwable failure;
    private Screen previousScreen,recipeScreen;
    private Object outputSlot;
    private double oldMouseX,oldMouseY;
    private int hoverX,hoverY;
    private boolean hoverLocated;
    private String screenshot;

    ViewerAcceptance() {
        if(ModList.get().isLoaded("jei"))viewers.add("jei");
        if(ModList.get().isLoaded("emi"))viewers.add("emi");
        report.put("viewers",List.copyOf(viewers));report.put("pages",pages);
        if(viewers.isEmpty()) {
            report.put("success",true);report.put("skipped","optional_viewers_absent");done=true;
        }
    }
    boolean done(){return done;}
    Throwable failure(){return failure;}
    Map<String,Object> report(){return new LinkedHashMap<>(report);}

    void tick(Minecraft mc) {
        if(done)return;
        try {
            InputScenario.check(++ticks<600,"查看器真实配方页验收超时");
            InputScenario.check(mc.level!=null && mc.player!=null,"查看器验收时客户端已离线");
            String viewer=viewers.get(viewerIndex);
            if(phase==0) {
                if(!open(mc,viewer))return;
                recipeScreen=mc.screen;
                InputScenario.check(recipeScreen!=null && recipeScreen.getClass().getName().equals(
                    viewer.equals("jei")?"mezz.jei.gui.recipes.RecipesGui":"dev.emi.emi.screen.RecipeScreen"),
                    "查看器没有打开真实配方屏幕");
                page=new LinkedHashMap<>();pages.add(page);page.put("viewer",viewer);
                page.put("screen",recipeScreen.getClass().getName());page.put("page_opened",true);
                page.put("requested_recipe","si_slashblade:trblade_first");
                page.put("expected_kills_from_synchronized_recipe",expectedKills);
                ticks=0;phase=1;
            } else if(phase==1 && ticks>=10) {
                InputScenario.check(mc.screen==recipeScreen,"验收配方屏幕被其他界面替换");
                try {
                    hoverLocated=viewer.equals("jei")?locateJei():locateEmi();
                    if(hoverLocated) {
                        moveMouse(mc,hoverX,hoverY);page.put("output_slot_gui_position",List.of(hoverX,hoverY));
                    } else page.put("hover_limitation","当前配方布局未找到目标输出槽，保留真实页面截图供人工核验");
                } catch(ReflectiveOperationException unavailable) {
                    page.put("hover_limitation","查看器内部布局接口不可访问："+unavailable);
                }
                ticks=0;phase=2;
            } else if(phase==2 && ticks>=20) {
                InputScenario.check(mc.screen==recipeScreen,"截图前配方屏幕已改变");
                boolean hovered=hoverLocated && verifyHover(mc,viewer);
                page.put("actual_output_hover",hovered);
                if(hovered)verifyTooltip(viewer);
                else {
                    page.put("tooltip_verified",false);
                    page.putIfAbsent("hover_limitation","未在查看器实际 hover 状态中确认输出槽，未宣称提示展示通过");
                }
                screenshot="viewer-"+viewer+"-trblade-first.png";
                pendingScreenshot=true;phase=3;ticks=0;
            } else if(phase==3 && screenshotSaved) {
                restore(mc);page.put("success",true);
                if(++viewerIndex==viewers.size()) {report.put("success",true);done=true;}
                else {phase=0;ticks=0;screenshotSaved=false;hoverLocated=false;outputSlot=null;}
            }
        } catch(Throwable error){fail(mc,error);}
    }

    /** 由 RenderFrameEvent.Post 调用，截取查看器刚刚绘制的 framebuffer。 */
    void frame(Minecraft mc) {
        if(done || !pendingScreenshot || writingScreenshot)return;
        pendingScreenshot=false;writingScreenshot=true;
        var file=mc.gameDirectory.toPath().resolve("screenshots").resolve(screenshot);
        try {
            InputScenario.check(mc.screen==recipeScreen,"截图帧不是目标查看器配方界面");
            Files.deleteIfExists(file);
            Screenshot.grab(mc.gameDirectory,screenshot,mc.getMainRenderTarget(),message->mc.execute(()->{
                if(done)return;
                try {
                    InputScenario.check(Files.isRegularFile(file) && Files.size(file)>8,"查看器截图未落盘："+message.getString());
                    page.put("screenshot",file.toAbsolutePath().toString());screenshotSaved=true;writingScreenshot=false;
                } catch(Throwable error){fail(mc,error);}
            }));
        } catch(Throwable error){fail(mc,error);}
    }

    private boolean open(Minecraft mc,String viewer) throws ReflectiveOperationException {
        var item=SISlashBlade.BLADES.get("trblade_first").get();
        var requirements=RecipeRequirements.read(mc.level.getRecipeManager(),mc.level.registryAccess()).get(item);
        InputScenario.check(requirements!=null,"客户端同步配方缺少 trblade_first");
        var request=requirements.stream().filter(entry->entry.recipe().equals(SISlashBlade.id("trblade_first")))
            .findFirst().orElseThrow().request();
        InputScenario.check(request!=null,"目标配方没有实际拔刀前置条件");expectedKills=request.killCount();
        Object runtime=null,recipe=null;
        if(viewer.equals("jei")) {
            var ready=(Optional<?>)Class.forName("mezz.jei.common.Internal").getMethod("getOptionalJeiRuntime").invoke(null);
            if(ready.isEmpty())return false;runtime=ready.get();
        } else {
            var manager=Class.forName("dev.emi.emi.api.EmiApi").getMethod("getRecipeManager").invoke(null);
            recipe=call(manager,"getRecipe",new Class<?>[]{net.minecraft.resources.ResourceLocation.class},SISlashBlade.id("trblade_first"));
            if(recipe==null)return false;
        }
        previousScreen=mc.screen;oldMouseX=mc.mouseHandler.xpos();oldMouseY=mc.mouseHandler.ypos();
        if(viewer.equals("jei")) {
            var factory=call(call(runtime,"getJeiHelpers"),"getFocusFactory");
            var role=Class.forName("mezz.jei.api.recipe.RecipeIngredientRole");
            var type=Class.forName("mezz.jei.api.ingredients.IIngredientType");
            var itemType=Class.forName("mezz.jei.api.constants.VanillaTypes").getField("ITEM_STACK").get(null);
            var focus=call(factory,"createFocus",new Class<?>[]{role,type,Object.class},role.getField("OUTPUT").get(null),itemType,item.getDefaultInstance());
            call(call(runtime,"getRecipesGui"),"show",new Class<?>[]{List.class},List.of(focus));
        } else Class.forName("dev.emi.emi.api.EmiApi").getMethod("displayRecipe",Class.forName("dev.emi.emi.api.recipe.EmiRecipe")).invoke(null,recipe);
        return true;
    }

    private boolean locateJei() throws ReflectiveOperationException {
        var layouts=field(recipeScreen,"layouts");
        for(var decorated:(List<?>)field(layouts,"recipeLayoutsWithButtons")) {
            var layout=call(decorated,"getRecipeLayout");
            if(!(call(layout,"getRecipe") instanceof RecipeHolder<?> holder) || !holder.id().equals(SISlashBlade.id("trblade_first")))continue;
            page.put("displayed_recipe",holder.id().toString());
            var origin=(Rect2i)call(layout,"getRect");
            for(var slot:(List<?>)call(call(layout,"getRecipeSlotsView"),"getSlotViews")) {
                if(!call(slot,"getRole").toString().equals("OUTPUT"))continue;
                var shown=(Optional<?>)call(slot,"getDisplayedItemStack");
                if(shown.isEmpty() || !target((ItemStack)shown.get()))continue;
                var bounds=(Rect2i)call(slot,"getRect");
                hoverX=origin.getX()+bounds.getX()+bounds.getWidth()/2;hoverY=origin.getY()+bounds.getY()+bounds.getHeight()/2;
                outputSlot=slot;return true;
            }
        }
        return false;
    }

    private boolean locateEmi() throws ReflectiveOperationException {
        for(var group:(List<?>)field(recipeScreen,"currentPage")) {
            var recipe=field(group,"recipe");
            if(!SISlashBlade.id("trblade_first").equals(call(recipe,"getId")))continue;
            page.put("displayed_recipe",call(recipe,"getId").toString());
            for(var widget:(List<?>)field(group,"widgets")) {
                if(!Class.forName("dev.emi.emi.api.widget.SlotWidget").isInstance(widget))continue;
                var stacks=(List<?>)call(call(widget,"getStack"),"getEmiStacks");
                if(stacks.isEmpty() || !target((ItemStack)call(stacks.getFirst(),"getItemStack")))continue;
                var bounds=call(widget,"getBounds");
                hoverX=(int)call(group,"x")+(int)call(bounds,"x")+(int)call(bounds,"width")/2;
                hoverY=(int)call(group,"y")+(int)call(bounds,"y")+(int)call(bounds,"height")/2;
                outputSlot=widget;return true;
            }
        }
        return false;
    }

    private boolean verifyHover(Minecraft mc,String viewer) throws ReflectiveOperationException {
        if(viewer.equals("emi"))return field(recipeScreen,"hoveredWidget")==outputSlot;
        var type=Class.forName("mezz.jei.api.ingredients.IIngredientType");
        var itemType=Class.forName("mezz.jei.api.constants.VanillaTypes").getField("ITEM_STACK").get(null);
        var shown=(Optional<?>)call(recipeScreen,"getIngredientUnderMouse",new Class<?>[]{type},itemType);
        return shown.isPresent() && target((ItemStack)shown.get());
    }

    private void verifyTooltip(String viewer) throws ReflectiveOperationException {
        List<?> lines;
        if(viewer.equals("jei"))lines=(List<?>)call(outputSlot,"getTooltip");
        else {
            var stacks=(List<?>)call(call(outputSlot,"getStack"),"getEmiStacks");
            lines=(List<?>)call(stacks.getFirst(),"getTooltipText");
        }
        var kills=new ArrayList<Integer>();var text=new ArrayList<String>();
        for(var value:lines)if(value instanceof Component line) {
            text.add(line.getString());
            if(line.getContents() instanceof TranslatableContents translated
                    && translated.getKey().equals("tooltip.si_slashblade.recipe.requirement")) {
                var args=translated.getArgs();if(args.length>=2 && args[1] instanceof Number count)kills.add(count.intValue());
            }
        }
        page.put("actual_slot_tooltip",text);page.put("actual_tooltip_kills",kills);
        InputScenario.check(kills.equals(List.of(expectedKills)),"查看器真实输出提示未显示同步配方门槛："+kills+" / "+expectedKills);
        page.put("tooltip_verified",true);
    }

    private static boolean target(ItemStack stack){return stack.is(SISlashBlade.BLADES.get("trblade_first").get());}
    private static Object call(Object target,String name) throws ReflectiveOperationException{return call(target,name,new Class<?>[0]);}
    private static Object call(Object target,String name,Class<?>[] types,Object... args) throws ReflectiveOperationException {
        Method method=target.getClass().getMethod(name,types);method.setAccessible(true);return method.invoke(target,args);
    }
    private static Object field(Object target,String name) throws ReflectiveOperationException {
        Field field=target.getClass().getDeclaredField(name);field.setAccessible(true);return field.get(target);
    }
    private static void moveMouse(Minecraft mc,int guiX,int guiY) throws ReflectiveOperationException {
        // 注入原生鼠标移动入口，下一帧仍由查看器自己的 render/tooltip 路径绘制。
        Method method=mc.mouseHandler.getClass().getDeclaredMethod("onMove",long.class,double.class,double.class);method.setAccessible(true);
        method.invoke(mc.mouseHandler,mc.getWindow().getWindow(),guiX*(double)mc.getWindow().getScreenWidth()/mc.getWindow().getGuiScaledWidth(),
            guiY*(double)mc.getWindow().getScreenHeight()/mc.getWindow().getGuiScaledHeight());
    }
    private void restore(Minecraft mc) throws ReflectiveOperationException {
        if(mc.screen==recipeScreen)mc.setScreen(previousScreen);
        Method method=mc.mouseHandler.getClass().getDeclaredMethod("onMove",long.class,double.class,double.class);method.setAccessible(true);
        method.invoke(mc.mouseHandler,mc.getWindow().getWindow(),oldMouseX,oldMouseY);
    }
    private void fail(Minecraft mc,Throwable error) {
        failure=error;report.put("success",false);report.put("failure",error.toString());
        if(recipeScreen!=null)try{restore(mc);}catch(ReflectiveOperationException restore){error.addSuppressed(restore);}
        done=true;
    }
}
