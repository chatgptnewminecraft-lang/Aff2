package ru.terramine.core;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class BurGeometryTest {
    @Test
    void createsFourOffsetsForTwoByTwo() {
        var offsets=BurGeometry.offsets(2);
        assertEquals(4,offsets.size());
        assertTrue(offsets.contains(new BurGeometry.Offset(0,0)));
    }

    @Test
    void createsNineOffsetsForThreeByThree() {
        var offsets=BurGeometry.offsets(3);
        assertEquals(9,offsets.size());
        assertTrue(offsets.contains(new BurGeometry.Offset(0,0)));
    }

    @Test
    void createsTwentyFiveOffsetsForFiveByFive() {
        var offsets=BurGeometry.offsets(5);
        assertEquals(25,offsets.size());
        assertTrue(offsets.contains(new BurGeometry.Offset(0,0)));
    }

    @Test
    void offsetsStayOnTheTargetPlane() {
        for(int size:new int[]{2,3,5}) {
            Set<BurGeometry.Offset> unique=new HashSet<>(BurGeometry.offsets(size));
            assertEquals(size*size,unique.size());
            for(BurGeometry.Offset offset:unique) {
                assertTrue(offset.side()>=-(size/2) && offset.side()<=size-(size/2)-1);
                assertTrue(offset.vertical()>=-(size/2) && offset.vertical()<=size-(size/2)-1);
            }
        }
    }

    @Test
    void rejectsUnsupportedSizes() {
        assertTrue(BurGeometry.offsets(1).isEmpty());
        assertTrue(BurGeometry.offsets(4).isEmpty());
        assertTrue(BurGeometry.offsets(6).isEmpty());
    }
}
