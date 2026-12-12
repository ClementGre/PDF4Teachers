package fr.clementgre.pdf4teachers.ai;

import fr.clementgre.pdf4teachers.Main;
import fr.clementgre.pdf4teachers.datasaving.settings.SecretSetting;
import fr.clementgre.pdf4teachers.ai.GradingPrompt.ScaleLine;
import fr.clementgre.pdf4teachers.document.editions.Edition;
import fr.clementgre.pdf4teachers.document.editions.elements.Element;
import fr.clementgre.pdf4teachers.document.editions.elements.GradeElement;
import fr.clementgre.pdf4teachers.document.editions.elements.TextElement;
import fr.clementgre.pdf4teachers.document.editions.undoEngine.UType;
import fr.clementgre.pdf4teachers.document.render.display.PageRenderer;
import fr.clementgre.pdf4teachers.interfaces.windows.MainWindow;
import fr.clementgre.pdf4teachers.interfaces.windows.language.TR;
import fr.clementgre.pdf4teachers.panel.sidebar.grades.GradeTab;
import fr.clementgre.pdf4teachers.panel.sidebar.grades.GradeTreeItem;
import fr.clementgre.pdf4teachers.panel.sidebar.grades.GradeTreeView;
import fr.clementgre.pdf4teachers.utils.dialogs.AlertIconType;
import fr.clementgre.pdf4teachers.utils.dialogs.FilesChooserManager;
import fr.clementgre.pdf4teachers.utils.dialogs.alerts.ButtonPosition;
import fr.clementgre.pdf4teachers.utils.dialogs.alerts.CustomAlert;
import fr.clementgre.pdf4teachers.utils.dialogs.alerts.ErrorAlert;
import fr.clementgre.pdf4teachers.utils.dialogs.alerts.LoadingAlert;
import fr.clementgre.pdf4teachers.utils.fonts.FontUtils;
import javafx.application.Platform;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.paint.Color;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Grades the open copy with the model: confirmation, background call, then grades and appreciation applied as one undo step. */
public class GradingAssistant {

    public static void start(){
        if(!MainWindow.mainScreen.hasDocument(true)) return;

        List<GradeTreeItem> leaves = GradeTreeView.getGradesArray(GradeTreeView.getTotal()).stream()
                .filter(item -> !item.hasSubGrade())
                .toList();
        if(leaves.isEmpty() || (leaves.size() == 1 && leaves.getFirst().isRoot() && leaves.getFirst().getCore().getTotal() <= 0)){
            offerScaleFromAnswerKey();
            return;
        }
        long alreadyFilled = leaves.stream().filter(item -> item.getCore().getValue() != -1).count();
        String replaced = alreadyFilled > 0 ? TR.tr("aiGrading.confirm.replaced", (int) alreadyFilled) : null;
        if(!askWithAnswerKey(TR.tr("aiGrading.confirm.header"), replaced, TR.tr("aiGrading.confirm.sentTo", Main.settings.aiUrl.getValue()))) return;

        List<ScaleLine> lines = new ArrayList<>();
        Map<Integer, Double> totals = new HashMap<>();
        for(int i = 0; i < leaves.size(); i++){
            GradeElement core = leaves.get(i).getCore();
            lines.add(new ScaleLine(i, pathOf(core), core.getTotal()));
            totals.put(i, core.getTotal());
        }
        File answerKey = new File(MainWindow.userData.aiAnswerKeyPath);
        File copy = MainWindow.mainScreen.document.getFile();
        AlbertClient client = newClient();
        inBackground(TR.tr("aiGrading.loading"), cancelled -> {
            String key = PdfMaterial.answerKeyText(answerKey);
            List<byte[]> pages = PdfMaterial.renderPages(copy);
            if(cancelled.getAsBoolean()) return null; // Cancelled while rendering: the copy must not be sent
            return GradingResponse.parse(client.complete(GradingPrompt.system(), GradingPrompt.user(lines, key, pages.size()), pages), totals, pages.size());
        }, response -> apply(leaves, response));
    }

    /** The copy has no grade scale: offers to have the model read it from the answer key, then shows it before creating it. */
    private static void offerScaleFromAnswerKey(){
        if(!askWithAnswerKey(TR.tr("aiGrading.scale.offer.header"), null, TR.tr("aiGrading.scale.sentTo", Main.settings.aiUrl.getValue()))) return;
        File answerKey = new File(MainWindow.userData.aiAnswerKeyPath);
        AlbertClient client = newClient();
        inBackground(TR.tr("aiGrading.scale.loading"), cancelled ->
                GradeScaleProposal.parse(client.complete(GradeScaleProposal.system(), PdfMaterial.answerKeyText(answerKey), List.of())),
                lines -> {
            StringBuilder details = new StringBuilder(GradeScaleProposal.preview(lines));
            for(GradeScaleProposal.Mismatch mismatch : GradeScaleProposal.sumMismatches(lines)){
                details.append("\n\n").append(TR.tr("aiGrading.scale.warning.sum", mismatch.name(),
                        GradeScaleProposal.format(mismatch.declared()), GradeScaleProposal.format(mismatch.sum())));
            }
            CustomAlert preview = new CustomAlert(Alert.AlertType.CONFIRMATION, TR.tr("aiGrading.title"), TR.tr("aiGrading.scale.preview.header"), details.toString());
            ButtonType create = preview.addDefaultButton(TR.tr("aiGrading.scale.preview.create"));
            preview.addCancelButton(ButtonPosition.CLOSE);
            if(preview.getShowAndWait() != create) return;
            createScale(lines);
            start(); // Goes on with grading this copy
        });
    }

    private static void createScale(List<GradeScaleProposal.Line> lines){
        MainWindow.gradeTab.treeView.clearElements(true, false);
        String rootPath = GradeTreeView.getElementPath(GradeTreeView.getTotal());
        for(int i = 0; i < lines.size(); i++){
            GradeScaleProposal.Line line = lines.get(i);
            // An exercise with questions gets its total from their sum
            MainWindow.gradeTab.newGradeElement(line.name(), -1, line.questions().isEmpty() ? line.total() : 0, i, rootPath, false);
            for(int j = 0; j < line.questions().size(); j++){
                GradeScaleProposal.Line question = line.questions().get(j);
                MainWindow.gradeTab.newGradeElement(question.name(), -1, question.total(), j, rootPath + "\\" + line.name(), false);
            }
        }
        // Sums from the deepest lines up: getGradesArray lists parents before their children
        List<GradeTreeItem> items = new ArrayList<>(GradeTreeView.getGradesArray(GradeTreeView.getTotal()));
        java.util.Collections.reverse(items);
        for(GradeTreeItem item : items) if(item.hasSubGrade()) item.makeSum(false);
        Edition.setUnsave("AIGradeScaleCreated");
    }

    /** What the teacher has to fix, in their language, then the technical detail. */
    private static String errorMessage(Exception e){
        if(e instanceof PdfMaterial.NoTextException) return TR.tr("aiGrading.error.answerKeyNoText");
        if(!(e instanceof AlbertClient.ServiceException service)) return e.getMessage();
        String url = Main.settings.aiUrl.getValue();
        String advice = switch(service.kind()){
            case AUTH -> TR.tr("aiGrading.error.auth");
            case NOT_FOUND -> TR.tr("aiGrading.error.notFound");
            case UNREACHABLE -> TR.tr("aiGrading.error.unreachable", url);
            case BAD_URL -> TR.tr("aiGrading.error.badUrl", url);
            case INSECURE_KEY -> TR.tr("aiGrading.error.insecureKey", url);
            case OTHER -> null;
        };
        return advice == null ? e.getMessage() : advice + "\n\n" + e.getMessage();
    }

    private static AlbertClient newClient(){
        // An environment variable wins over the stored key, for those who keep secrets out of files
        String key = System.getenv("PDF4TEACHERS_AI_KEY");
        if(key == null || key.isBlank()) key = ((SecretSetting) Main.settings.aiKey).getSecret();
        return new AlbertClient(Main.settings.aiUrl.getValue(), Main.settings.aiModel.getValue(), key);
    }

    private static String pathOf(GradeElement core){
        List<String> parts = new ArrayList<>();
        String[] parents = core.getParentPathArray();
        for(int i = 1; i < parents.length; i++) parts.add(parents[i]); // parents[0] is the root (total)
        parts.add(core.getName());
        return String.join(" > ", parts);
    }

    /** Shows the answer key used and where data goes; loops while the teacher changes the answer key. False if cancelled. */
    private static boolean askWithAnswerKey(String header, String warning, String sentTo){
        while(true){
            File answerKey = new File(MainWindow.userData.aiAnswerKeyPath);
            boolean hasKey = !MainWindow.userData.aiAnswerKeyPath.isBlank() && answerKey.isFile();

            StringBuilder details = new StringBuilder(hasKey ? TR.tr("aiGrading.confirm.answerKey", answerKey.getName()) : TR.tr("aiGrading.confirm.noAnswerKey"));
            if(warning != null) details.append("\n\n").append(warning);
            details.append("\n\n").append(sentTo);
            if(AlbertClient.isUnencryptedRemote(Main.settings.aiUrl.getValue())) details.append("\n\n").append(TR.tr("aiGrading.confirm.unencrypted"));

            CustomAlert alert = new CustomAlert(Alert.AlertType.CONFIRMATION, TR.tr("aiGrading.title"), header, details.toString());
            ButtonType run = alert.addDefaultButton(TR.tr("aiGrading.confirm.run"));
            ButtonType change = alert.addButton(TR.tr("aiGrading.confirm.changeAnswerKey"), ButtonPosition.OTHER_LEFT);
            alert.addCancelButton(ButtonPosition.CLOSE);
            alert.getDialogPane().lookupButton(run).setDisable(!hasKey);

            ButtonType result = alert.getShowAndWait();
            if(result == run) return true;
            if(result != change) return false;
            File chosen = FilesChooserManager.showPDFFileDialog(FilesChooserManager.SyncVar.LAST_OPEN_DIR);
            if(chosen != null) MainWindow.userData.aiAnswerKeyPath = chosen.getAbsolutePath();
        }
    }

    private interface Work<T> {
        /** Returns null to stop silently (cancelled). */
        T run(BooleanSupplier cancelled) throws Exception;
    }

    /**
     * Runs work off the JavaFX thread behind a modal wait dialog. Closing the dialog in any way cancels.
     * onDone runs on the JavaFX thread, only if not cancelled and the same document is still open.
     */
    private static <T> void inBackground(String loadingText, Work<T> work, Consumer<T> onDone){
        File document = MainWindow.mainScreen.document.getFile();
        LoadingAlert loading = new LoadingAlert(true, TR.tr("aiGrading.title"), loadingText);
        // Set on the JavaFX thread, read on the worker: atomic for visibility across threads
        AtomicBoolean cancelled = new AtomicBoolean();
        AtomicBoolean finished = new AtomicBoolean(); // closing the alert ourselves must not count as a cancel

        Thread worker = new Thread(() -> {
            try{
                T result = work.run(cancelled::get);
                Platform.runLater(() -> {
                    finished.set(true);
                    loading.close();
                    if(result == null || cancelled.get() || !document.equals(MainWindow.mainScreen.document == null ? null : MainWindow.mainScreen.document.getFile())) return;
                    onDone.accept(result);
                });
            }catch(Throwable e){ // Errors too (out of memory on a big copy): the modal dialog must always close
                if(cancelled.get()) return; // Cancelled: the interruption is expected
                String message = e instanceof Exception exception ? errorMessage(exception) : e.toString();
                Platform.runLater(() -> {
                    finished.set(true);
                    loading.close();
                    new ErrorAlert(TR.tr("aiGrading.error.header"), message, false).showAndWait();
                });
            }
        }, "AI grading");
        worker.setDaemon(true);

        loading.setOnHidden(e -> {
            if(finished.get()) return;
            cancelled.set(true);
            worker.interrupt();
        });
        loading.show();
        worker.start();
    }

    private static void apply(List<GradeTreeItem> leaves, GradingResponse response){
        // Grades still empty before applying: only these are laid out in the margin, the teacher's placed grades stay put.
        List<GradeElement> toLayOut = GradeTreeView.getGradesArray(GradeTreeView.getTotal()).stream()
                .map(GradeTreeItem::getCore)
                .filter(core -> core.getValue() == -1 && !core.isAlwaysVisible())
                .toList();

        // One Ctrl+Z undoes the whole proposal.
        int[] applied = {0};
        UndoGroup.run(MainWindow.mainScreen.getUndoEngine(), () -> {
            for(Map.Entry<Integer, Double> grade : response.grades().entrySet()){
                GradeElement core = leaves.get(grade.getKey()).getCore();
                if(core.getValue() == grade.getValue()) continue;
                // Read only by a grade becoming visible: avoids its select-and-scroll, the margin layout places it.
                if(core.getValue() == -1 && !core.isAlwaysVisible()) core.nextRealYToUse = 1;
                core.setValue(grade.getValue());
                applied[0]++;
            }
            MainWindow.gradeTab.treeView.updateAllSum();
            layOut(toLayOut, leaves, response);

            if(!response.appreciation().isBlank()){
                PageRenderer page = MainWindow.mainScreen.document.getPage(0);
                // 60 % wide: the top right corner is left to the total
                TextElement text = new TextElement((int) (Element.GRID_WIDTH * 0.05), (int) (Element.GRID_HEIGHT * 0.03), 0, true,
                        TR.tr("aiGrading.appreciationPrefix") + response.appreciation(), Color.RED, defaultFont(), 60);
                page.addElement(text, true, UType.ELEMENT);
            }
        });
        MainWindow.showNotification(AlertIconType.INFORMATION, TR.tr("aiGrading.done", applied[0]), 8);
    }

    private static final double GAP = Element.GRID_WIDTH * 0.004;
    private static final double REMARK_SIZE = 10;

    /**
     * Places the newly filled grades the way a teacher marks a copy: each line's grade with a check or a cross after the end
     * of its answer, its remark in red under the answer; an exercise one line above its first question; the total at the top
     * right of page 1. Unanswered lines are listed under the last answer of their exercise. The rest goes in a right column.
     */
    private static void layOut(List<GradeElement> grades, List<GradeTreeItem> leaves, GradingResponse response){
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
            String text = pathOf(core) + (remark == null ? "" : " : " + remark);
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

    private static javafx.scene.text.Font defaultFont(){
        String name = MainWindow.userData.textLastFontName.isEmpty() ? "Open Sans" : MainWindow.userData.textLastFontName;
        return FontUtils.getFont(name, MainWindow.userData.textLastFontItalic, MainWindow.userData.textLastFontBold, MainWindow.userData.textLastFontSize);
    }
}
