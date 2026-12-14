package io.github.abdurazaaqmohammed.ui.viewer.annot;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Draws the annotations of one page over the rendered page bitmap and turns touches into
 * operations. It draws in image pixels: the page bitmap is drawn with the same matrix, so a
 * stroke lands exactly under the finger at any zoom.
 */
public class PdfAnnotOverlay {

    public interface Host {
        void onTextRequested(int slot, RectF rectPt, float sizePt);
        void onOverlayChanged();
    }

    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint whitePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint outlinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Map<Object, Path> pathCache = new HashMap<>();
    private final RectF rect = new RectF();
    private final float[] mapped = new float[2];

    private PdfAnnotModel model;
    private int slot = -1;
    private float pageWidthPt = 1f;
    private float pageHeightPt = 1f;
    private float bitmapWidth = 1f;
    private float bitmapHeight = 1f;

    private int tool = PdfAnnotModel.TOOL_NONE;
    private int color = 0xFF1B5FE0;
    private float widthPt = 1.6f;
    private Host host;

    private final List<float[]> currentStrokes = new ArrayList<>();
    private float[] currentPoints;
    private int currentCount;
    private RectF currentRect;
    private float downX, downY;

    public PdfAnnotOverlay() {
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);
        textPaint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        whitePaint.setStyle(Paint.Style.FILL);
        whitePaint.setColor(Color.WHITE);
        outlinePaint.setStyle(Paint.Style.STROKE);
        outlinePaint.setColor(0xFF1B5FE0);
        outlinePaint.setStrokeWidth(1.4f);
        outlinePaint.setPathEffect(new DashPathEffect(new float[]{6f, 5f}, 0f));
    }

    public void setHost(Host host) { this.host = host; }

    public void bind(PdfAnnotModel model, int slot, float pageWidthPt, float pageHeightPt,
                     float bitmapWidth, float bitmapHeight) {
        this.model = model;
        this.slot = slot;
        this.pageWidthPt = pageWidthPt <= 0 ? 1f : pageWidthPt;
        this.pageHeightPt = pageHeightPt <= 0 ? 1f : pageHeightPt;
        this.bitmapWidth = bitmapWidth <= 0 ? 1f : bitmapWidth;
        this.bitmapHeight = bitmapHeight <= 0 ? 1f : bitmapHeight;
        pathCache.clear();
    }

    public int getSlot() { return slot; }

    public void setTool(int tool) {
        this.tool = tool;
        cancelCurrent();
    }

    public int getTool() { return tool; }

    public void setColor(int color) { this.color = color; }

    public void setWidthPt(float widthPt) { this.widthPt = Math.max(0.4f, widthPt); }

    public boolean isToolActive() { return tool != PdfAnnotModel.TOOL_NONE; }

    private float scaleX() { return bitmapWidth / pageWidthPt; }

    private float scaleY() { return bitmapHeight / pageHeightPt; }

    private void cancelCurrent() {
        currentPoints = null;
        currentCount = 0;
        currentRect = null;
    }

    public void draw(Canvas canvas) {
        PdfAnnotModel.Slot s = model == null ? null : model.slot(slot);
        if (s == null) return;
        float sx = scaleX();
        float sy = scaleY();

        for (PdfAnnotModel.Op op : s.ops) {
            if (op instanceof PdfAnnotModel.PenOp) {
                PdfAnnotModel.PenOp pen = (PdfAnnotModel.PenOp) op;
                Path p = pathCache.get(op);
                if (p == null) {
                    p = buildPath(pen.pts, pen.pts.length, sx, sy);
                    pathCache.put(op, p);
                }
                strokePaint.setColor(pen.color);
                strokePaint.setStrokeWidth(Math.max(1f, pen.widthPt * sx));
                canvas.drawPath(p, strokePaint);
            } else if (op instanceof PdfAnnotModel.WhiteoutOp) {
                RectF r = ((PdfAnnotModel.WhiteoutOp) op).rect;
                rect.set(r.left * sx, r.top * sy, r.right * sx, r.bottom * sy);
                canvas.drawRect(rect, whitePaint);
                canvas.drawRect(rect, outlinePaint);
            } else if (op instanceof PdfAnnotModel.TextOp) {
                PdfAnnotModel.TextOp t = (PdfAnnotModel.TextOp) op;
                textPaint.setColor(t.color);
                textPaint.setTextSize(Math.max(1f, t.sizePt * sx));
                textPaint.setTextAlign(Paint.Align.RIGHT);
                float x = (t.rect.right - 1f) * sx;
                float lineHeight = t.sizePt * 1.32f * sy;
                float y = t.rect.top * sy + t.sizePt * sy;
                String[] lines = t.text.split("\n");
                for (String line : lines) {
                    canvas.drawText(line, x, y, textPaint);
                    y += lineHeight;
                }
            }
        }

        if (currentPoints != null && currentCount >= 4 && tool == PdfAnnotModel.TOOL_PEN) {
            Path p = buildPath(currentPoints, currentCount, sx, sy);
            strokePaint.setColor(color);
            strokePaint.setStrokeWidth(Math.max(1f, widthPt * sx));
            canvas.drawPath(p, strokePaint);
        }
        if (currentRect != null && tool == PdfAnnotModel.TOOL_WHITEOUT) {
            rect.set(currentRect.left * sx, currentRect.top * sy, currentRect.right * sx, currentRect.bottom * sy);
            canvas.drawRect(rect, whitePaint);
            canvas.drawRect(rect, outlinePaint);
        }
    }

    private Path buildPath(float[] pts, int count, float sx, float sy) {
        path.reset();
        if (count < 4) return path;
        float px = pts[0] * sx;
        float py = pts[1] * sy;
        path.moveTo(px, py);
        for (int i = 2; i + 1 < count; i += 2) {
            float cx = pts[i] * sx;
            float cy = pts[i + 1] * sy;
            // Quadratic midpoint smoothing keeps the line smooth without overshooting.
            float mx = (px + cx) / 2f;
            float my = (py + cy) / 2f;
            path.quadTo(px, py, mx, my);
            px = cx;
            py = cy;
        }
        path.lineTo(px, py);
        return path;
    }

    /** @return true when the event was used by a tool. */
    public boolean onTouch(MotionEvent event, Matrix imageMatrix) {
        if (tool == PdfAnnotModel.TOOL_NONE || model == null) return false;
        if (event.getPointerCount() != 1) {
            cancelCurrent();
            return false;
        }
        float[] pt = toPage(event.getX(), event.getY(), imageMatrix);
        if (pt == null) return false;

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = pt[0];
                downY = pt[1];
                if (tool == PdfAnnotModel.TOOL_PEN) {
                    currentPoints = new float[2048];
                    currentCount = 0;
                    addPoint(pt[0], pt[1]);
                } else if (tool == PdfAnnotModel.TOOL_WHITEOUT) {
                    currentRect = new RectF(pt[0], pt[1], pt[0], pt[1]);
                } else if (tool == PdfAnnotModel.TOOL_ERASER) {
                    eraseAt(pt[0], pt[1]);
                }
                return true;

            case MotionEvent.ACTION_MOVE:
                if (tool == PdfAnnotModel.TOOL_PEN && currentPoints != null) {
                    for (int h = 0; h < event.getHistorySize(); h++) {
                        float[] hp = toPage(event.getHistoricalX(0, h), event.getHistoricalY(0, h), imageMatrix);
                        if (hp != null) addPoint(hp[0], hp[1]);
                    }
                    addPoint(pt[0], pt[1]);
                } else if (tool == PdfAnnotModel.TOOL_WHITEOUT && currentRect != null) {
                    currentRect.set(Math.min(downX, pt[0]), Math.min(downY, pt[1]),
                            Math.max(downX, pt[0]), Math.max(downY, pt[1]));
                } else if (tool == PdfAnnotModel.TOOL_ERASER) {
                    eraseAt(pt[0], pt[1]);
                }
                return true;

            case MotionEvent.ACTION_UP:
                if (tool == PdfAnnotModel.TOOL_PEN && currentPoints != null && currentCount >= 4) {
                    float[] pts = new float[currentCount];
                    System.arraycopy(currentPoints, 0, pts, 0, currentCount);
                    model.addOp(new PdfAnnotModel.PenOp(slot, pts, color, widthPt));
                    if (host != null) host.onOverlayChanged();
                } else if (tool == PdfAnnotModel.TOOL_WHITEOUT && currentRect != null) {
                    RectF r = new RectF(currentRect);
                    if (r.width() > 4f && r.height() > 4f) {
                        model.addOp(new PdfAnnotModel.WhiteoutOp(slot, r));
                        if (host != null) host.onOverlayChanged();
                    }
                } else if (tool == PdfAnnotModel.TOOL_TEXT) {
                    float size = 12f;
                    RectF r = new RectF(Math.max(0f, pt[0] - 120f), pt[1], Math.min(pageWidthPt, pt[0] + 120f), pt[1] + size * 3f);
                    if (host != null) host.onTextRequested(slot, r, size);
                }
                cancelCurrent();
                return true;

            case MotionEvent.ACTION_CANCEL:
                cancelCurrent();
                return true;
        }
        return false;
    }

    private void addPoint(float x, float y) {
        if (currentPoints == null) return;
        if (currentCount + 2 > currentPoints.length) {
            float[] bigger = new float[currentPoints.length * 2];
            System.arraycopy(currentPoints, 0, bigger, 0, currentCount);
            currentPoints = bigger;
        }
        if (currentCount >= 2) {
            float dx = x - currentPoints[currentCount - 2];
            float dy = y - currentPoints[currentCount - 1];
            if (dx * dx + dy * dy < 0.35f) return;
        }
        currentPoints[currentCount++] = x;
        currentPoints[currentCount++] = y;
    }

    private void eraseAt(float x, float y) {
        PdfAnnotModel.Slot s = model == null ? null : model.slot(slot);
        if (s == null) return;
        float tolerance = Math.max(4f, widthPt * 1.8f);
        List<PdfAnnotModel.Op> hits = new ArrayList<>();
        for (PdfAnnotModel.Op op : s.ops) {
            if (op instanceof PdfAnnotModel.PenOp) {
                PdfAnnotModel.PenOp pen = (PdfAnnotModel.PenOp) op;
                if (distanceToPolyline(x, y, pen.pts) <= tolerance + pen.widthPt) hits.add(op);
            } else if (op instanceof PdfAnnotModel.WhiteoutOp) {
                if (((PdfAnnotModel.WhiteoutOp) op).rect.contains(x, y)) hits.add(op);
            } else if (op instanceof PdfAnnotModel.TextOp) {
                if (((PdfAnnotModel.TextOp) op).rect.contains(x, y)) hits.add(op);
            }
        }
        if (!hits.isEmpty()) {
            model.removeOps(slot, hits);
            pathCache.clear();
            if (host != null) host.onOverlayChanged();
        }
    }

    private float distanceToPolyline(float x, float y, float[] pts) {
        float best = Float.MAX_VALUE;
        for (int i = 0; i + 3 < pts.length; i += 2) {
            best = Math.min(best, distanceToSegment(x, y, pts[i], pts[i + 1], pts[i + 2], pts[i + 3]));
            if (best < 1f) return best;
        }
        return best;
    }

    private float distanceToSegment(float x, float y, float x1, float y1, float x2, float y2) {
        float dx = x2 - x1;
        float dy = y2 - y1;
        float len = dx * dx + dy * dy;
        float t = len <= 0f ? 0f : ((x - x1) * dx + (y - y1) * dy) / len;
        t = Math.max(0f, Math.min(1f, t));
        float px = x1 + t * dx;
        float py = y1 + t * dy;
        float ex = x - px;
        float ey = y - py;
        return (float) Math.sqrt(ex * ex + ey * ey);
    }

    private float[] toPage(float viewX, float viewY, Matrix imageMatrix) {
        if (imageMatrix == null) return null;
        Matrix inverse = new Matrix();
        if (!imageMatrix.invert(inverse)) return null;
        mapped[0] = viewX;
        mapped[1] = viewY;
        inverse.mapPoints(mapped);
        float sx = scaleX();
        float sy = scaleY();
        if (sx <= 0f || sy <= 0f) return null;
        return new float[]{mapped[0] / sx, mapped[1] / sy};
    }
}
