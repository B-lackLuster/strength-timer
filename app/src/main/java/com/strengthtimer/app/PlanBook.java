package com.strengthtimer.app;

import java.util.*;

/** Tracks the active workout list, named saved plans, and built-in templates. */
public final class PlanBook {
    public static final int MAX_PLAN_NAME_LENGTH = 24;

    public static final class Template {
        public final String name;
        private final List<Workout.Item> items;

        Template(String name, List<Workout.Item> items) {
            this.name = name;
            this.items = Collections.unmodifiableList(copyList(items));
        }

        public String label() { return "模板 · " + name; }
        public List<Workout.Item> items() { return copyList(items); }
    }

    public static final List<Template> TEMPLATES = Collections.unmodifiableList(Arrays.asList(
            new Template("全身基础", Arrays.asList(
                    new Workout.Item("平板支撑", 45, 3, 20, 60),
                    new Workout.Item("深蹲", 60, 3, 30, 60),
                    new Workout.Item("臀桥", 45, 3, 20, 0))),
            new Template("核心训练", Arrays.asList(
                    new Workout.Item("平板支撑", 30, 3, 20, 45),
                    new Workout.Item("侧平板支撑", 30, 3, 20, 45),
                    new Workout.Item("卷腹", 30, 3, 20, 0))),
            new Template("下肢训练", Arrays.asList(
                    new Workout.Item("深蹲", 45, 3, 30, 60),
                    new Workout.Item("弓步蹲", 45, 3, 30, 60),
                    new Workout.Item("臀桥", 45, 3, 20, 0)))
    ));

    public List<Workout.Item> current;
    public final Map<String, List<Workout.Item>> saved = new LinkedHashMap<>();
    public String activePlan;
    public String activeTemplate;

    private PlanBook() {}

    public static Template template(String name) {
        if (name == null) return null;
        for (Template t : TEMPLATES) {
            if (t.name.equals(name)) return t;
        }
        return null;
    }

    public static List<Workout.Item> defaultPlan() {
        return TEMPLATES.get(0).items();
    }

    public static Workout.Item copy(Workout.Item item) {
        Workout.Item c = new Workout.Item(item.name, item.seconds, item.sets, item.smallRest, item.bigRest);
        c.rest = item.rest;
        c.big = item.big;
        c.manual = item.manual;
        c.repetitions = item.repetitions;
        return c;
    }

    public static List<Workout.Item> copyList(List<Workout.Item> list) {
        List<Workout.Item> out = new ArrayList<>();
        if (list != null) {
            for (Workout.Item item : list) out.add(copy(item));
        }
        return out;
    }

    public static boolean hasExercise(List<Workout.Item> list) {
        if (list == null) return false;
        for (Workout.Item item : list) {
            if (!item.rest && item.sets > 0) return true;
        }
        return false;
    }

    public static boolean sameItems(List<Workout.Item> a, List<Workout.Item> b) {
        if (a == b) return true;
        if (a == null || b == null || a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            Workout.Item x = a.get(i), y = b.get(i);
            if (!Objects.equals(x.name, y.name)
                    || x.seconds != y.seconds
                    || x.sets != y.sets
                    || x.smallRest != y.smallRest
                    || x.bigRest != y.bigRest
                    || x.rest != y.rest
                    || x.big != y.big
                    || x.manual != y.manual
                    || x.repetitions != y.repetitions) {
                return false;
            }
        }
        return true;
    }

    public static PlanBook open(
            List<Workout.Item> storedCurrent,
            Map<String, List<Workout.Item>> storedSaved,
            boolean activePlanKnown,
            String storedActivePlan,
            String storedActiveTemplate) {
        PlanBook book = new PlanBook();
        if (storedSaved != null) {
            for (Map.Entry<String, List<Workout.Item>> entry : storedSaved.entrySet()) {
                book.saved.put(entry.getKey(), copyList(entry.getValue()));
            }
        }
        if (storedCurrent == null) {
            book.current = defaultPlan();
            book.activePlan = null;
            book.activeTemplate = TEMPLATES.get(0).name;
            return book;
        }
        book.current = copyList(storedCurrent);
        if (activePlanKnown) {
            if (storedActivePlan != null && !storedActivePlan.isEmpty() && book.saved.containsKey(storedActivePlan)) {
                book.activePlan = storedActivePlan;
                book.activeTemplate = null;
            } else {
                book.activePlan = null;
                book.activeTemplate = template(storedActiveTemplate) != null ? storedActiveTemplate : null;
            }
            return book;
        }
        // Legacy migration from <=1.7.0 where active_plan was not yet stored.
        String matchedSaved = null;
        int matchCount = 0;
        for (Map.Entry<String, List<Workout.Item>> entry : book.saved.entrySet()) {
            if (sameItems(entry.getValue(), book.current)) {
                matchedSaved = entry.getKey();
                matchCount++;
            }
        }
        if (matchCount == 1) {
            book.activePlan = matchedSaved;
            book.activeTemplate = null;
            return book;
        }
        book.activePlan = null;
        for (Template t : TEMPLATES) {
            if (sameItems(t.items, book.current)) {
                book.activeTemplate = t.name;
                return book;
            }
        }
        book.activeTemplate = null;
        return book;
    }

    public boolean updateCurrent(List<Workout.Item> next) {
        current = copyList(next);
        return syncActive();
    }

    public boolean syncActive() {
        if (activePlan != null && saved.containsKey(activePlan) && hasExercise(current)) {
            saved.put(activePlan, copyList(current));
            return true;
        }
        return false;
    }

    public boolean activeOutOfSync() {
        return activePlan != null
                && saved.containsKey(activePlan)
                && !sameItems(current, saved.get(activePlan));
    }

    public boolean hasUnsavedChanges() {
        if (!hasExercise(current)) return false;
        if (activePlan != null && saved.containsKey(activePlan)) return false;
        for (Template t : TEMPLATES) {
            if (sameItems(t.items, current)) return false;
        }
        for (List<Workout.Item> plan : saved.values()) {
            if (sameItems(plan, current)) return false;
        }
        return true;
    }

    public String suggestedSaveName() {
        String base = activeTemplate != null && !activeTemplate.isEmpty() ? activeTemplate : "自定义方案";
        if (base.length() > MAX_PLAN_NAME_LENGTH) {
            base = base.substring(0, MAX_PLAN_NAME_LENGTH);
        }
        if (!saved.containsKey(base)) return base;
        for (int n = 2; ; n++) {
            String suffix = " " + n;
            int maxBase = Math.max(1, MAX_PLAN_NAME_LENGTH - suffix.length());
            String prefix = base.length() > maxBase ? base.substring(0, maxBase) : base;
            String candidate = prefix + suffix;
            if (!saved.containsKey(candidate)) return candidate;
        }
    }

    public void saveAs(String name, List<Workout.Item> list) {
        current = copyList(list);
        saved.put(name, copyList(current));
        activePlan = name;
        activeTemplate = null;
    }

    public List<Workout.Item> switchToSaved(String targetName) {
        if (!saved.containsKey(targetName)) {
            throw new IllegalArgumentException("Missing saved plan: " + targetName);
        }
        syncActive();
        current = copyList(saved.get(targetName));
        activePlan = targetName;
        activeTemplate = null;
        return copyList(current);
    }

    public List<Workout.Item> switchToTemplate(String templateName) {
        Template t = template(templateName);
        if (t == null) {
            throw new IllegalArgumentException("Missing template: " + templateName);
        }
        syncActive();
        current = t.items();
        activePlan = null;
        activeTemplate = t.name;
        return copyList(current);
    }

    public void deleteSaved(String name) {
        saved.remove(name);
        if (name != null && name.equals(activePlan)) {
            activePlan = null;
            activeTemplate = null;
        }
    }
}
