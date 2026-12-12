package fr.clementgre.pdf4teachers.ai;

import fr.clementgre.pdf4teachers.document.editions.undoEngine.UType;
import fr.clementgre.pdf4teachers.document.editions.undoEngine.UndoAction;
import fr.clementgre.pdf4teachers.document.editions.undoEngine.UndoEngine;

/**
 * One Ctrl+Z undoes all the changes: a regular marker, then NO_COUNT_BEFORE actions, which UndoEngine undoes together.
 * The closing marker stops the next grade edit from merging into the group.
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
