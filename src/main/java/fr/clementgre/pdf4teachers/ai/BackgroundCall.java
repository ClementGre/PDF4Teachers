package fr.clementgre.pdf4teachers.ai;

import fr.clementgre.pdf4teachers.Main;
import fr.clementgre.pdf4teachers.interfaces.windows.MainWindow;
import fr.clementgre.pdf4teachers.interfaces.windows.language.TR;
import fr.clementgre.pdf4teachers.utils.dialogs.alerts.ErrorAlert;
import fr.clementgre.pdf4teachers.utils.dialogs.alerts.LoadingAlert;
import javafx.application.Platform;
import java.io.File;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Runs a model call off the JavaFX thread behind a modal wait dialog, and turns failures into advice for the teacher. */
class BackgroundCall {

    interface Work<T> {
        /** Returns null to stop silently (cancelled). */
        T run(BooleanSupplier cancelled) throws Exception;
    }

    /**
     * Runs work off the JavaFX thread behind a modal wait dialog. Closing the dialog in any way cancels.
     * onDone runs on the JavaFX thread, only if not cancelled and the same document is still open.
     */
    static <T> void run(String loadingText, Work<T> work, Consumer<T> onDone){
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
}
