package fr.clementgre.pdf4teachers.ai;

import fr.clementgre.pdf4teachers.Main;
import fr.clementgre.pdf4teachers.interfaces.windows.MainWindow;
import fr.clementgre.pdf4teachers.interfaces.windows.language.TR;
import fr.clementgre.pdf4teachers.utils.dialogs.alerts.ErrorAlert;
import fr.clementgre.pdf4teachers.utils.dialogs.alerts.LoadingAlert;
import javafx.application.Platform;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import java.io.File;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Runs a model call in a thread behind a wait dialog. */
class BackgroundCall {

    interface Work<T> {
        /** Returns null to stop silently (cancelled). status: a line shown under the wait text, from any thread. */
        T run(BooleanSupplier cancelled, Consumer<String> status) throws Exception;
    }

    /** Closing the dialog cancels. onDone runs on the JavaFX thread if the same document is still open. */
    static <T> void run(String loadingText, Work<T> work, Consumer<T> onDone){
        run(loadingText, work, onDone, message -> new ErrorAlert(TR.tr("aiGrading.error.header"), message, false).showAndWait(), () -> {});
    }

    /** onError gets the message to show; onCancel runs when cancelled or when the document changed meanwhile. */
    static <T> void run(String loadingText, Work<T> work, Consumer<T> onDone, Consumer<String> onError, Runnable onCancel){
        File document = MainWindow.mainScreen.document.getFile();
        LoadingAlert loading = new LoadingAlert(true, TR.tr("aiGrading.title"), loadingText);
        // The dialog takes the focus: a key typed in another window (Enter, Space) must not cancel. Escape and a click still do.
        for(ButtonType type : loading.getButtonTypes()){
            Button button = (Button) loading.getDialogPane().lookupButton(type);
            button.setDefaultButton(false);
            button.setFocusTraversable(false);
        }
        // Shared between threads
        AtomicBoolean cancelled = new AtomicBoolean();
        AtomicBoolean finished = new AtomicBoolean(); // closing the alert ourselves must not count as a cancel

        Thread worker = new Thread(() -> {
            try{
                T result = work.run(cancelled::get, text -> Platform.runLater(() -> loading.setCurrentTaskText(text)));
                Platform.runLater(() -> {
                    finished.set(true);
                    loading.close();
                    if(cancelled.get()) return; // The hidden handler already called onCancel
                    if(result == null || !document.equals(MainWindow.mainScreen.document == null ? null : MainWindow.mainScreen.document.getFile())){
                        onCancel.run();
                        return;
                    }
                    onDone.accept(result);
                });
            }catch(Throwable e){ // Errors too (out of memory on a big copy): the modal dialog must always close
                if(cancelled.get()) return; // Cancelled: the interruption is expected; the hidden handler calls onCancel
                String message = e instanceof Exception exception ? errorMessage(exception) : e.toString();
                Platform.runLater(() -> {
                    finished.set(true);
                    loading.close();
                    onError.accept(message);
                });
            }
        }, "AI grading");
        worker.setDaemon(true);

        loading.setOnHidden(e -> {
            if(finished.get()) return;
            cancelled.set(true);
            worker.interrupt();
            onCancel.run();
        });
        loading.show();
        worker.start();
    }

    /** What to fix, then the technical detail. */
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
}
