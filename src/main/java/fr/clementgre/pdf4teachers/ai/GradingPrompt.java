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
                Pour chaque ligne, indique aussi où commence sa réponse sur la copie (l'étiquette de la question, par exemple "a)") :
                numéro de page à partir de 1 dans l'ordre des images, puis x et y lus sur les règles graduées de 0 à 100 dessinées sur chaque image
                (règle du haut pour x, règles de gauche et de droite pour y, 0 en haut et 100 en bas). Lis la graduation à la hauteur exacte de l'étiquette.
                Donne aussi "fin" : la graduation x, sur la règle du haut, où se termine la dernière ligne de la réponse.
                Si une question n'a aucune réponse sur la copie, ne donne pas de position pour sa ligne.
                Pour chaque ligne qui n'a pas tous ses points, écris une remarque courte (une ou deux lignes) : la bonne réponse tirée du corrigé,
                éventuellement précédée de ce que tu as lu (par exemple "Lu : [14, 10, 8, 21, 6]. Il manque le 17.").
                Pour une question sans réponse, la remarque donne aussi la bonne réponse, jamais seulement "Réponse vide".
                Pour une ligne de QCM, ne calcule pas la note : recopie les lettres lues sur la copie, telles qu'écrites, sans les corriger
                (chaîne vide pour une question sans réponse), et reporte depuis le corrigé la grille des bonnes réponses et les points
                (bonne réponse, mauvaise réponse, absence de réponse) dans "qcm".
                Réponds uniquement par un objet JSON, sans autre texte :
                {"notes": {"<id>": <note>, ...}, "positions": {"<id>": {"page": <n>, "x": <x>, "y": <y>, "fin": <x de fin>}, ...},
                 "remarques": {"<id>": "<remarque>", ...},
                 "qcm": {"<id>": {"lus": {"1": "<lettre>", ...}, "attendues": {"1": "<lettre>", ...}, "bonne": <points>, "fausse": <points>, "vide": <points>}},
                 "appreciation": "<appréciation>"}
                L'appréciation est celle d'un professeur de lycée sur une copie : ton formel et impersonnel, ni prénom, ni tutoiement,
                ni point d'exclamation, ni encouragement générique. Deux ou trois phrases courtes et factuelles : ce qui est acquis,
                les erreurs principales, puis "À revoir :" suivi des notions précises à retravailler.
                Exemple : "Tableaux bien maîtrisés. Erreurs sur les dictionnaires et les compréhensions. À revoir : parcours avec items(), del.\"""";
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
