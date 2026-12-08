package net.evadeclient.gui.menu;

import com.google.gson.JsonElement;
import net.evadeclient.EvadeClient;
import net.evadeclient.module.Module;
import net.evadeclient.setting.Setting;
import net.evadeclient.setting.StatusSetting;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Undo and redo for everything changed in the Evade menu (Ctrl+Z, Ctrl+Y / Ctrl+Shift+Z): switching a mod on or
 * off and every setting, however it was changed (switch, slider, dropdown, colour, reset, a pasted code).
 *
 * <p>It works by comparison rather than by hooking every control: after each input (and a few times a second, for
 * changes that land later) it compares mods and settings with what they were, and records what differs as one
 * step. Quick repeats on the same things (a slider drag, held arrow keys) merge into one step. Switching profile or
 * loading a config is not a step: the history starts again from there. Kept for the game session, 100 steps.
 */
public final class MenuHistory {
    private static final int LIMIT = 100;
    private static final long MERGE_MS = 800;

    /** One change: a setting's saved value before and after, or (setting null) a mod switched on or off. */
    private record Change(Module mod, Setting<?> setting, JsonElement before, JsonElement after, boolean wasOn) {}

    private record Step(List<Change> changes, long at) {
        String label() {
            Change c = changes.get(0);
            String what = c.setting == null ? c.mod.getName() + (c.wasOn ? " off" : " on")
                    : c.mod.getName() + " › " + c.setting.getName();
            return changes.size() == 1 ? what : what + " and " + (changes.size() - 1) + " more";
        }
        boolean sameThings(Step o) {
            if (o.changes.size() != changes.size()) return false;
            for (int i = 0; i < changes.size(); i++) {
                Change a = changes.get(i), b = o.changes.get(i);
                if (a.mod != b.mod || a.setting != b.setting || a.setting == null) return false;
            }
            return true;
        }
    }

    private static final Deque<Step> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private static final Map<Setting<?>, JsonElement> seen = new HashMap<>();
    private static final Map<Module, Boolean> seenOn = new HashMap<>();
    private static String seenProfile;
    private static long lastCheck;

    private MenuHistory() {}

    public static boolean canUndo() { return !undo.isEmpty(); }
    public static boolean canRedo() { return !redo.isEmpty(); }
    public static int size() { return undo.size(); }

    /** Test hook: forget every step and take things as they are now. */
    public static void clearForTest() { undo.clear(); redo.clear(); rebase(); }

    /** Test hook: the newest step's label, or null. */
    public static String topForTest() { return undo.isEmpty() ? null : undo.peekFirst().label(); }

    /** Forget the baseline (the menu opened): the next check takes things as they are now without a step. */
    public static void rebase() {
        seen.clear();
        seenOn.clear();
        seenProfile = profile();
        for (Module m : EvadeClient.modules.all()) {
            seenOn.put(m, m.isEnabled());
            for (Setting<?> s : m.getSettings()) if (tracked(s)) seen.put(s, s.toJson());
        }
    }

    /** Compare with the baseline a few times a second (cheap), for changes made outside an input event. */
    public static void tick() {
        long now = System.currentTimeMillis();
        if (now - lastCheck < 250) return;
        check();
    }

    /** Compare mods and settings with the baseline and record what changed as a step. */
    public static void check() {
        lastCheck = System.currentTimeMillis();
        if (seenOn.isEmpty()) { rebase(); return; }
        String p = profile();
        if (!Objects.equals(p, seenProfile)) { undo.clear(); redo.clear(); rebase(); return; }
        List<Change> changes = new ArrayList<>();
        for (Module m : EvadeClient.modules.all()) {
            Boolean was = seenOn.get(m);
            if (was != null && was != m.isEnabled()) changes.add(new Change(m, null, null, null, was));
            seenOn.put(m, m.isEnabled());
            for (Setting<?> s : m.getSettings()) {
                if (!tracked(s)) continue;
                JsonElement now = s.toJson(), before = seen.get(s);
                if (before != null && !before.equals(now)) changes.add(new Change(m, s, before, now, false));
                seen.put(s, now);
            }
        }
        // Too many at once is a profile import or a whole-config load, not something to step back through.
        if (changes.isEmpty() || changes.size() > 60) return;
        Step step = new Step(changes, lastCheck);
        Step top = undo.peekFirst();
        if (top != null && lastCheck - top.at < MERGE_MS && top.sameThings(step)) {
            // Merge: keep the first "before", take the newest "after".
            List<Change> merged = new ArrayList<>();
            for (int i = 0; i < changes.size(); i++)
                merged.add(new Change(top.changes.get(i).mod, top.changes.get(i).setting, top.changes.get(i).before, changes.get(i).after, false));
            undo.pollFirst();
            step = new Step(merged, lastCheck);
        }
        undo.addFirst(step);
        while (undo.size() > LIMIT) undo.pollLast();
        redo.clear();
    }

    /** Undo the last step; returns what it was ("Zoom › Max Zoom"), or null when there is nothing to undo. */
    public static String undo() { return move(undo, redo, true); }

    /** Redo the last undone step; returns what it was, or null. */
    public static String redo() { return move(redo, undo, false); }

    private static String move(Deque<Step> from, Deque<Step> to, boolean back) {
        check();
        Step s = from.pollFirst();
        if (s == null) return null;
        for (Change c : s.changes) {
            if (c.setting == null) c.mod.setEnabled(back ? c.wasOn : !c.wasOn);
            else c.setting.loadJson(back ? c.before : c.after);
        }
        EvadeClient.config.save();
        to.addFirst(new Step(s.changes, 0));
        rebaseQuietly();
        return s.label();
    }

    /** Take the current state as the baseline without touching the stacks. */
    private static void rebaseQuietly() {
        String p = seenProfile;
        rebase();
        seenProfile = p;
    }

    private static boolean tracked(Setting<?> s) { return !s.isHidden() && !(s instanceof StatusSetting); }

    private static String profile() { return EvadeClient.profiles != null ? EvadeClient.profiles.active() : ""; }
}
