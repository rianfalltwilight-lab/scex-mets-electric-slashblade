package org.scex.sislashblade;

import java.util.HashSet;
import java.util.Map;
import mods.flammpfeil.slashblade.capability.slashblade.BladeStateData;

/**
 * 按字段名创建重锋的刀状态。重锋每次增加字段都会改变记录的构造函数；这里不绑定某一版的构造函数，
 * 未给出的字段（包括以后新增的）取重锋自己的默认值。
 */
final class BladeStates {
    private BladeStates() {}
    static BladeStateData create(Map<String,Object> values) {
        var unused=new HashSet<>(values.keySet());
        try {
            var components=BladeStateData.class.getRecordComponents();
            var types=new Class<?>[components.length];var arguments=new Object[components.length];
            for(int i=0;i<components.length;i++) {
                var component=components[i];types[i]=component.getType();
                arguments[i]=unused.remove(component.getName())?values.get(component.getName()):component.getAccessor().invoke(BladeStateData.DEFAULT);
            }
            if(!unused.isEmpty())throw new IllegalStateException("SlashBlade blade state has no fields "+unused);
            return BladeStateData.class.getDeclaredConstructor(types).newInstance(arguments);
        } catch(ReflectiveOperationException failure) {
            throw new IllegalStateException("Cannot create SlashBlade blade state",failure);
        }
    }
}
