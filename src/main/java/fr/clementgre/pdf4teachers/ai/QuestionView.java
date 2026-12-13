package fr.clementgre.pdf4teachers.ai;

import fr.clementgre.pdf4teachers.document.editions.elements.Element;
import fr.clementgre.pdf4teachers.document.editions.elements.GradeElement;
import fr.clementgre.pdf4teachers.interfaces.windows.MainWindow;
import fr.clementgre.pdf4teachers.interfaces.windows.language.TR;
import fr.clementgre.pdf4teachers.interfaces.windows.log.Log;
import fr.clementgre.pdf4teachers.panel.sidebar.grades.GradeTreeItem;
import javafx.application.Platform;
import javafx.beans.InvalidationListener;
import javafx.embed.swing.SwingFXUtils;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import org.apache.pdfbox.pdmodel.common.PDRectangle;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleUnaryOperator;

/** "By question" tab: one grade scale line from copy to copy, with the scan crop, what was read and the grade, graded with the keyboard. */
public class QuestionView extends BorderPane {

    private static final double STEP = 0.25;
    private static final int DPI = 120;

    private final ComboBox<String> lines = new ComboBox<>();
    private final Label copyName = new Label(), rank = new Label(), reading = new Label(), grade = new Label();
    private final ImageView crop = new ImageView();
    private final InvalidationListener gradeChanged = o -> showGrade(); // also follows Ctrl+Z
    private Map<String, CopyReadings.Entry> readings = Map.of();
    private String path; // the chosen line, kept from copy to copy
    private GradeElement shown;
    private int renderId; // only the last crop asked for is displayed

    public QuestionView(){
        lines.setOnAction(e -> {
            if(lines.getValue() != null && !lines.getValue().equals(path)){
                path = lines.getValue();
                show();
            }
        });
        lines.setOnHidden(e -> requestFocus()); // the arrows go back to the view, not to the list
        HBox top = new HBox(20, lines, copyName, rank);
        top.setAlignment(Pos.CENTER_LEFT);
        top.setPadding(new Insets(10));

        crop.setPreserveRatio(true);
        reading.setFont(Font.font(20));
        reading.setWrapText(true);
        VBox content = new VBox(10, crop, reading);
        content.setPadding(new Insets(10));
        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setFocusTraversable(false);
        scroll.setOnMouseClicked(e -> requestFocus());
        crop.fitWidthProperty().bind(scroll.widthProperty().subtract(40));

        grade.setFont(Font.font(null, FontWeight.BOLD, 24));
        HBox bottom = new HBox(40, grade, new Label(TR.tr("aiGrading.question.keys")));
        bottom.setAlignment(Pos.CENTER_LEFT);
        bottom.setPadding(new Insets(10));

        setTop(top);
        setCenter(scroll);
        setBottom(bottom);
        setOnKeyPressed(this::keyPressed);
        // status goes OPEN before the edit file is loaded: runLater waits for the grades
        MainWindow.mainScreen.statusProperty().addListener((observable, oldValue, newValue) -> {
            if(MainWindow.questionTab.isSelected()) Platform.runLater(this::refresh);
        });
    }

    /** Called when the tab is selected. */
    public void open(){
        refresh();
        Platform.runLater(this::requestFocus);
    }

    /** Reloads the open copy: its lines, its readings, its rank. */
    public void refresh(){
        if(!MainWindow.mainScreen.hasDocument(false)){
            lines.getItems().clear();
            copyName.setText("");
            rank.setText("");
            readings = Map.of();
            show();
            return;
        }
        File file = MainWindow.mainScreen.document.getFile();
        List<String> paths = GradingAssistant.leaves().stream().map(item -> GradingAssistant.pathOf(item.getCore())).toList();
        if(!lines.getItems().equals(paths)) lines.getItems().setAll(paths);
        if(path == null && !paths.isEmpty()) path = paths.getFirst();
        lines.setValue(path); // kept even if this copy lacks the line, for the next ones
        readings = CopyReadings.load(CopyReadings.fileFor(file));
        copyName.setText(file.getName());
        List<File> files = MainWindow.filesTab.getOpenedFiles();
        rank.setText(files.contains(file) ? TR.tr("aiGrading.question.rank", files.indexOf(file) + 1, files.size()) : "");
        show();
    }

    private GradeElement current(){
        if(!MainWindow.mainScreen.hasDocument(false) || path == null) return null;
        return GradingAssistant.leaves().stream().map(GradeTreeItem::getCore)
                .filter(core -> path.equals(GradingAssistant.pathOf(core))).findFirst().orElse(null);
    }

    /** The crop, the reading and the grade of the chosen line. */
    private void show(){
        if(shown != null) shown.valueProperty().removeListener(gradeChanged);
        shown = current();
        if(shown != null) shown.valueProperty().addListener(gradeChanged);
        showGrade();
        renderId++;
        crop.setImage(null);
        if(!MainWindow.mainScreen.hasDocument(false)){
            reading.setText("");
            return;
        }
        CopyReadings.Entry entry = path == null ? null : readings.get(path);
        reading.setText(entry == null || entry.text().isBlank() ? TR.tr("aiGrading.question.none") : entry.text());
        if(entry != null && entry.page() != -1){
            // The model's box is often short: widen it to the grades around when the grade is on that page
            if(shown != null && shown.isFilled() && shown.getPageNumber() == entry.page()){
                double[] band = answerBand(shown);
                render(entry.page(), Math.min(entry.top(), band[0]), Math.max(entry.bottom(), band[1]));
            }else render(entry.page(), entry.top(), entry.bottom());
        }else if(shown != null && shown.isFilled()){
            double[] band = answerBand(shown);
            render(shown.getPageNumber(), band[0], band[1]);
        }else render(0, 0, 1);
    }

    private void showGrade(){
        if(shown == null) grade.setText("");
        else grade.setText((shown.getValue() == -1 ? "-" : MainWindow.gradesDigFormat.format(shown.getValue()))
                + " / " + MainWindow.gradesDigFormat.format(shown.getTotal()));
    }

    /** Renders the crop off the JavaFX thread; dropped if the view moved on meanwhile. */
    private void render(int page, double top, double bottom){
        int id = renderId;
        File pdf = MainWindow.mainScreen.document.getFile();
        Thread thread = new Thread(() -> {
            Image image = null;
            try{
                image = SwingFXUtils.toFXImage(PdfMaterial.renderBand(pdf, page, top, bottom, DPI), null);
            }catch(IOException | RuntimeException e){
                Log.e(e);
            }
            Image result = image;
            Platform.runLater(() -> {
                if(id == renderId) crop.setImage(result);
            });
        }, "QuestionView crop");
        thread.setDaemon(true);
        thread.start();
    }

    private void keyPressed(KeyEvent e){
        if(e.isShortcutDown() || e.isAltDown()) return; // Ctrl+Z and the other shortcuts
        KeyCode code = e.getCode();
        String text = e.getText();
        switch(code){
            case LEFT, KP_LEFT -> moveLine(-1);
            case RIGHT, KP_RIGHT -> moveLine(1);
            case UP, KP_UP -> moveCopy(false);
            case DOWN, KP_DOWN -> moveCopy(true);
            default -> {
                if("0".equals(text) || code == KeyCode.DIGIT0 || code == KeyCode.NUMPAD0) setGrade(value -> 0);
                else if(code == KeyCode.T) setGrade(value -> Double.MAX_VALUE);
                else if("+".equals(text) || code == KeyCode.ADD || code == KeyCode.PLUS) setGrade(value -> value + STEP);
                else if("-".equals(text) || code == KeyCode.SUBTRACT || code == KeyCode.MINUS) setGrade(value -> value - STEP);
                else return;
            }
        }
        e.consume();
    }

    private void moveLine(int step){
        int index = lines.getItems().indexOf(path) + step;
        if(index >= 0 && index < lines.getItems().size()) lines.setValue(lines.getItems().get(index));
    }

    private void moveCopy(boolean next){
        if(!MainWindow.mainScreen.hasDocument(false)) return;
        MainWindow.mainScreen.document.edition.save(false); // no "Save?" dialog when opening the other copy
        if(next) MainWindow.filesTab.loadNextFile();
        else MainWindow.filesTab.loadPreviousFile();
        // The status listener reloads the view once the copy is open
    }

    /** Same path as typing in the Grades tab: GradeElement registers the undo action. Clamped to [0, total]. */
    private void setGrade(DoubleUnaryOperator change){
        if(shown == null || !MainWindow.mainScreen.hasDocument(false)) return; // a key between closeFile and the refresh
        // A new grade goes next to the answer read, else below the grades of its page: the mouse is not on the hidden copy
        boolean place = shown.getValue() == -1 && !shown.isAlwaysVisible();
        if(place){
            int page = shown.getPageNumber(), y;
            CopyReadings.Entry entry = readings.get(path);
            if(entry != null && entry.page() >= 0 && entry.page() < MainWindow.mainScreen.document.getPagesNumber()){
                page = entry.page();
                y = Math.clamp((int) (entry.top() * Element.GRID_HEIGHT), 1, (int) (Element.GRID_HEIGHT * 0.97));
            }else y = belowLowestGrade(page);
            // The value listener moves the grade to this page and Y, then places the new subtotals next to it (makeSum)
            MainWindow.mainScreen.document.setCurrentPage(page);
            shown.nextRealYToUse = y; // non-zero: the value listener skips select(), which moves the focus to the Grades tab
        }
        double value = shown.getValue() == -1 ? 0 : shown.getValue();
        shown.setValue(Math.clamp(change.applyAsDouble(value), 0, Math.max(0, shown.getTotal())));
        if(place){
            shown.nextRealYToUse = 0;
            shown.setRealX((int) (Element.GRID_WIDTH * 0.05)); // the listener used the mouse X
        }
    }

    /**
     * Top and bottom of the answer, as fractions of the page height: from 10 % above the grade, but not above the
     * previous grade, down to the next grade. The model does not always put the grade at the start of the answer.
     */
    private static double[] answerBand(GradeElement grade){
        // A3 spread: the other half's grades belong to other answers
        var pdf = MainWindow.mainScreen.document.pdfPagesRender.getDocument();
        PDRectangle box = pdf == null ? null : pdf.getPage(grade.getPageNumber()).getCropBox();
        boolean spread = box != null && box.getWidth() > box.getHeight();
        boolean right = grade.getRealX() >= Element.GRID_WIDTH / 2;
        double y = grade.getRealY();
        double previous = 0, next = Element.GRID_HEIGHT;
        for(Element element : MainWindow.mainScreen.document.getPage(grade.getPageNumber()).getElements()){
            if(!(element instanceof GradeElement other) || other == grade || !other.isFilled()) continue;
            if(spread && (other.getRealX() >= Element.GRID_WIDTH / 2) != right) continue;
            if(other.getRealY() < y) previous = Math.max(previous, Math.min(y, other.getRealY() + other.getRealHeight()));
            else if(other.getRealY() > y + grade.getRealHeight()) next = Math.min(next, other.getRealY());
        }
        double top = Math.max(y - Element.GRID_HEIGHT * 0.1, previous) / Element.GRID_HEIGHT;
        return new double[]{top, Math.max(next / Element.GRID_HEIGHT, y / Element.GRID_HEIGHT + 0.1)};
    }

    /** Just below the lowest grade placed on the page, or the top of the page. */
    private int belowLowestGrade(int page){
        double y = 1;
        for(Element element : MainWindow.mainScreen.document.getPage(page).getElements()){
            if(element instanceof GradeElement other && other != shown && other.isFilled())
                y = Math.max(y, other.getRealY() + (double) other.getRealHeight() + Element.GRID_HEIGHT * 0.005);
        }
        return (int) Math.min(y, Element.GRID_HEIGHT * 0.97);
    }
}
