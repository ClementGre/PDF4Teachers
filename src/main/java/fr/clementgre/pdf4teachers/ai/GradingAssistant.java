package fr.clementgre.pdf4teachers.ai;

import fr.clementgre.pdf4teachers.Main;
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
            for(String mismatch : GradeScaleProposal.sumMismatches(lines)){
                String[] parts = mismatch.split("\\|");
                details.append("\n\n").append(TR.tr("aiGrading.scale.warning.sum", parts[0], parts[1], parts[2]));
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

    private static AlbertClient newClient(){
        return new AlbertClient(Main.settings.aiUrl.getValue(), Main.settings.aiModel.getValue());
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
        // [0] cancelled by the teacher, [1] finished (closing the alert must not count as a cancel)
        boolean[] state = new boolean[2];

        Thread worker = new Thread(() -> {
            try{
                T result = work.run(() -> state[0]);
                Platform.runLater(() -> {
                    state[1] = true;
                    loading.close();
                    if(result == null || state[0] || !document.equals(MainWindow.mainScreen.document == null ? null : MainWindow.mainScreen.document.getFile())) return;
                    onDone.accept(result);
                });
            }catch(Exception e){
                if(state[0]) return; // Cancelled: the interruption is expected
                String message = e instanceof PdfMaterial.NoTextException ? TR.tr("aiGrading.error.answerKeyNoText") : e.getMessage();
                Platform.runLater(() -> {
                    state[1] = true;
                    loading.close();
                    new ErrorAlert(TR.tr("aiGrading.error.header"), message, false).showAndWait();
                });
            }
        }, "AI grading");
        worker.setDaemon(true);

        loading.setOnHidden(e -> {
            if(state[1]) return;
            state[0] = true;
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
            layOut(toLayOut, leaves, response.positions());

            if(!response.appreciation().isBlank()){
                PageRenderer page = MainWindow.mainScreen.document.getPage(0);
                // 60 % wide: the top right corner is left to the total
                TextElement text = new TextElement((int) (Element.GRID_WIDTH * 0.05), (int) (Element.GRID_HEIGHT * 0.03), 0, true,
                        response.appreciation(), Color.RED, defaultFont(), 60);
                page.addElement(text, true, UType.ELEMENT);
            }
        });
        MainWindow.showNotification(AlertIconType.INFORMATION, TR.tr("aiGrading.done", applied[0]), 8);
    }

    /**
     * Places the newly filled grades: a line in the margin left of its answer, an exercise just above its first placed
     * line, the total at the top right of page 1. Grades without a position go in a column on the right of page 1.
     */
    private static void layOut(List<GradeElement> grades, List<GradeTreeItem> leaves, Map<Integer, GradingResponse.Position> positions){
        Map<GradeElement, GradingResponse.Position> byGrade = new HashMap<>();
        positions.forEach((id, position) -> byGrade.put(leaves.get(id).getCore(), position));

        int columnY = (int) (Element.GRID_HEIGHT * 0.03);
        // Per page, where the next grade may start: two answers close together must not give overlapping grades
        Map<Integer, Integer> nextFreeY = new HashMap<>();
        for(GradeElement core : grades){
            if(core.getValue() == -1) continue;
            GradingResponse.Position position = core.isRoot() ? null : byGrade.get(core);
            if(position == null && !core.isRoot()) position = firstPlacedLine(core, leaves, byGrade);

            if(position != null){
                PageRenderer page = MainWindow.mainScreen.document.getPage(position.page());
                if(core.getPageNumber() != position.page()) core.switchPage(position.page());
                core.setRealX(position.realX(page.toGridX(core.getBoundsWidth())));
                // An exercise sits one line above its first question
                int lineAbove = byGrade.containsKey(core) ? 0 : lineHeight(core, page);
                int y = Math.max(Math.max(0, position.realY() - lineAbove), nextFreeY.getOrDefault(position.page(), 0));
                core.setRealY(y);
                nextFreeY.put(position.page(), y + lineHeight(core, page));
            }else{
                PageRenderer firstPage = MainWindow.mainScreen.document.getPage(0);
                if(core.getPageNumber() != 0) core.switchPage(0);
                core.setRealX((int) (Element.GRID_WIDTH * 0.98) - firstPage.toGridX(core.getBoundsWidth()));
                core.setRealY(columnY);
                columnY += lineHeight(core, firstPage);
            }
        }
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
