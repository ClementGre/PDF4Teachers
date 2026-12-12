package fr.clementgre.pdf4teachers.ai;

import fr.clementgre.pdf4teachers.document.editions.undoEngine.UType;
import fr.clementgre.pdf4teachers.document.editions.undoEngine.UndoAction;
import fr.clementgre.pdf4teachers.document.editions.undoEngine.UndoEngine;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class UndoGroupTest {
    
    /** Stands for a grade change, registered the way GradeElement registers its value changes. */
    private static class Change extends UndoAction {
        private final String name;
        private final List<String> undone;
        Change(String name, List<String> undone){
            super(UType.ELEMENT);
            this.name = name;
            this.undone = undone;
        }
        @Override public boolean undoAndInvert(){
            undone.add(name);
            return true;
        }
        @Override public String toString(){
            return name;
        }
    }
    
    @Test
    void oneUndoRemovesTheWholeGroupAndOnlyIt(){
        UndoEngine engine = new UndoEngine();
        List<String> undone = new ArrayList<>();
        Change teacher = new Change("teacher", undone);
        engine.registerNewAction(teacher);
        
        UndoGroup.run(engine, () -> {
            engine.registerNewAction(new Change("a", undone));
            engine.registerNewAction(new Change("b", undone));
        });
        engine.undo();
        
        assertEquals(List.of("b", "a"), undone);
        assertSame(teacher, engine.getUndoNextAction());
    }
    
    @Test
    void topOfStackIsNotTheLastChangeAfterTheGroup(){
        UndoEngine engine = new UndoEngine();
        List<String> undone = new ArrayList<>();
        Change last = new Change("last", undone);
        UndoGroup.run(engine, () -> engine.registerNewAction(last));
        // A grade's listener skips registering when the top action is its own: the group must not end on a change.
        assertNotSame(last, engine.getUndoNextAction());
        assertNull(engine.getOverrideUndoType());
    }
    
    @Test
    void emptyGroupStillUndoesInOneStep(){
        UndoEngine engine = new UndoEngine();
        List<String> undone = new ArrayList<>();
        Change teacher = new Change("teacher", undone);
        engine.registerNewAction(teacher);
        UndoGroup.run(engine, () -> {});
        engine.undo();
        assertSame(teacher, engine.getUndoNextAction());
        assertEquals(List.of(), undone);
    }
}
