package fr.clementgre.pdf4teachers.ai;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FreeSpaceTest {

    @Test
    void movesDownPastAnOverlappingBox(){
        FreeSpace space = new FreeSpace();
        space.take(0, 100, 300, 50, 80);
        assertEquals(80, space.firstFreeY(0, 200, 400, 60, 10));
    }

    @Test
    void keepsItsPlaceNextToABoxInAnotherColumn(){
        FreeSpace space = new FreeSpace();
        space.take(0, 100, 300, 50, 900); // a long answer column on the left
        assertEquals(60, space.firstFreeY(0, 400, 600, 60, 10));
    }

    @Test
    void chainsBoxesAndKeepsPagesApart(){
        FreeSpace space = new FreeSpace();
        space.take(0, 0, 500, 10, 20);
        space.take(0, 0, 500, 20, 40);
        assertEquals(40, space.firstFreeY(0, 100, 200, 15, 5));
        assertEquals(15, space.firstFreeY(1, 100, 200, 15, 5));
    }

    @Test
    void touchingEdgesDoNotOverlap(){
        FreeSpace space = new FreeSpace();
        space.take(0, 0, 100, 0, 50);
        assertEquals(50, space.firstFreeY(0, 0, 100, 50, 10));
        assertEquals(0, space.firstFreeY(0, 100, 200, 0, 10));
    }
}
