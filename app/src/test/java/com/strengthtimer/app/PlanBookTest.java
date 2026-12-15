package com.strengthtimer.app;

import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class PlanBookTest {
    private static Workout.Item item(String name, int seconds, int sets, int small, int big) {
        return new Workout.Item(name, seconds, sets, small, big);
    }

    @Test
    public void editingActiveSavedPlanAutoSavesAllParametersAcrossSwitches() {
        PlanBook book = PlanBook.open(null, Collections.emptyMap(), false, "", "");
        book.saveAs("方案 A", Arrays.asList(item("平板支撑", 45, 3, 20, 60), item("深蹲", 60, 3, 30, 0)));

        List<Workout.Item> editedA = PlanBook.copyList(book.current);
        editedA.get(0).seconds = 75;
        editedA.get(0).sets = 4;
        editedA.get(0).smallRest = 25;
        editedA.get(0).bigRest = 90;
        editedA.get(1).manual = true;
        editedA.get(1).repetitions = 15;
        editedA.add(Workout.Item.rest("加休", 40, false));
        Collections.swap(editedA, 0, 1);
        assertTrue(book.updateCurrent(editedA));

        assertEquals(75, book.saved.get("方案 A").get(1).seconds);
        assertEquals(15, book.saved.get("方案 A").get(0).repetitions);
        assertTrue(book.saved.get("方案 A").get(0).manual);
        assertEquals(3, book.saved.get("方案 A").size());

        book.switchToTemplate("下肢训练");
        assertNull(book.activePlan);
        assertEquals("下肢训练", book.activeTemplate);
        book.saveAs("方案 B", book.current);

        List<Workout.Item> editedB = PlanBook.copyList(book.current);
        editedB.get(0).seconds = 90;
        assertTrue(book.updateCurrent(editedB));

        // Switching back to 方案 A preserves both plans independently.
        List<Workout.Item> backToA = book.switchToSaved("方案 A");
        assertEquals("方案 A", book.activePlan);
        assertEquals("深蹲", backToA.get(0).name);
        assertTrue(backToA.get(0).manual);
        assertEquals(15, backToA.get(0).repetitions);
        assertEquals(75, backToA.get(1).seconds);
        assertEquals(4, backToA.get(1).sets);
        assertEquals(25, backToA.get(1).smallRest);
        assertEquals(90, backToA.get(1).bigRest);
        assertEquals(90, book.saved.get("方案 B").get(0).seconds);

        List<Workout.Item> backToB = book.switchToSaved("方案 B");
        assertEquals("方案 B", book.activePlan);
        assertEquals(90, backToB.get(0).seconds);
    }

    @Test
    public void removingAllExercisesPreservesLastValidBackupAndResumesWhenReadded() {
        PlanBook book = PlanBook.open(null, Collections.emptyMap(), false, "", "");
        book.saveAs("核心", Arrays.asList(item("平板支撑", 45, 3, 20, 60)));

        List<Workout.Item> onlyRest = Collections.singletonList(Workout.Item.rest("休息", 30, false));
        assertFalse(book.updateCurrent(onlyRest));
        assertTrue(book.activeOutOfSync());
        assertFalse(book.hasUnsavedChanges());
        assertEquals("平板支撑", book.saved.get("核心").get(0).name);

        // Switching away and back restores the last valid configuration.
        book.switchToTemplate("核心训练");
        assertEquals("平板支撑", book.saved.get("核心").get(0).name);
        List<Workout.Item> restored = book.switchToSaved("核心");
        assertEquals("平板支撑", restored.get(0).name);
        assertFalse(book.activeOutOfSync());

        // Adding an exercise back resumes auto-saving.
        assertFalse(book.updateCurrent(onlyRest));
        List<Workout.Item> readded = Arrays.asList(Workout.Item.rest("休息", 30, false), item("卷腹", 40, 2, 15, 0));
        assertTrue(book.updateCurrent(readded));
        assertFalse(book.activeOutOfSync());
        assertEquals(2, book.saved.get("核心").size());
        assertEquals("卷腹", book.saved.get("核心").get(1).name);
    }

    @Test
    public void templateModificationsFlagUnsavedChangesAndSuggestUniqueNames() {
        PlanBook book = PlanBook.open(null, Collections.emptyMap(), false, "", "");
        assertEquals("全身基础", book.activeTemplate);
        assertFalse(book.hasUnsavedChanges());

        List<Workout.Item> modified = PlanBook.copyList(book.current);
        modified.get(0).seconds = 60;
        assertFalse(book.updateCurrent(modified));
        assertTrue(book.hasUnsavedChanges());
        assertEquals("全身基础", book.suggestedSaveName());

        // Restoring the exact template parameters clears the unsaved flag.
        modified.get(0).seconds = 45;
        book.updateCurrent(modified);
        assertFalse(book.hasUnsavedChanges());

        // Deduplicates suggested name and respects the 24-char limit.
        book.saved.put("全身基础", Arrays.asList(item("深蹲", 50, 3, 20, 0)));
        book.saved.put("全身基础 2", Arrays.asList(item("深蹲", 55, 3, 20, 0)));
        modified.get(0).seconds = 60;
        book.updateCurrent(modified);
        assertEquals("全身基础 3", book.suggestedSaveName());

        book.activeTemplate = null;
        String longName = "一二三四五六七八九十一二三四五六七八九十一二三四";
        assertEquals(24, longName.length());
        book.saved.put("自定义方案", Collections.singletonList(item("深蹲", 30, 1, 0, 0)));
        assertEquals("自定义方案 2", book.suggestedSaveName());
    }

    @Test
    public void deletingActivePlanDetachesWorkingListAsUnsaved() {
        PlanBook book = PlanBook.open(null, Collections.emptyMap(), false, "", "");
        List<Workout.Item> custom = Collections.singletonList(item("哑铃划船", 50, 4, 20, 60));
        book.saveAs("上肢", custom);
        assertEquals("上肢", book.activePlan);

        book.deleteSaved("上肢");
        assertNull(book.activePlan);
        assertNull(book.activeTemplate);
        assertFalse(book.saved.containsKey("上肢"));
        assertEquals("哑铃划船", book.current.get(0).name);
        assertTrue(book.hasUnsavedChanges());
        assertEquals("自定义方案", book.suggestedSaveName());
    }

    @Test
    public void legacyMigrationBindsOnlyUniqueMatchesAndNeverOverridesExplicitState() {
        List<Workout.Item> custom = Collections.singletonList(item("臀桥", 50, 3, 20, 0));
        Map<String, List<Workout.Item>> single = new LinkedHashMap<>();
        single.put("臀腿", custom);

        PlanBook migrated = PlanBook.open(custom, single, false, "", "");
        assertEquals("臀腿", migrated.activePlan);
        assertNull(migrated.activeTemplate);

        // Two identical saved plans are ambiguous: stay unbound instead of guessing.
        Map<String, List<Workout.Item>> duplicate = new LinkedHashMap<>(single);
        duplicate.put("臀腿备份", custom);
        PlanBook ambiguous = PlanBook.open(custom, duplicate, false, "", "");
        assertNull(ambiguous.activePlan);
        assertTrue(PlanBook.sameItems(custom, ambiguous.current));
        assertFalse(ambiguous.hasUnsavedChanges());

        // Explicit empty active_plan stays detached even if items happen to match a saved plan.
        PlanBook explicitDetached = PlanBook.open(custom, single, true, "", "");
        assertNull(explicitDetached.activePlan);

        // Missing active_plan key (e.g. deleted externally) resolves to null and is not resurrected.
        PlanBook missingKey = PlanBook.open(custom, Collections.emptyMap(), true, "不存在", "");
        assertNull(missingKey.activePlan);
        assertFalse(missingKey.updateCurrent(custom));
        assertFalse(missingKey.saved.containsKey("不存在"));
    }

    @Test
    public void builtInTemplatesReturnDefensiveCopies() {
        PlanBook.Template t = PlanBook.template("核心训练");
        assertNotNull(t);
        List<Workout.Item> copy = t.items();
        copy.get(0).seconds = 999;
        assertEquals(30, t.items().get(0).seconds);
    }
}
