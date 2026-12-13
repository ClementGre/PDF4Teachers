package fr.clementgre.pdf4teachers.ai;

import fr.clementgre.pdf4teachers.Main;
import fr.clementgre.pdf4teachers.document.editions.Edition;
import fr.clementgre.pdf4teachers.document.editions.elements.Element;
import fr.clementgre.pdf4teachers.document.editions.elements.GradeElement;
import fr.clementgre.pdf4teachers.document.editions.elements.TextElement;
import fr.clementgre.pdf4teachers.interfaces.windows.MainWindow;
import fr.clementgre.pdf4teachers.interfaces.windows.language.TR;
import fr.clementgre.pdf4teachers.panel.sidebar.grades.GradeCopyGradeScaleDialog;
import fr.clementgre.pdf4teachers.panel.sidebar.grades.GradeTreeItem;
import fr.clementgre.pdf4teachers.utils.dialogs.alerts.OKAlert;
import fr.clementgre.pdf4teachers.utils.dialogs.alerts.WrongAlert;
import javafx.application.Platform;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Second Grades tab button: the open copy, checked by the teacher, is the reference to grade the copies without grades. */
public class BatchGrading {

    private final File reference;
    private final String referenceText;
    private final List<File> targets;
    private final List<String> failures = new ArrayList<>();
    private int done;

    private BatchGrading(File reference, String referenceText, List<File> targets){
        this.reference = reference;
        this.referenceText = referenceText;
        this.targets = targets;
    }

    public static void start(){
        if(!MainWindow.mainScreen.hasDocument(true)) return;

        String referenceText = describeOpenCopy();
        if(referenceText.isEmpty()){
            new WrongAlert(TR.tr("aiGrading.title"), TR.tr("aiGrading.batch.noReference"), null, false).showAndWait();
            return;
        }
        File reference = MainWindow.mainScreen.document.getFile();
        File answerKey = new File(MainWindow.userData.aiAnswerKeyPath);
        // Same folder only, as the grade scale copy does: the subject or the answer key may be in the Files tab
        List<File> targets = new ArrayList<>(MainWindow.filesTab.getOpenedFiles().stream()
                .filter(file -> !file.equals(reference) && !file.equals(answerKey) && reference.getParentFile().equals(file.getParentFile()) && !hasGrades(file))
                .toList());
        if(targets.isEmpty()){
            new OKAlert(TR.tr("aiGrading.title"), TR.tr("aiGrading.batch.nothing")).show();
            return;
        }
        if(!GradingAssistant.askWithAnswerKey(TR.tr("aiGrading.batch.confirm.header", targets.size()), TR.tr("aiGrading.batch.confirm.reference"),
                TR.tr("aiGrading.confirm.sentTo", Main.settings.aiUrl.getValue()), true, null)) return;

        // Same grade scale everywhere, or the model would get the copy without its lines
        GradeCopyGradeScaleDialog scale = new GradeCopyGradeScaleDialog(true);
        MainWindow.mainScreen.document.edition.save(false); // prepareCopyEditions reads the edit file and may ask "Save?" otherwise
        scale.prepareCopyEditions();
        List<File> ready = new ArrayList<>();
        for(File file : targets){
            int result = scale.copyToFile(file, true, false);
            if(result == 0) ready.add(file);
            else if(result == 2) break;
        }
        if(ready.isEmpty()) return;
        new BatchGrading(reference, referenceText, ready).next(0);
    }

    /** The grades and texts of the open copy, as ReferenceCopy text. */
    private static String describeOpenCopy(){
        List<GradeTreeItem> leaves = GradingAssistant.leaves();
        Map<Integer, Double> grades = new HashMap<>();
        for(int i = 0; i < leaves.size(); i++){
            double value = leaves.get(i).getCore().getValue();
            if(value != -1) grades.put(i, value);
        }
        List<String> texts = new ArrayList<>();
        for(int i = 0; i < MainWindow.mainScreen.document.getPagesNumber(); i++){
            for(Element element : MainWindow.mainScreen.document.getPage(i).getElements()){
                if(element instanceof TextElement text) texts.add(text.getText());
            }
        }
        return ReferenceCopy.describe(GradingAssistant.scaleLines(leaves), grades, ReferenceCopy.remarks(texts, TR.tr("aiGrading.appreciationPrefix")));
    }

    /** True if the copy has at least one grade filled (read from its edit file, without opening it). */
    private static boolean hasGrades(File file){
        try{
            for(Element element : Edition.simpleLoad(Edition.getEditFile(file))){
                if(element instanceof GradeElement grade && grade.getValue() != -1) return true;
            }
            return false;
        }catch(Exception e){
            return true; // Unreadable edit file: left alone
        }
    }

    private void next(int index){
        if(MainWindow.mainScreen.hasDocument(false)) MainWindow.mainScreen.document.edition.save(false); // No "Save?" dialog when opening the next copy
        if(index >= targets.size()){
            finish();
            return;
        }
        File file = targets.get(index);
        MainWindow.mainScreen.openFile(file);
        // openFile loads the copy in a runLater: this one runs after it
        Platform.runLater(() -> {
            if(!MainWindow.mainScreen.hasDocument(false) || !file.equals(MainWindow.mainScreen.document.getFile())){
                failures.add(file.getName());
                next(index + 1);
                return;
            }
            GradingAssistant.gradeOpenCopy(TR.tr("aiGrading.batch.loading", String.valueOf(index + 1), String.valueOf(targets.size()), file.getName()), referenceText, false,
                    () -> {
                        done++;
                        next(index + 1);
                    },
                    message -> {
                        failures.add(file.getName() + " : " + message);
                        next(index + 1);
                    },
                    this::finish);
        });
    }

    private void finish(){
        if(MainWindow.mainScreen.hasDocument(false)) MainWindow.mainScreen.document.edition.save(false);
        MainWindow.filesTab.refresh();
        MainWindow.mainScreen.openFile(reference);
        String details = failures.isEmpty() ? null : TR.tr("aiGrading.batch.failed") + "\n" + String.join("\n", failures);
        new OKAlert(TR.tr("aiGrading.title"), TR.tr("aiGrading.batch.done", done, targets.size()), details).show();
    }
}
