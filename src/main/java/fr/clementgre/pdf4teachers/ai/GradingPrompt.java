package fr.clementgre.pdf4teachers.ai;

import java.util.List;

/** Messages sent to the model to grade one copy. */
public class GradingPrompt {
    
    /** One grade scale leaf: id sent to the model, path such as "Ex 1 > a", and its total. */
    public record ScaleLine(int id, String path, double total) {}
    
    public static String system(){
        return """
                Tu es un enseignant qui corrige une copie d'élève. Tu reçois le barème, le corrigé détaillé, puis les pages scannées de la copie.
                Note chaque ligne du barème dont l'identifiant est donné, entre 0 et son total, par pas de 0,25, en suivant le barème détaillé du corrigé.
                Réponds uniquement par un objet JSON, sans autre texte :
                {"notes": {"<id>": <note>, ...}, "appreciation": "<2 à 3 phrases bienveillantes adressées à l'élève>"}""";
    }
    
    public static String user(List<ScaleLine> lines, String answerKey){
        StringBuilder text = new StringBuilder("Barème (identifiant | ligne | total) :\n");
        for(ScaleLine line : lines){
            text.append(line.id()).append(" | ").append(line.path()).append(" | ").append(line.total()).append('\n');
        }
        return text.append("\nCorrigé :\n").append(answerKey).toString();
    }
}
