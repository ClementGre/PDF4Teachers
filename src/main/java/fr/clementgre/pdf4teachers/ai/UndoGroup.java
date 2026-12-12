package fr.clementgre.pdf4teachers.ai;

import fr.clementgre.pdf4teachers.document.editions.undoEngine.UType;
import fr.clementgre.pdf4teachers.document.editions.undoEngine.UndoAction;
import fr.clementgre.pdf4teachers.document.editions.undoEngine.UndoEngine;

/**
 * Runs changes so that one Ctrl+Z undoes all of them. UndoEngine undoes the NO_COUNT_BEFORE actions on top of the stack
 * together with the regular action below them: a regular marker opens the group, every change is forced to NO_COUNT_BEFORE.
 * A closing marker keeps a grade's own action off the top, otherwise the grade's next edit would merge into the group.
 */
public class UndoGroup {
    
    private static class Marker extends UndoAction {
        Marker(UType type){
            super(type);
        }
        @Override public boolean undoAndInvert(){
            return true;
        }
        @Override public String toString(){
            return "AI grading marker";
        }
    }
    
    public static void run(UndoEngine engine, Runnable changes){
        engine.registerNewAction(new Marker(UType.ELEMENT));
        engine.setOverrideUndoType(UType.ELEMENT_NO_COUNT_BEFORE);
        try{
            changes.run();
            engine.registerNewAction(new Marker(UType.ELEMENT_NO_COUNT_BEFORE));
        }finally{
            engine.setOverrideUndoType(null);
        }
    }
}
