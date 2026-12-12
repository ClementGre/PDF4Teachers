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
                Pour chaque ligne, indique aussi où commence sa réponse sur la copie (l'étiquette de la question, par exemple « a) ») :
                numéro de page à partir de 1 dans l'ordre des images, puis x et y lus sur les règles graduées de 0 à 100 dessinées sur chaque image
                (règle du haut pour x, règles de gauche et de droite pour y, 0 en haut et 100 en bas). Lis la graduation à la hauteur exacte de l'étiquette.
                Si une question n'a aucune réponse sur la copie, ne donne pas de position pour sa ligne.
                Réponds uniquement par un objet JSON, sans autre texte :
                {"notes": {"<id>": <note>, ...}, "positions": {"<id>": {"page": <n>, "x": <x>, "y": <y>}, ...}, "appreciation": "<2 à 3 phrases bienveillantes adressées à l'élève>"}""";
    }

    public static String user(List<ScaleLine> lines, String answerKey, int pageCount){
        StringBuilder text = new StringBuilder("La copie a " + pageCount + " pages, dans l'ordre des images.\n\n")
                .append("Barème (identifiant | ligne | total) :\n");
        for(ScaleLine line : lines){
            text.append(line.id()).append(" | ").append(line.path()).append(" | ").append(line.total()).append('\n');
        }
        return text.append("\nCorrigé :\n").append(answerKey).toString();
    }
}
