package ru.terramine.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Local two-dimensional block offsets for a forward-facing BÜR mining plane. */
final class BurGeometry {
    record Offset(int side, int vertical) {}

    private BurGeometry() {}

    static List<Offset> offsets(int size) {
        if(size!=2 && size!=3 && size!=5) return List.of();
        int start=-(size/2);
        List<Offset> result=new ArrayList<>(size*size);
        for(int side=0;side<size;side++) {
            for(int vertical=0;vertical<size;vertical++) {
                result.add(new Offset(start+side,start+vertical));
            }
        }
        return Collections.unmodifiableList(result);
    }
}
