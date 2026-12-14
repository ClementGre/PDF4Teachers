package fr.clementgre.pdf4teachers.ai;

import fr.clementgre.pdf4teachers.Main;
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

/** Places grades, marks and remarks on the copy. */
class GradeLayout {

    private static final double GAP = Element.GRID_WIDTH * 0.004;

    /**
     * Grade and mark after each answer, remark under it, exercise one line above its first question, total top right.
     * Unanswered lines go under the last answer of their exercise, the rest in a right column.
     */
    static void layOut(List<GradeElement> grades, List<GradeTreeItem> leaves, GradingResponse response){
        Map<GradeElement, Integer> idByGrade = new HashMap<>();
        for(int i = 0; i < leaves.size(); i++) idByGrade.put(leaves.get(i).getCore(), i);
        Map<GradeElement, GradingResponse.Position> byGrade = new HashMap<>();
        response.positions().forEach((id, position) -> byGrade.put(leaves.get(id).getCore(), position));

        int[] columnY = {(int) (Element.GRID_HEIGHT * 0.03)};
        // Grades and remarks never overlap; answers in columns keep their grades beside them
        FreeSpace space = new FreeSpace();
        // Per exercise, its last located answer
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
                int width = (int) page.toGridX(core.getBoundsWidth());
                int x = position.beforeStartX(width);
                int y = onPage(space.firstFreeY(position.page(), x, x + width, Math.max(0, position.realY() - lineHeight(core, page)), lineHeight(core, page)), lineHeight(core, page));
                core.setRealX(x);
                core.setRealY(y);
                space.take(position.page(), x, x + width, y, y + lineHeight(core, page));
                continue;
            }
            double gradeWidth = page.toGridX(core.getBoundsWidth());
            // A multiple choice line has no global mark: its remark marks each answer
            boolean qcm = response.qcms().containsKey(idByGrade.get(core));
            double markWidth = qcm ? 0 : page.toGridX(markSize(core) * 0.8);
            int markX = Double.isNaN(position.end())
                    ? (int) Math.max(0, position.beforeStartX(gradeWidth) - GAP - markWidth)
                    : position.afterEndX(markWidth + GAP + gradeWidth);
            int gradeEnd = (int) (markX + markWidth + GAP + gradeWidth);
            int y = onPage(space.firstFreeY(position.page(), markX, gradeEnd, position.realY(), lineHeight(core, page)), lineHeight(core, page));
            markAndGrade(core, page, markX, y, markWidth, !qcm);
            space.take(position.page(), markX, gradeEnd, y, y + lineHeight(core, page));
            String remark = response.remarks().get(idByGrade.get(core));
            placeRemark(space, page, position.startX(), remarkY(position, y + lineHeight(core, page)), position.x(), remark);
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
            double markWidth = page.toGridX(markSize(core) * 0.8);
            int gradeEnd = (int) (anchor.startX() + markWidth + GAP + page.toGridX(core.getBoundsWidth()));
            int y = onPage(space.firstFreeY(anchor.page(), anchor.startX(), gradeEnd, anchor.realY(), lineHeight(core, page)), lineHeight(core, page));
            markAndGrade(core, page, anchor.startX(), y, markWidth, true);
            space.take(anchor.page(), anchor.startX(), gradeEnd, y, y + lineHeight(core, page));
            String remark = response.remarks().get(idByGrade.get(core));
            String text = GradingAssistant.pathOf(core) + (remark == null ? "" : " : " + remark);
            placeRemark(space, page, anchor.startX(), y + lineHeight(core, page), anchor.x(), text);
        }
        
        // Lines already graded before (a new run on the same copy): their grade stays put, but they still get their remark
        for(Map.Entry<Integer, String> remark : response.remarks().entrySet()){
            GradeElement core = leaves.get(remark.getKey()).getCore();
            if(grades.contains(core)) continue;
            GradingResponse.Position position = byGrade.get(core);
            int pageIndex = position != null ? position.page() : core.getPageNumber();
            PageRenderer page = MainWindow.mainScreen.document.getPage(pageIndex);
            int x = position != null ? position.startX() : core.getRealX();
            int y = position != null ? remarkY(position, position.realY() + lineHeight(core, page)) : core.getRealY() + lineHeight(core, page);
            double startFraction = position != null ? position.x() : x / Element.GRID_WIDTH;
            placeRemark(space, page, x, y, startFraction, remark.getValue());
        }
    }

    /** Under the last line of the answer when the model gave it, else one line under the grade. */
    private static int remarkY(GradingResponse.Position position, int underGrade){
        if(Double.isNaN(position.bottom())) return underGrade;
        return Math.max(underGrade, position.bottomY() + (int) (Element.GRID_HEIGHT * 0.005));
    }
    
    private static void placeInColumn(GradeElement core, int[] columnY){
        PageRenderer firstPage = MainWindow.mainScreen.document.getPage(0);
        if(core.getPageNumber() != 0) core.switchPage(0);
        core.setRealX((int) (Element.GRID_WIDTH * 0.98) - firstPage.toGridX(core.getBoundsWidth()));
        core.setRealY(columnY[0]);
        columnY[0] += lineHeight(core, firstPage);
    }

    /** Check (full marks) or cross, then the grade. */
    private static void markAndGrade(GradeElement core, PageRenderer page, int markX, int y, double markWidth, boolean withMark){
        String mark = core.getValue() >= core.getTotal() ? "✓" : "✗";
        // The mark belongs to the grade: none when the grade's level is hidden
        if(withMark && core.isShouldVisible()) page.addElement(new TextElement(markX, y, page.getPage(), true, mark, Color.RED, penFont(true, markSize(core)), 0), true, UType.ELEMENT);
        core.setRealX((int) (markX + markWidth + GAP));
        core.setRealY(y);
    }

    /** Writes the remark at the first free place from y down, and marks its box as used. */
    private static void placeRemark(FreeSpace space, PageRenderer page, int x, int y, double startFraction, String remark){
        if(remark == null || remark.isBlank()) return;
        double maxWidthPercent = Math.max(15, Math.min(95, (0.99 - startFraction) * 100));
        // Estimate: the text is not laid out yet
        double lineWidth = PageRenderer.PAGE_WIDTH * maxWidthPercent / 100;
        double size = Main.settings.aiRemarkSize.getValue();
        double textWidth = remark.length() * size * 0.5;
        int lines = (int) Math.max(1, Math.min(4, Math.ceil(textWidth / lineWidth)));
        int height = page.toGridY(lines * size * 1.3);
        int width = (int) page.toGridX(Math.min(lineWidth, textWidth));
        int placed = onPage(space.firstFreeY(page.getPage(), x, x + width, y, height), height);
        page.addElement(new TextElement(x, placed, page.getPage(), true, remark, Color.RED, penFont(false, size), maxWidthPercent), true, UType.ELEMENT);
        space.take(page.getPage(), x, x + width, placed, placed + height);
    }

    /** y, moved up so the element stays on the page. */
    private static int onPage(int y, int height){
        return Math.max(0, Math.min(y, (int) (Element.GRID_HEIGHT * 0.99) - height));
    }

    private static double markSize(GradeElement core){
        return GradeTab.getTierFont(GradeTreeView.getElementTier(core.getParentPath())).getSize();
    }

    // The only bundled font with check and cross glyphs
    private static javafx.scene.text.Font penFont(boolean bold, double size){
        return FontUtils.getFont("Balsamiq Sans", false, bold, size);
    }

    /** First located line of this exercise, or null. */
    private static GradingResponse.Position firstPlacedLine(GradeElement parent, List<GradeTreeItem> leaves, Map<GradeElement, GradingResponse.Position> byGrade){
        String path = parent.getParentPath() + "\\" + parent.getName();
        for(GradeTreeItem leaf : leaves){
            GradeElement core = leaf.getCore();
            if((core.getParentPath() + "\\").startsWith(path + "\\") && byGrade.containsKey(core)) return byGrade.get(core);
        }
        return null;
    }

    // From the font size: the measured height is wrong right after a value change
    private static int lineHeight(GradeElement core, PageRenderer page){
        double fontSize = GradeTab.getTierFont(GradeTreeView.getElementTier(core.getParentPath())).getSize();
        return page.toGridY(fontSize * 1.3);
    }
}
