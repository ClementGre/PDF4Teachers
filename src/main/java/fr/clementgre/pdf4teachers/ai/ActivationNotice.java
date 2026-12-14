package fr.clementgre.pdf4teachers.ai;

import fr.clementgre.pdf4teachers.Main;
import fr.clementgre.pdf4teachers.interfaces.windows.language.TR;
import fr.clementgre.pdf4teachers.interfaces.windows.log.Log;
import fr.clementgre.pdf4teachers.utils.PlatformUtils;
import fr.clementgre.pdf4teachers.utils.dialogs.alerts.ButtonPosition;
import fr.clementgre.pdf4teachers.utils.dialogs.alerts.CustomAlert;
import javafx.application.Platform;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/** Turning the grading help on asks for a confirmation that states the conditions of use, with a link to the GDPR notes. */
public class ActivationNotice {

    /** Call once the settings are loaded: loading them must not show the dialog. */
    public static void install(){
        Main.settings.aiEnabled.valueProperty().addListener((observable, oldValue, newValue) -> {
            // Not from inside the listener: the setting may be changing during a layout pass
            if(newValue && !oldValue) Platform.runLater(() -> {
                if(!confirm()) Main.settings.aiEnabled.setValue(false);
            });
        });
    }

    private static boolean confirm(){
        while(true){
            CustomAlert alert = new CustomAlert(Alert.AlertType.CONFIRMATION, TR.tr("aiGrading.title"),
                    TR.tr("aiGrading.enable.header"), TR.tr("aiGrading.enable.details"));
            ButtonType enable = alert.addDefaultButton(TR.tr("aiGrading.enable.run"));
            ButtonType notes = alert.addButton(TR.tr("aiGrading.enable.readNotes"), ButtonPosition.OTHER_LEFT);
            alert.addCancelButton(ButtonPosition.CLOSE);
            ButtonType result = alert.getShowAndWait();
            if(result == enable) return true;
            if(result != notes) return false;
            openNotes();
        }
    }

    /** The PDF is bundled with the app, so it opens offline and matches the installed version. */
    private static void openNotes(){
        String name = Main.settings.language.getValue().startsWith("fr") ? "rgpd-fr.pdf" : "rgpd-en.pdf";
        File file = new File(Main.dataFolder + name);
        try(InputStream in = ActivationNotice.class.getResourceAsStream("/rgpd/" + name)){
            if(in == null) throw new IOException("Missing resource /rgpd/" + name);
            Files.copy(in, file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            PlatformUtils.openFile(file.getAbsolutePath());
        }catch(IOException e){
            Log.eNotified(e, "Unable to open the GDPR notes");
        }
    }
}
