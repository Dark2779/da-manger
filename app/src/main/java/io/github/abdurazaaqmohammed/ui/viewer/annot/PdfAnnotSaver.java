package io.github.abdurazaaqmohammed.ui.viewer.annot;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Build;

import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.PDPage;
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream;
import com.tom_roush.pdfbox.pdmodel.PDPageTree;
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle;
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory;
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject;

import java.io.File;

/**
 * Writes the annotated document to a new file with PDFBox.
 *
 * Existing pages keep their content and their text stays vector: the annotations are appended as a
 * new content stream on top of the page. Inserted pages are real pages. Typed text is shaped by
 * Android's own text engine and, on Android 8 and newer, written as filled glyph outlines, which is
 * what makes Arabic come out shaped and in the right order. On older releases the same shaped text
 * is written as a small lossless image instead.
 */
public final class PdfAnnotSaver {

    private PdfAnnotSaver() {
    }

    public static void save(File source, PdfAnnotModel model, File target) throws Exception {
        PDDocument doc = PDDocument.load(source);
        try {
            PDPageTree pages = doc.getPages();

            // 1. Insert the blank pages first so that slot i is page i afterwards.
            for (int i = 0; i < model.size(); i++) {
                PdfAnnotModel.Slot slot = model.slot(i);
                if (slot == null || slot.sourcePage >= 0) continue;
                PDPage blank = new PDPage(new PDRectangle(slot.widthPt, slot.heightPt));
                if (i >= pages.getCount()) {
                    pages.add(blank);
                } else {
                    pages.insertBefore(blank, pages.get(i));
                }
            }

            // 2. Append the annotations of every page that has any.
            for (int i = 0; i < model.size() && i < pages.getCount(); i++) {
                PdfAnnotModel.Slot slot = model.slot(i);
                if (slot == null || slot.ops.isEmpty()) continue;
                drawSlot(doc, pages.get(i), slot);
            }

            doc.save(target);
        } finally {
            try {
                doc.close();
            } catch (Exception ignored) {
            }
        }
    }

    private static void drawSlot(PDDocument doc, PDPage page, PdfAnnotModel.Slot slot) throws Exception {
        PDRectangle box = page.getMediaBox();
        float height = box.getHeight();
        try (PDPageContentStream cs = new PDPageContentStream(doc, page,
                PDPageContentStream.AppendMode.APPEND, true, true)) {
            for (PdfAnnotModel.Op op : slot.ops) {
                if (op instanceof PdfAnnotModel.PenOp) {
                    drawPen(cs, (PdfAnnotModel.PenOp) op, height);
                } else if (op instanceof PdfAnnotModel.WhiteoutOp) {
                    drawWhiteout(cs, (PdfAnnotModel.WhiteoutOp) op, height);
                } else if (op instanceof PdfAnnotModel.TextOp) {
                    drawText(doc, cs, (PdfAnnotModel.TextOp) op, height);
                }
            }
        }
    }

    private static void drawPen(PDPageContentStream cs, PdfAnnotModel.PenOp pen, float height) throws Exception {
        float[] pts = pen.pts;
        if (pts.length < 4) return;
        int rgb = pen.color;
        cs.setStrokingColor(Color.red(rgb), Color.green(rgb), Color.blue(rgb));
        cs.setLineWidth(Math.max(0.2f, pen.widthPt));
        cs.setLineCapStyle(1);
        cs.setLineJoinStyle(1);
        cs.moveTo(pts[0], height - pts[1]);
        for (int i = 2; i + 1 < pts.length; i += 2) {
            cs.lineTo(pts[i], height - pts[i + 1]);
        }
        cs.stroke();
    }

    private static void drawWhiteout(PDPageContentStream cs, PdfAnnotModel.WhiteoutOp op, float height) throws Exception {
        RectF r = op.rect;
        float w = r.width();
        float h = r.height();
        if (w <= 0f || h <= 0f) return;
        cs.setNonStrokingColor(255, 255, 255);
        cs.addRect(r.left, height - r.top - h, w, h);
        cs.fill();
    }

    private static void drawText(PDDocument doc, PDPageContentStream cs, PdfAnnotModel.TextOp op, float height) throws Exception {
        if (op.text == null || op.text.trim().isEmpty()) return;
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        paint.setTextSize(Math.max(1f, op.sizePt));
        paint.setTextAlign(Paint.Align.RIGHT);

        int rgb = op.color;
        cs.setNonStrokingColor(Color.red(rgb), Color.green(rgb), Color.blue(rgb));

        float lineHeight = op.sizePt * 1.32f;
        float baseline = op.rect.top + op.sizePt;
        float x = op.rect.right - 1f;
        String[] lines = op.text.split("\n");
        boolean outlines = Build.VERSION.SDK_INT >= 26;
        for (String line : lines) {
            if (!line.isEmpty()) {
                if (outlines) {
                    Path path = new Path();
                    paint.getTextPath(line, 0, line.length(), x, baseline, path);
                    appendPath(cs, path, height);
                    cs.fill();
                } else {
                    drawTextAsImage(doc, cs, paint, line, op, baseline, height);
                }
            }
            baseline += lineHeight;
        }
    }

    /** Old releases cannot expose the glyph outline, so the shaped line is drawn as an image. */
    private static void drawTextAsImage(PDDocument doc, PDPageContentStream cs, Paint paint, String line,
                                        PdfAnnotModel.TextOp op, float baseline, float height) throws Exception {
        float widthPt = Math.max(1f, paint.measureText(line));
        float boxHeightPt = op.sizePt * 1.5f;
        float scale = 4f;
        int w = Math.max(1, (int) (widthPt * scale));
        int h = Math.max(1, (int) (boxHeightPt * scale));
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        Paint draw = new Paint(paint);
        draw.setTextSize(op.sizePt * scale);
        draw.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(line, 0f, (baseline - (baseline - op.sizePt)) * 0f + op.sizePt * scale, draw);
        PDImageXObject image = LosslessFactory.createFromImage(doc, bmp);
        cs.drawImage(image, op.rect.right - widthPt, height - baseline - boxHeightPt * 0.2f, widthPt, boxHeightPt);
        bmp.recycle();
    }

    private static void appendPath(PDPageContentStream cs, Path path, float height) throws Exception {
        float[] data = path.approximate(0.12f);
        int i = 0;
        boolean started = false;
        while (i < data.length) {
            int verb = (int) data[i++];
            switch (verb) {
                case 0: // move
                    if (i + 1 < data.length) {
                        cs.moveTo(data[i], height - data[i + 1]);
                        i += 2;
                        started = true;
                    }
                    break;
                case 1: // line
                    if (i + 1 < data.length && started) {
                        cs.lineTo(data[i], height - data[i + 1]);
                    }
                    i += 2;
                    break;
                case 2: // quad
                    if (i + 3 < data.length && started) {
                        cs.curveTo(data[i], height - data[i + 1], data[i + 2], height - data[i + 3],
                                data[i + 2], height - data[i + 3]);
                    }
                    i += 4;
                    break;
                case 4: // cubic
                    if (i + 5 < data.length && started) {
                        cs.curveTo(data[i], height - data[i + 1], data[i + 2], height - data[i + 3],
                                data[i + 4], height - data[i + 5]);
                    }
                    i += 6;
                    break;
                case 5: // close
                    if (started) cs.closePath();
                    break;
                default:
                    // Unknown verb: stop rather than write garbage into the page.
                    return;
            }
        }
    }

    /** Suggested output file next to the source, never overwriting anything. */
    public static File suggestedTarget(File source) {
        String name = source.getName();
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : ".pdf";
        File dir = source.getParentFile();
        for (int i = 1; i < 500; i++) {
            String candidate = i == 1 ? base + " (معدّل)" + ext : base + " (معدّل " + i + ")" + ext;
            File f = new File(dir, candidate);
            if (!f.exists()) return f;
        }
        return new File(dir, base + " (معدّل " + System.currentTimeMillis() + ")" + ext);
    }
}
