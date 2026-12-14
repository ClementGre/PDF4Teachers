package fr.clementgre.pdf4teachers.ai;

import fr.clementgre.pdf4teachers.document.editions.Edition;
import fr.clementgre.pdf4teachers.interfaces.windows.MainWindow;
import fr.clementgre.pdf4teachers.interfaces.windows.language.TR;
import fr.clementgre.pdf4teachers.interfaces.windows.log.Log;
import fr.clementgre.pdf4teachers.utils.dialogs.alerts.ButtonPosition;
import fr.clementgre.pdf4teachers.utils.dialogs.alerts.CustomAlert;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;

import java.io.File;
import java.util.List;
import java.util.stream.Collectors;

/** The AI grades are proposals until the teacher validates the copy: a copy left to validate is not exported. */
public class GradeValidation {

    /** Called once a proposal is applied to the open copy. */
    static void markOpenCopy(){
        Edition.toValidateProperty().set(true);
        Edition.setUnsave("AIGradesProposed");
    }

    /** Changing a grade by hand does not validate: only this does. */
    public static void validateOpenCopy(){
        if(!MainWindow.mainScreen.hasDocument(false)) return;
        Edition.toValidateProperty().set(false);
        Edition.setUnsave("AIGradesValidated");
        MainWindow.mainScreen.document.edition.save(false); // Updates the Files tab at once
    }

    public static boolean isToValidate(File pdf){
        if(MainWindow.mainScreen != null && MainWindow.mainScreen.hasDocument(false) && pdf.equals(MainWindow.mainScreen.document.getFile())){
            return Edition.toValidateProperty().get();
        }
        try{
            return Edition.isToValidate(Edition.getEditFile(pdf));
        }catch(Exception e){ // Broken YAML throws unchecked exceptions
            Log.e(e);
            return true; // Unreadable: no export of grades nobody checked
        }
    }

    static List<File> toValidate(List<File> files){
        return files.stream().filter(GradeValidation::isToValidate).toList();
    }

    /** True if some files are still to validate, after telling the teacher, who may open the first one. */
    public static boolean refusesExport(List<File> files){
        List<File> pending = toValidate(files);
        if(pending.isEmpty()) return false;
        String names = pending.stream().map(File::getName).collect(Collectors.joining("\n"));
        CustomAlert alert = new CustomAlert(Alert.AlertType.WARNING, TR.tr("aiGrading.title"),
                TR.tr("aiGrading.validate.exportRefused", pending.size()), names);
        ButtonType open = alert.addDefaultButton(TR.tr("aiGrading.validate.openFirst"));
        alert.addCancelButton(ButtonPosition.CLOSE);
        if(alert.getShowAndWait() == open) MainWindow.mainScreen.openFile(pending.getFirst());
        return true;
    }
}
