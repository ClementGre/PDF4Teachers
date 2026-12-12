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
import fr.clementgre.pdf4teachers.panel.sidebar.grades.GradeTreeItem;
import fr.clementgre.pdf4teachers.panel.sidebar.grades.GradeTreeView;
import fr.clementgre.pdf4teachers.utils.dialogs.AlertIconType;
import fr.clementgre.pdf4teachers.utils.dialogs.FilesChooserManager;
import fr.clementgre.pdf4teachers.utils.dialogs.alerts.ButtonPosition;
import fr.clementgre.pdf4teachers.utils.dialogs.alerts.CustomAlert;
import fr.clementgre.pdf4teachers.utils.fonts.FontUtils;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.paint.Color;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Grades button of the Grades tab: asks the model, then applies its proposal. */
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
        BackgroundCall.run(TR.tr("aiGrading.loading"), cancelled -> {
            String key = PdfMaterial.answerKeyText(answerKey);
            List<byte[]> pages = PdfMaterial.renderPages(copy);
            if(cancelled.getAsBoolean()) return null; // Cancelled while rendering: the copy must not be sent
            GradingResponse response = GradingResponse.parse(client.complete(GradingPrompt.system(), GradingPrompt.user(lines, key, pages.size()), pages), totals, pages.size());
            return response.qcms().isEmpty() ? response : readQcmsAgain(response, client, lines, totals, copy, pages);
        }, response -> apply(leaves, response));
    }

    /** QCM letters read again on a 300 DPI close-up; a QCM not located is reread on full pages, doubts marked. */
    private static GradingResponse readQcmsAgain(GradingResponse response, AlbertClient client, List<ScaleLine> lines,
                                                 Map<Integer, Double> totals, File copy, List<byte[]> pages) throws InterruptedException {
        Map<Integer, Map<Integer, String>> closeUps = new HashMap<>();
        Map<Integer, Integer> notLocated = new HashMap<>();
        for(Map.Entry<Integer, GradingResponse.Qcm> qcm : response.qcms().entrySet()){
            int id = qcm.getKey();
            Map<Integer, Integer> count = Map.of(id, qcm.getValue().expected().size());
            GradingResponse.Position position = response.positions().get(id);
            try{
                if(position == null) throw new IOException("QCM not located");
                byte[] closeUp = PdfMaterial.renderCloseUp(copy, position);
                Map<Integer, String> letters = GradingResponse.parseLetters(client.complete(GradingPrompt.qcmLettersSystem(),
                        GradingPrompt.qcmLettersUser(lines, count), List.of(closeUp))).get(id);
                if(letters == null || letters.isEmpty()) throw new IOException("No letters in the close-up");
                closeUps.put(id, letters);
            }catch(IOException | IllegalArgumentException e){
                notLocated.putAll(count);
            }
        }
        response = response.withReading(closeUps, totals);
        if(notLocated.isEmpty()) return response;
        try{
            String answer = client.complete(GradingPrompt.qcmLettersSystem(), GradingPrompt.qcmLettersUser(lines, notLocated), pages);
            Map<Integer, Map<Integer, String>> second = new HashMap<>(GradingResponse.parseLetters(answer));
            second.keySet().retainAll(notLocated.keySet());
            return response.withSecondReading(second, totals);
        }catch(IOException | IllegalArgumentException e){
            return response; // No second reading: the first one stands
        }
    }

    /** No grade scale yet: the model reads it from the answer key, the teacher checks it. */
    private static void offerScaleFromAnswerKey(){
        if(!askWithAnswerKey(TR.tr("aiGrading.scale.offer.header"), null, TR.tr("aiGrading.scale.sentTo", Main.settings.aiUrl.getValue()))) return;
        File answerKey = new File(MainWindow.userData.aiAnswerKeyPath);
        AlbertClient client = newClient();
        BackgroundCall.run(TR.tr("aiGrading.scale.loading"), cancelled ->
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

    private static AlbertClient newClient(){
        // The environment variable wins over the stored key
        String key = System.getenv("PDF4TEACHERS_AI_KEY");
        if(key == null || key.isBlank()) key = ((SecretSetting) Main.settings.aiKey).getSecret();
        return new AlbertClient(Main.settings.aiUrl.getValue(), Main.settings.aiModel.getValue(), key);
    }

    static String pathOf(GradeElement core){
        List<String> parts = new ArrayList<>();
        String[] parents = core.getParentPathArray();
        for(int i = 1; i < parents.length; i++) parts.add(parents[i]); // parents[0] is the root (total)
        parts.add(core.getName());
        return String.join(" > ", parts);
    }

    /** Confirmation dialog with the answer key and the address. False if cancelled. */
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

    private static void apply(List<GradeTreeItem> leaves, GradingResponse response){
        // Only empty grades are placed: the teacher's grades stay where they are
        List<GradeElement> toLayOut = GradeTreeView.getGradesArray(GradeTreeView.getTotal()).stream()
                .map(GradeTreeItem::getCore)
                .filter(core -> core.getValue() == -1 && !core.isAlwaysVisible())
                .toList();

        int[] applied = {0};
        UndoGroup.run(MainWindow.mainScreen.getUndoEngine(), () -> {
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
        MainWindow.showNotification(AlertIconType.INFORMATION, TR.tr("aiGrading.done", applied[0]), 8);
    }

    private static javafx.scene.text.Font defaultFont(){
        String name = MainWindow.userData.textLastFontName.isEmpty() ? "Open Sans" : MainWindow.userData.textLastFontName;
        return FontUtils.getFont(name, MainWindow.userData.textLastFontItalic, MainWindow.userData.textLastFontBold, Main.settings.aiAppreciationSize.getValue());
    }
}
