package fr.clementgre.pdf4teachers.ai;

import fr.clementgre.pdf4teachers.document.editions.elements.Element;
import fr.clementgre.pdf4teachers.document.editions.elements.GradeElement;
import fr.clementgre.pdf4teachers.document.editions.elements.TextElement;
import fr.clementgre.pdf4teachers.document.editions.undoEngine.UType;
import fr.clementgre.pdf4teachers.document.render.display.PageRenderer;
import fr.clementgre.pdf4teachers.interfaces.windows.MainWindow;
import fr.clementgre.pdf4teachers.panel.sidebar.grades.GradeTab;
import fr.clementgre.pdf4teachers.panel.sidebar.grades.GradeTreeItem;
import fr.clementgre.pdf4teachers.panel.sidebar.grades.GradeTreeView;
import fr.clementgre.pdf4teachers.utils.fonts.FontUtils;
import javafx.scene.paint.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Places the proposed grades, check or cross marks and remarks on the copy. */
class GradeLayout {

    private static final double GAP = Element.GRID_WIDTH * 0.004;
    private static final double REMARK_SIZE = 10;

    /**
     * Places the newly filled grades the way a teacher marks a copy: each line's grade with a check or a cross after the end
     * of its answer, its remark in red under the answer; an exercise one line above its first question; the total at the top
     * right of page 1. Unanswered lines are listed under the last answer of their exercise. The rest goes in a right column.
     */
    static void layOut(List<GradeElement> grades, List<GradeTreeItem> leaves, GradingResponse response){
        Map<GradeElement, Integer> idByGrade = new HashMap<>();
        for(int i = 0; i < leaves.size(); i++) idByGrade.put(leaves.get(i).getCore(), i);
        Map<GradeElement, GradingResponse.Position> byGrade = new HashMap<>();
        response.positions().forEach((id, position) -> byGrade.put(leaves.get(id).getCore(), position));

        int[] columnY = {(int) (Element.GRID_HEIGHT * 0.03)};
        // Per page, where the next grade may start: two answers close together must not give overlapping grades
        Map<Integer, Integer> nextFreeY = new HashMap<>();
        // Per exercise path, the page and x of its last located answer: unanswered lines are listed there
        Map<String, GradingResponse.Position> lastAnswer = new HashMap<>();
        List<GradeElement> unanswered = new ArrayList<>();

        for(GradeElement core : grades){
            if(core.getValue() == -1) continue;
            boolean leaf = idByGrade.containsKey(core);
            GradingResponse.Position position = core.isRoot() ? null : byGrade.get(core);
            if(leaf && position == null && !core.isRoot()){
                unanswered.add(core);
                continue;
            }
            if(position == null && !core.isRoot()) position = firstPlacedLine(core, leaves, byGrade);
            if(position == null){
                placeInColumn(core, columnY);
                continue;
            }
            PageRenderer page = MainWindow.mainScreen.document.getPage(position.page());
            if(core.getPageNumber() != position.page()) core.switchPage(position.page());
            if(!leaf){ // An exercise sits in the margin, one line above its first question
                core.setRealX(position.beforeStartX(page.toGridX(core.getBoundsWidth())));
                int y = onPage(Math.max(Math.max(0, position.realY() - lineHeight(core, page)), nextFreeY.getOrDefault(position.page(), 0)), lineHeight(core, page));
                core.setRealY(y);
                nextFreeY.put(position.page(), y + lineHeight(core, page));
                continue;
            }
            int y = onPage(Math.max(position.realY(), nextFreeY.getOrDefault(position.page(), 0)), lineHeight(core, page));
            double gradeWidth = page.toGridX(core.getBoundsWidth());
            double markWidth = page.toGridX(markSize(core) * 0.8);
            int markX = Double.isNaN(position.end())
                    ? (int) Math.max(0, position.beforeStartX(gradeWidth) - GAP - markWidth)
                    : position.afterEndX(markWidth + GAP + gradeWidth);
            markAndGrade(core, page, markX, y, markWidth);
            String remark = response.remarks().get(idByGrade.get(core));
            nextFreeY.put(position.page(), y + lineHeight(core, page) + remark(page, position.startX(), y + lineHeight(core, page), position.x(), remark));
            lastAnswer.put(core.getParentPath(), position);
        }

        for(GradeElement core : unanswered){
            GradingResponse.Position anchor = lastAnswer.get(core.getParentPath());
            if(anchor == null){
                placeInColumn(core, columnY);
                continue;
            }
            PageRenderer page = MainWindow.mainScreen.document.getPage(anchor.page());
            if(core.getPageNumber() != anchor.page()) core.switchPage(anchor.page());
            int y = onPage(nextFreeY.getOrDefault(anchor.page(), anchor.realY()), lineHeight(core, page));
            double markWidth = page.toGridX(markSize(core) * 0.8);
            markAndGrade(core, page, anchor.startX(), y, markWidth);
            String remark = response.remarks().get(idByGrade.get(core));
            String text = GradingAssistant.pathOf(core) + (remark == null ? "" : " : " + remark);
            nextFreeY.put(anchor.page(), y + lineHeight(core, page) + remark(page, anchor.startX(), y + lineHeight(core, page), anchor.x(), text));
        }
    }

    private static void placeInColumn(GradeElement core, int[] columnY){
        PageRenderer firstPage = MainWindow.mainScreen.document.getPage(0);
        if(core.getPageNumber() != 0) core.switchPage(0);
        core.setRealX((int) (Element.GRID_WIDTH * 0.98) - firstPage.toGridX(core.getBoundsWidth()));
        core.setRealY(columnY[0]);
        columnY[0] += lineHeight(core, firstPage);
    }

    /** A check (full marks) or a cross at markX, then the grade just after it, on the same line. */
    private static void markAndGrade(GradeElement core, PageRenderer page, int markX, int y, double markWidth){
        String mark = core.getValue() >= core.getTotal() ? "✓" : "✗";
        page.addElement(new TextElement(markX, y, page.getPage(), true, mark, Color.RED, penFont(true, markSize(core)), 0), true, UType.ELEMENT);
        core.setRealX((int) (markX + markWidth + GAP));
        core.setRealY(y);
    }

    /** Writes the remark in red at (x, y), wrapped to the right edge of the page; returns the height it takes, in grid units. */
    private static int remark(PageRenderer page, int x, int y, double startFraction, String remark){
        if(remark == null || remark.isBlank()) return 0;
        double maxWidthPercent = Math.max(15, Math.min(95, (0.99 - startFraction) * 100));
        // Estimate: about half the font size per character; the text node is not laid out yet
        double lineWidth = PageRenderer.PAGE_WIDTH * maxWidthPercent / 100;
        int lines = (int) Math.max(1, Math.min(4, Math.ceil(remark.length() * REMARK_SIZE * 0.5 / lineWidth)));
        int height = page.toGridY(lines * REMARK_SIZE * 1.3);
        page.addElement(new TextElement(x, onPage(y, height), page.getPage(), true, remark, Color.RED, penFont(false, REMARK_SIZE), maxWidthPercent), true, UType.ELEMENT);
        return height;
    }

    /** y moved up if needed so that something of this height stays on the page. */
    private static int onPage(int y, int height){
        return Math.max(0, Math.min(y, (int) (Element.GRID_HEIGHT * 0.99) - height));
    }

    private static double markSize(GradeElement core){
        return GradeTab.getTierFont(GradeTreeView.getElementTier(core.getParentPath())).getSize();
    }

    // Balsamiq Sans is the only bundled font with check and cross glyphs, so the exported PDF can draw them.
    private static javafx.scene.text.Font penFont(boolean bold, double size){
        return FontUtils.getFont("Balsamiq Sans", false, bold, size);
    }

    /** Position of the first line under this exercise that the model located, or null. */
    private static GradingResponse.Position firstPlacedLine(GradeElement parent, List<GradeTreeItem> leaves, Map<GradeElement, GradingResponse.Position> byGrade){
        String path = parent.getParentPath() + "\\" + parent.getName();
        for(GradeTreeItem leaf : leaves){
            GradeElement core = leaf.getCore();
            if((core.getParentPath() + "\\").startsWith(path + "\\") && byGrade.containsKey(core)) return byGrade.get(core);
        }
        return null;
    }

    // From the tier font size: the measured text height is not reliable right after the value changes.
    private static int lineHeight(GradeElement core, PageRenderer page){
        double fontSize = GradeTab.getTierFont(GradeTreeView.getElementTier(core.getParentPath())).getSize();
        return page.toGridY(fontSize * 1.3);
    }
}
