package fr.clementgre.pdf4teachers.datasaving.settings;

import fr.clementgre.pdf4teachers.Main;
import fr.clementgre.pdf4teachers.utils.SecretBox;
import javafx.scene.control.PasswordField;
import javafx.scene.layout.HBox;

import java.nio.file.Path;

/**
 * A text setting stored encrypted in the settings file (see SecretBox) and typed in a masked field.
 * getValue() is the encrypted token, as saved; getSecret() is the clear value.
 */
public class SecretSetting extends StringSetting {
    
    public SecretSetting(boolean hasEditPane, String icon, String path, String title, String description){
        super("", hasEditPane, icon, path, title, description);
    }
    
    private static Path keyFile(){
        return Path.of(Main.dataFolder, "secret.key");
    }
    
    public String getSecret(){
        return SecretBox.decrypt(getValue(), keyFile());
    }
    
    @Override
    public HBox getDefaultEditPane(){
        PasswordField field = new PasswordField();
        field.setText(getSecret());
        field.setPrefWidth(220);
        field.textProperty().addListener((observable, oldValue, newValue) ->
                setValue(newValue.isBlank() ? "" : SecretBox.encrypt(newValue.trim(), keyFile())));
        return new HBox(field);
    }
}
