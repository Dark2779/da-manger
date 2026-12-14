package io.github.abdurazaaqmohammed.ui.viewer.annot;

import android.graphics.RectF;

import java.util.ArrayList;
import java.util.List;

/**
 * Annotation model for one open PDF.
 *
 * Coordinates are PDF points with the origin at the top-left of the rendered page, so a stroke
 * stays on the same spot of the paper no matter the zoom, the scroll or the page change.
 *
 * The document is a list of slots. A slot is either a page of the source file (sourcePage >= 0)
 * or a blank page the user inserted (sourcePage == -1). Slots are what the editor shows and what
 * the saver writes, in order.
 */
public class PdfAnnotModel {

    public static final int TOOL_NONE = -1;
    public static final int TOOL_PEN = 0;
    public static final int TOOL_ERASER = 1;
    public static final int TOOL_WHITEOUT = 2;
    public static final int TOOL_TEXT = 3;

    private static final int UNDO_LIMIT = 100;

    public abstract static class Op {
        public final int page;
        Op(int page) { this.page = page; }
    }

    public static class PenOp extends Op {
        public final float[] pts;
        public final int color;
        public final float widthPt;
        public PenOp(int page, float[] pts, int color, float widthPt) {
            super(page);
            this.pts = pts;
            this.color = color;
            this.widthPt = widthPt;
        }
    }

    public static class WhiteoutOp extends Op {
        public final RectF rect;
        public WhiteoutOp(int page, RectF rect) { super(page); this.rect = new RectF(rect); }
    }

    public static class TextOp extends Op {
        public final RectF rect;
        public final String text;
        public final float sizePt;
        public final int color;
        public TextOp(int page, RectF rect, String text, float sizePt, int color) {
            super(page);
            this.rect = new RectF(rect);
            this.text = text;
            this.sizePt = sizePt;
            this.color = color;
        }
    }

    public static class Slot {
        public final int sourcePage;
        public final float widthPt;
        public final float heightPt;
        public final List<Op> ops = new ArrayList<>();
        public Slot(int sourcePage, float widthPt, float heightPt) {
            this.sourcePage = sourcePage;
            this.widthPt = widthPt;
            this.heightPt = heightPt;
        }
    }

    public interface Action {
        void undo();
        void redo();
    }

    private final List<Slot> slots = new ArrayList<>();
    private final List<Action> undoStack = new ArrayList<>();
    private final List<Action> redoStack = new ArrayList<>();
    private boolean dirty = false;

    public void addSlot(Slot slot) { slots.add(slot); }

    public int size() { return slots.size(); }

    public Slot slot(int index) {
        return (index >= 0 && index < slots.size()) ? slots.get(index) : null;
    }

    public boolean isDirty() { return dirty; }

    public void clearDirty() { dirty = false; }

    private void push(Action action) {
        undoStack.add(action);
        if (undoStack.size() > UNDO_LIMIT) undoStack.remove(0);
        redoStack.clear();
        dirty = true;
    }

    public boolean canUndo() { return !undoStack.isEmpty(); }

    public boolean canRedo() { return !redoStack.isEmpty(); }

    public void undo() {
        if (undoStack.isEmpty()) return;
        Action action = undoStack.remove(undoStack.size() - 1);
        action.undo();
        redoStack.add(action);
        dirty = true;
    }

    public void redo() {
        if (redoStack.isEmpty()) return;
        Action action = redoStack.remove(redoStack.size() - 1);
        action.redo();
        undoStack.add(action);
        dirty = true;
    }

    public void addOp(final Op op) {
        final Slot slot = slot(op.page);
        if (slot == null) return;
        slot.ops.add(op);
        push(new Action() {
            @Override public void undo() { slot.ops.remove(op); }
            @Override public void redo() { slot.ops.add(op); }
        });
    }

    /** Removes the given operations of one page in one undoable step. */
    public void removeOps(final int page, final List<Op> removed) {
        final Slot slot = slot(page);
        if (slot == null || removed.isEmpty()) return;
        final List<Integer> indices = new ArrayList<>();
        for (Op op : removed) {
            int index = slot.ops.indexOf(op);
            if (index >= 0) indices.add(index);
        }
        if (indices.isEmpty()) return;
        indices.sort((a, b) -> Integer.compare(b, a));
        final List<Op> takenDescending = new ArrayList<>();
        for (int index : indices) takenDescending.add(slot.ops.remove(index));
        final List<Integer> ascending = new ArrayList<>(indices);
        ascending.sort((a, b) -> Integer.compare(a, b));
        push(new Action() {
            @Override public void undo() {
                int n = takenDescending.size();
                for (int k = 0; k < n; k++) {
                    int index = Math.min(ascending.get(k), slot.ops.size());
                    slot.ops.add(index, takenDescending.get(n - 1 - k));
                }
            }
            @Override public void redo() {
                for (Op op : takenDescending) slot.ops.remove(op);
            }
        });
    }

    public void clearPage(final int page) {
        final Slot slot = slot(page);
        if (slot == null || slot.ops.isEmpty()) return;
        final List<Op> removed = new ArrayList<>(slot.ops);
        slot.ops.clear();
        push(new Action() {
            @Override public void undo() { slot.ops.addAll(removed); }
            @Override public void redo() { slot.ops.clear(); }
        });
    }

    /** Inserts a blank page after the given slot index (or at the end when index < 0). */
    public int insertBlankPage(final int afterIndex, float widthPt, float heightPt) {
        final Slot blank = new Slot(-1, widthPt, heightPt);
        final int at = (afterIndex < 0) ? slots.size() : Math.min(afterIndex + 1, slots.size());
        slots.add(at, blank);
        push(new Action() {
            @Override public void undo() { slots.remove(blank); }
            @Override public void redo() { slots.add(Math.min(at, slots.size()), blank); }
        });
        return at;
    }
}
