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
import fr.clementgre.pdf4teachers.interfaces.windows.log.Log;
import fr.clementgre.pdf4teachers.panel.sidebar.grades.GradeTreeItem;
import fr.clementgre.pdf4teachers.panel.sidebar.grades.GradeTreeView;
import fr.clementgre.pdf4teachers.utils.dialogs.AlertIconType;
import fr.clementgre.pdf4teachers.utils.dialogs.FilesChooserManager;
import fr.clementgre.pdf4teachers.utils.dialogs.alerts.ButtonPosition;
import fr.clementgre.pdf4teachers.utils.dialogs.alerts.CustomAlert;
import fr.clementgre.pdf4teachers.utils.dialogs.alerts.ErrorAlert;
import fr.clementgre.pdf4teachers.utils.fonts.FontUtils;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.function.Consumer;

/** Grades button of the Grades tab: asks the model, then applies its proposal. */
public class GradingAssistant {

    public static void start(){
        if(!MainWindow.mainScreen.hasDocument(true)) return;

        List<GradeTreeItem> leaves = leaves();
        if(leaves.isEmpty() || (leaves.size() == 1 && leaves.getFirst().isRoot() && leaves.getFirst().getCore().getTotal() <= 0)){
            offerScaleFromAnswerKey();
            return;
        }
        long alreadyFilled = leaves.stream().filter(item -> item.getCore().getValue() != -1).count();
        String replaced = alreadyFilled > 0 ? TR.tr("aiGrading.confirm.replaced", (int) alreadyFilled) : null;
        CheckBox erase = null;
        if(hasPreviousGrading(leaves)){
            erase = new CheckBox(TR.tr("aiGrading.confirm.erase"));
            erase.setSelected(true);
        }
        if(!askWithAnswerKey(TR.tr("aiGrading.confirm.header"), replaced, TR.tr("aiGrading.confirm.sentTo", Main.settings.aiUrl.getValue()), true, erase)) return;
        boolean eraseFirst = erase != null && erase.isSelected();
        gradeOpenCopy(TR.tr("aiGrading.loading"), "", eraseFirst, () -> {},
                message -> new ErrorAlert(TR.tr("aiGrading.error.header"), message, false).showAndWait(), () -> {});
    }

    /** Grade scale lines without sub grades, of the open copy. */
    static List<GradeTreeItem> leaves(){
        return GradeTreeView.getGradesArray(GradeTreeView.getTotal()).stream()
                .filter(item -> !item.hasSubGrade())
                .toList();
    }

    /** The ids are the indexes in leaves. */
    static List<ScaleLine> scaleLines(List<GradeTreeItem> leaves){
        List<ScaleLine> lines = new ArrayList<>();
        for(int i = 0; i < leaves.size(); i++){
            GradeElement core = leaves.get(i).getCore();
            lines.add(new ScaleLine(i, pathOf(core), core.getTotal()));
        }
        return lines;
    }

    /** Asks the model for the open copy and applies its answer, without any dialog. reference: a ReferenceCopy text, may be blank. */
    static void gradeOpenCopy(String loadingText, String reference, boolean eraseFirst, Runnable onApplied, Consumer<String> onError, Runnable onCancel){
        List<GradeTreeItem> leaves = leaves();
        List<ScaleLine> lines = scaleLines(leaves);
        Map<Integer, Double> totals = new HashMap<>();
        for(ScaleLine line : lines) totals.put(line.id(), line.total());
        File answerKey = new File(MainWindow.userData.aiAnswerKeyPath);
        File copy = MainWindow.mainScreen.document.getFile();
        AlbertClient client = newClient(Main.settings.aiModel.getValue());
        String readModel = Main.settings.aiReadModel.getValue().strip();
        AlbertClient reader = readModel.isEmpty() ? null : newClient(readModel);
        BackgroundCall.run(loadingText, (cancelled, status) -> {
            showQuotaWaits(client, status);
            String key = PdfMaterial.answerKeyText(answerKey);
            List<PdfMaterial.PageImage> images = PdfMaterial.renderImages(copy);
            if(cancelled.getAsBoolean()) return null; // Cancelled while rendering: the copy must not be sent
            File rules = instructionsFile();
            String instructions = rules == null ? "" : Files.readString(rules.toPath());
            List<PdfMaterial.ImageArea> areas = images.stream().map(PdfMaterial.PageImage::area).toList();
            if(reader == null){
                String answer = client.complete(GradingPrompt.system(), GradingPrompt.user(lines, key, images.size(), instructions, reference),
                        images.stream().map(PdfMaterial.PageImage::jpeg).toList());
                GradingResponse response = GradingResponse.parse(answer, totals, images.size()).withPagePositions(areas);
                // No text read, but the answer positions still frame the Par question crops
                return new Graded(response, new CopyReading(Map.of(), response.positions()));
            }
            showQuotaWaits(reader, status);
            CopyReading reading = read(reader, lines, images).withPagePositions(areas);
            if(cancelled.getAsBoolean()) return null; // Cancelled between the two calls: nothing is applied
            status.accept(TR.tr("aiGrading.status.grading"));
            String answer = client.complete(GradingPrompt.textSystem(),
                    GradingPrompt.textUser(lines, key, reading.transcript(lines), instructions, reference), List.of());
            return new Graded(GradingResponse.parse(answer, totals, 0).withPositions(reading.positions()), reading);
        }, graded -> {
            apply(leaves, graded.response(), eraseFirst);
            saveReading(copy, leaves, graded.reading());
            onApplied.run();
        }, onError, onCancel);
    }

    /** The grades, and what was read: in the single call mode, the answer positions only. */
    private record Graded(GradingResponse response, CopyReading reading){}

    /** The grades are already applied: a failure here is only logged. */
    private static void saveReading(File copy, List<GradeTreeItem> leaves, CopyReading reading){
        Map<String, CopyReadings.Entry> byPath = new HashMap<>();
        Set<Integer> ids = new HashSet<>(reading.texts().keySet());
        ids.addAll(reading.positions().keySet());
        for(int id : ids){
            String text = reading.texts().getOrDefault(id, "");
            GradingResponse.Position position = reading.positions().get(id);
            byPath.put(pathOf(leaves.get(id).getCore()), position == null ? new CopyReadings.Entry(text, -1, 0, 0)
                    : new CopyReadings.Entry(text, position.page(), position.y(), Double.isNaN(position.bottom()) ? position.y() + 0.05 : Math.max(position.y(), position.bottom())));
        }
        try{
            CopyReadings.save(CopyReadings.fileFor(copy), byPath);
        }catch(IOException e){
            Log.e(e);
        }
    }

    /** First call of the two-call mode: the vision model reads the handwriting on the images. */
    private static CopyReading read(AlbertClient reader, List<ScaleLine> lines, List<PdfMaterial.PageImage> images) throws IOException, InterruptedException {
        Set<Integer> ids = lines.stream().map(ScaleLine::id).collect(Collectors.toSet());
        String answer = reader.complete(CopyReading.system(), CopyReading.user(lines, images.size()),
                images.stream().map(PdfMaterial.PageImage::jpeg).toList());
        return CopyReading.parse(answer, ids, images.size());
    }

    /** No grade scale yet: the model reads it from the answer key, the teacher checks it. */
    private static void offerScaleFromAnswerKey(){
        if(!askWithAnswerKey(TR.tr("aiGrading.scale.offer.header"), null, TR.tr("aiGrading.scale.sentTo", Main.settings.aiUrl.getValue()), false, null)) return;
        File answerKey = new File(MainWindow.userData.aiAnswerKeyPath);
        AlbertClient client = newClient(Main.settings.aiModel.getValue());
        BackgroundCall.run(TR.tr("aiGrading.scale.loading"), (cancelled, status) -> {
                    showQuotaWaits(client, status);
                    return GradeScaleProposal.parse(client.complete(GradeScaleProposal.system(), PdfMaterial.answerKeyText(answerKey), List.of()));
                },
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
            MainWindow.gradeTab.newGradeElement(line.name(), -1, line.questions().isEmpty() ? line.total() : 0, i, rootPath, false);
            for(int j = 0; j < line.questions().size(); j++){
                GradeScaleProposal.Line question = line.questions().get(j);
                MainWindow.gradeTab.newGradeElement(question.name(), -1, question.total(), j, rootPath + "\\" + line.name(), false);
            }
        }
        // Children first: getGradesArray lists parents first
        List<GradeTreeItem> items = new ArrayList<>(GradeTreeView.getGradesArray(GradeTreeView.getTotal()));
        java.util.Collections.reverse(items);
        for(GradeTreeItem item : items) if(item.hasSubGrade()) item.makeSum(false);
        Edition.setUnsave("AIGradeScaleCreated");
    }

    /** Albert called directly refuses with HTTP 429 once its quota is used: the teacher sees why the wait is long. */
    private static void showQuotaWaits(AlbertClient client, Consumer<String> status){
        client.setOnRateLimit((wait, retry, retries) -> status.accept(TR.tr("aiGrading.quotaWait",
                LocalTime.now().plus(wait).format(DateTimeFormatter.ofPattern("HH:mm:ss")), String.valueOf(retry), String.valueOf(retries))));
    }

    private static AlbertClient newClient(String model){
        // The environment variable wins over the stored key
        String key = System.getenv("PDF4TEACHERS_AI_KEY");
        if(key == null || key.isBlank()) key = ((SecretSetting) Main.settings.aiKey).getSecret();
        return new AlbertClient(Main.settings.aiUrl.getValue(), model, key);
    }

    static String pathOf(GradeElement core){
        List<String> parts = new ArrayList<>();
        String[] parents = core.getParentPathArray();
        for(int i = 1; i < parents.length; i++) parts.add(parents[i]); // parents[0] is the root (total)
        parts.add(core.getName());
        return String.join(" > ", parts);
    }

    /** Confirmation dialog with the answer key and the address. False if cancelled. */
    /** erase: an option shown under the text, or null. */
    static boolean askWithAnswerKey(String header, String warning, String sentTo, boolean withInstructions, CheckBox erase){
        while(true){
            File answerKey = new File(MainWindow.userData.aiAnswerKeyPath);
            boolean hasKey = !MainWindow.userData.aiAnswerKeyPath.isBlank() && answerKey.isFile();

            StringBuilder details = new StringBuilder(hasKey ? TR.tr("aiGrading.confirm.answerKey", answerKey.getName()) : TR.tr("aiGrading.confirm.noAnswerKey"));
            File rules = instructionsFile();
            if(withInstructions) details.append("\n").append(rules != null ? TR.tr("aiGrading.confirm.instructions", rules.getName()) : TR.tr("aiGrading.confirm.noInstructions"));
            if(warning != null) details.append("\n\n").append(warning);
            details.append("\n\n").append(sentTo);
            if(AlbertClient.isUnencryptedRemote(Main.settings.aiUrl.getValue())) details.append("\n\n").append(TR.tr("aiGrading.confirm.unencrypted"));

            CustomAlert alert = new CustomAlert(Alert.AlertType.CONFIRMATION, TR.tr("aiGrading.title"), header, details.toString());
            if(erase != null){
                Label text = new Label(details.toString());
                text.setWrapText(true);
                alert.getDialogPane().setContent(new VBox(10, text, erase));
            }
            ButtonType run = alert.addDefaultButton(TR.tr("aiGrading.confirm.run"));
            ButtonType change = alert.addButton(TR.tr("aiGrading.confirm.changeAnswerKey"), ButtonPosition.OTHER_LEFT);
            ButtonType instructions = !withInstructions ? null : alert.addButton(TR.tr(rules != null ? "aiGrading.confirm.removeInstructions" : "aiGrading.confirm.addInstructions"), ButtonPosition.OTHER_LEFT);
            alert.addCancelButton(ButtonPosition.CLOSE);
            alert.getDialogPane().lookupButton(run).setDisable(!hasKey);

            ButtonType result = alert.getShowAndWait();
            if(result == run) return true;
            if(result != null && result == instructions){
                File chosen = rules != null ? null : FilesChooserManager.showFileDialog(FilesChooserManager.SyncVar.LAST_OPEN_DIR,
                        TR.tr("aiGrading.confirm.instructionsFiles"), "*.txt", "*.md");
                MainWindow.userData.aiInstructionsPath = chosen == null ? "" : chosen.getAbsolutePath();
                continue;
            }
            if(result != change) return false;
            File chosen = FilesChooserManager.showPDFFileDialog(FilesChooserManager.SyncVar.LAST_OPEN_DIR);
            if(chosen != null) MainWindow.userData.aiAnswerKeyPath = chosen.getAbsolutePath();
        }
    }

    /** The teacher's grading rules file, or null if none is chosen or it is gone. */
    private static File instructionsFile(){
        File file = new File(MainWindow.userData.aiInstructionsPath);
        return MainWindow.userData.aiInstructionsPath.isBlank() || !file.isFile() ? null : file;
    }

    /** Every text of the copy removed and every grade emptied; the grade scale stays. Part of the proposal's undo step. */
    private static void erasePreviousGrading(List<GradeTreeItem> leaves){
        for(int i = 0; i < MainWindow.mainScreen.document.getPagesNumber(); i++){
            PageRenderer page = MainWindow.mainScreen.document.getPage(i);
            for(Element element : new ArrayList<>(page.getElements())){
                if(element instanceof TextElement) page.removeElement(element, true, UType.ELEMENT);
            }
        }
        for(GradeTreeItem leaf : leaves) leaf.getCore().setValue(-1);
    }

    private static boolean hasPreviousGrading(List<GradeTreeItem> leaves){
        if(leaves.stream().anyMatch(item -> item.getCore().getValue() != -1)) return true;
        for(int i = 0; i < MainWindow.mainScreen.document.getPagesNumber(); i++){
            if(MainWindow.mainScreen.document.getPage(i).getElements().stream().anyMatch(element -> element instanceof TextElement)) return true;
        }
        return false;
    }

    private static void apply(List<GradeTreeItem> leaves, GradingResponse response, boolean eraseFirst){
        int[] applied = {0};
        UndoGroup.run(MainWindow.mainScreen.getUndoEngine(), () -> {
            if(eraseFirst) erasePreviousGrading(leaves);
            // Only empty grades are placed: the teacher's grades stay where they are
            List<GradeElement> toLayOut = GradeTreeView.getGradesArray(GradeTreeView.getTotal()).stream()
                    .map(GradeTreeItem::getCore)
                    .filter(core -> core.getValue() == -1 && !core.isAlwaysVisible())
                    .toList();
            for(Map.Entry<Integer, Double> grade : response.grades().entrySet()){
                GradeElement core = leaves.get(grade.getKey()).getCore();
                if(core.getValue() == grade.getValue()) continue;
                // Avoids the select and scroll; GradeLayout places the grade
                if(core.getValue() == -1 && !core.isAlwaysVisible()) core.nextRealYToUse = 1;
                core.setValue(grade.getValue());
                applied[0]++;
            }
            MainWindow.gradeTab.treeView.updateAllSum();
            GradeLayout.layOut(toLayOut, leaves, response);

            if(!response.appreciation().isBlank()){
                PageRenderer page = MainWindow.mainScreen.document.getPage(0);
                // Leaves the top right corner to the total
                TextElement text = new TextElement((int) (Element.GRID_WIDTH * 0.05), (int) (Element.GRID_HEIGHT * 0.03), 0, true,
                        TR.tr("aiGrading.appreciationPrefix") + response.appreciation(), Color.RED, defaultFont(), 60);
                page.addElement(text, true, UType.ELEMENT);
            }
        });
        GradeValidation.markOpenCopy();
        MainWindow.showNotification(AlertIconType.INFORMATION, TR.tr("aiGrading.done", applied[0]), 8);
    }

    private static javafx.scene.text.Font defaultFont(){
        String name = MainWindow.userData.textLastFontName.isEmpty() ? "Open Sans" : MainWindow.userData.textLastFontName;
        return FontUtils.getFont(name, MainWindow.userData.textLastFontItalic, MainWindow.userData.textLastFontBold, Main.settings.aiAppreciationSize.getValue());
    }
}
