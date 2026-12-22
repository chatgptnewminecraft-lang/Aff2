package ru.terramine.core;

import org.bukkit.Material;
import java.util.*;
import java.util.function.ToLongFunction;

/** Safe partial warehouse sale; unpriced items remain stored. */
final class EconomySalePlan {
    private final Map<Material,Long> saleable;
    private final List<Material> unpriced;
    private final long total;

    private EconomySalePlan(Map<Material,Long> saleable,List<Material> unpriced,long total) {
        this.saleable=Collections.unmodifiableMap(new LinkedHashMap<>(saleable));
        this.unpriced=List.copyOf(unpriced);
        this.total=total;
    }

    static EconomySalePlan create(Map<Material,Long> items,ToLongFunction<Material> unitPrice) {
        Map<Material,Long> saleable=new LinkedHashMap<>();
        List<Material> unpriced=new ArrayList<>();
        long total=0L;
        for(Map.Entry<Material,Long> entry:items.entrySet()) {
            long amount=entry.getValue()==null?0L:entry.getValue();
            if(amount<=0L) continue;
            long price=Math.max(0L,unitPrice.applyAsLong(entry.getKey()));
            if(price==0L) { unpriced.add(entry.getKey()); continue; }
            total=Math.addExact(total,Math.multiplyExact(amount,price));
            saleable.put(entry.getKey(),amount);
        }
        return new EconomySalePlan(saleable,unpriced,total);
    }

    Map<Material,Long> saleable(){return saleable;}
    List<Material> unpriced(){return unpriced;}
    long total(){return total;}
    boolean isEmpty(){return saleable.isEmpty();}
}
