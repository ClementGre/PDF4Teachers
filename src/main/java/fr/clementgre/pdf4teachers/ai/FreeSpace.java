package fr.clementgre.pdf4teachers.ai;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Boxes already used on each page, in grid units: an item moves down only past the boxes it would overlap. */
final class FreeSpace {

    private record Box(int x0, int x1, int y0, int y1) {}

    private final Map<Integer, List<Box>> byPage = new HashMap<>();

    /** The lowest y from wanted where [x0, x1] x [y, y + height] overlaps no box of the page. */
    int firstFreeY(int page, int x0, int x1, int wanted, int height){
        int y = wanted;
        boolean moved = true;
        while(moved){
            moved = false;
            for(Box box : byPage.getOrDefault(page, List.of())){
                if(x0 < box.x1 && box.x0 < x1 && y < box.y1 && box.y0 < y + height){
                    y = box.y1;
                    moved = true;
                }
            }
        }
        return y;
    }

    void take(int page, int x0, int x1, int y0, int y1){
        byPage.computeIfAbsent(page, p -> new ArrayList<>()).add(new Box(x0, x1, y0, y1));
    }
}
