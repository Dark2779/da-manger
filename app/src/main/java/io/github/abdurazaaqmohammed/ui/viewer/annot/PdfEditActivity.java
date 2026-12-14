package io.github.abdurazaaqmohammed.ui.viewer.annot;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.graphics.pdf.PdfRenderer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.util.LruCache;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.Toolbar;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import io.github.abdurazaaqmohammed.MPManager.R;
import io.github.abdurazaaqmohammed.ui.common.base.BaseActivity;
import io.github.abdurazaaqmohammed.ui.viewer.PdfViewerActivity;
import io.github.abdurazaaqmohammed.ui.viewer.PdfZoomImageView;

/**
 * PDF editor: pen, eraser, whiteout, Arabic text boxes, undo/redo and blank page insertion.
 * Nothing is written back to the original file: saving produces a new file next to it.
 */
public class PdfEditActivity extends BaseActivity implements PdfAnnotOverlay.Host {

    public static final String EXTRA_FILE_PATH = "edit_file_path";

    private static final int[] PALETTE = {
            0xFF111318, 0xFF1B5FE0, 0xFFD93025, 0xFF188038, 0xFFF9AB00, 0xFF8E24AA
    };

    private final PdfAnnotModel model = new PdfAnnotModel();
    private final Object rendererLock = new Object();
    private final ExecutorService renderExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService saveExecutor = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final LruCache<Integer, Bitmap> bitmapCache = new LruCache<>(4);

    private File pdfFile;
    private PdfRenderer renderer;
    private ParcelFileDescriptor pfd;
    private int renderWidth;

    private RecyclerView pager;
    private TextView pageInfo;
    private ProgressBar loading;
    private LinearLayout penOptions;
    private LinearLayout colorRow;
    private SeekBar widthSeek;
    private PageAdapter adapter;

    private int tool = PdfAnnotModel.TOOL_NONE;
    private int color = PALETTE[1];
    private float widthPt = 1.6f;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_pdf_edit);

        String path = getIntent().getStringExtra(EXTRA_FILE_PATH);
        if (path == null) {
            Toast.makeText(this, R.string.cannot_open_item, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        pdfFile = new File(path);
        if (!pdfFile.exists() || !pdfFile.canRead()) {
            Toast.makeText(this, R.string.cannot_open_item, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        try {
            pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY);
            renderer = new PdfRenderer(pfd);
        } catch (Exception e) {
            Toast.makeText(this, R.string.cannot_open_item, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        int screenW = getResources().getDisplayMetrics().widthPixels;
        if (screenW <= 0) screenW = 1080;
        renderWidth = Math.min((int) (screenW * 1.5f), 2048);

        buildSlots();
        initViews();
    }

    private void buildSlots() {
        int count = 0;
        synchronized (rendererLock) {
            count = renderer.getPageCount();
        }
        for (int i = 0; i < count; i++) {
            float w = 595f;
            float h = 842f;
            synchronized (rendererLock) {
                PdfRenderer.Page page = null;
                try {
                    page = renderer.openPage(i);
                    w = page.getWidth();
                    h = page.getHeight();
                } catch (Throwable ignored) {
                } finally {
                    if (page != null) {
                        try {
                            page.close();
                        } catch (Exception ignored) {
                        }
                    }
                }
            }
            model.addSlot(new PdfAnnotModel.Slot(i, w, h));
        }
    }

    private void initViews() {
        Toolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());
        ImageButton save = findViewById(R.id.btnSave);
        save.setOnClickListener(v -> confirmSave());
        pageInfo = findViewById(R.id.pageInfo);
        loading = findViewById(R.id.editLoading);
        penOptions = findViewById(R.id.penOptions);
        colorRow = findViewById(R.id.colorRow);
        widthSeek = findViewById(R.id.widthSeek);
        pager = findViewById(R.id.editPager);

        buildPalette();

        widthSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                widthPt = Math.max(0.6f, progress / 10f);
                applyToolToVisiblePages();
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { }
            @Override public void onStopTrackingTouch(SeekBar seekBar) { }
        });

        findViewById(R.id.btnPen).setOnClickListener(v -> selectTool(PdfAnnotModel.TOOL_PEN));
        findViewById(R.id.btnEraser).setOnClickListener(v -> selectTool(PdfAnnotModel.TOOL_ERASER));
        findViewById(R.id.btnWhiteout).setOnClickListener(v -> selectTool(PdfAnnotModel.TOOL_WHITEOUT));
        findViewById(R.id.btnText).setOnClickListener(v -> selectTool(PdfAnnotModel.TOOL_TEXT));
        findViewById(R.id.btnUndo).setOnClickListener(v -> {
            if (model.canUndo()) {
                model.undo();
                refreshCurrentPage();
            }
        });
        findViewById(R.id.btnRedo).setOnClickListener(v -> {
            if (model.canRedo()) {
                model.redo();
                refreshCurrentPage();
            }
        });
        findViewById(R.id.btnAddPage).setOnClickListener(v -> addBlankPage());
        findViewById(R.id.btnClearPage).setOnClickListener(v -> {
            model.clearPage(firstVisiblePage());
            refreshCurrentPage();
        });

        pager.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false));
        adapter = new PageAdapter();
        pager.setAdapter(adapter);
        pager.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                updatePageInfo();
                applyToolToVisiblePages();
            }
        });
        View jump = findViewById(R.id.btnJumpPage);
        if (jump != null) jump.setOnClickListener(v -> showJumpDialog());
        updatePageInfo();
    }

    private void buildPalette() {
        colorRow.removeAllViews();
        for (int i = 0; i < PALETTE.length; i++) {
            final int value = PALETTE[i];
            View dot = new View(this);
            GradientDrawable shape = new GradientDrawable();
            shape.setShape(GradientDrawable.OVAL);
            shape.setColor(value);
            dot.setBackground(shape);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(26), dp(26));
            lp.setMarginEnd(dp(8));
            dot.setLayoutParams(lp);
            dot.setAlpha(value == color ? 1f : 0.55f);
            dot.setOnClickListener(v -> {
                color = value;
                for (int k = 0; k < colorRow.getChildCount(); k++) {
                    colorRow.getChildAt(k).setAlpha(k == indexOf(value) ? 1f : 0.55f);
                }
                applyToolToVisiblePages();
            });
            colorRow.addView(dot);
        }
    }

    private int indexOf(int value) {
        for (int i = 0; i < PALETTE.length; i++) if (PALETTE[i] == value) return i;
        return 0;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }

    private void selectTool(int newTool) {
        tool = (tool == newTool) ? PdfAnnotModel.TOOL_NONE : newTool;
        penOptions.setVisibility(tool == PdfAnnotModel.TOOL_PEN ? View.VISIBLE : View.GONE);
        applyToolToVisiblePages();
    }

    private void applyToolToVisiblePages() {
        View child = pager.getChildAt(0);
        if (!(child instanceof androidx.recyclerview.widget.RecyclerView)) return;
        androidx.recyclerview.widget.RecyclerView rv = (androidx.recyclerview.widget.RecyclerView) child;
        for (int i = 0; i < rv.getChildCount(); i++) {
            PdfZoomImageView image = findPageView((ViewGroup) rv.getChildAt(i));
            if (image == null || !(image.getTag() instanceof PdfAnnotOverlay)) continue;
            PdfAnnotOverlay overlay = (PdfAnnotOverlay) image.getTag();
            overlay.setTool(tool);
            overlay.setColor(color);
            overlay.setWidthPt(widthPt);
        }
    }

    private PdfZoomImageView findPageView(ViewGroup group) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child instanceof PdfZoomImageView) return (PdfZoomImageView) child;
            if (child instanceof ViewGroup) {
                PdfZoomImageView found = findPageView((ViewGroup) child);
                if (found != null) return found;
            }
        }
        return null;
    }

    private int firstVisiblePage() {
        if (pager == null) return 0;
        RecyclerView.LayoutManager lm = pager.getLayoutManager();
        if (lm instanceof LinearLayoutManager) {
            int pos = ((LinearLayoutManager) lm).findFirstVisibleItemPosition();
            if (pos != RecyclerView.NO_POSITION) return pos;
        }
        return 0;
    }

    private void updatePageInfo() {
        int count = model.size();
        int current = Math.min(firstVisiblePage() + 1, Math.max(count, 1));
        pageInfo.setText(current + " / " + count);
    }

    private void showJumpDialog() {
        final int count = model.size();
        if (count <= 0) return;
        EditText input = new EditText(this);
        input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        input.setHint("1 - " + count);
        FrameLayout wrapper = new FrameLayout(this);
        int pad = dp(20);
        wrapper.setPadding(pad, 0, pad, 0);
        wrapper.addView(input);
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.da_pdf_jump)
                .setView(wrapper)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.done, (dialog, which) -> {
                    int target;
                    try {
                        target = Integer.parseInt(input.getText().toString().trim());
                    } catch (Exception ex) {
                        target = -1;
                    }
                    if (target < 1 || target > count) {
                        Toast.makeText(this, R.string.da_pdf_jump_invalid, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    jumpToPage(target - 1);
                })
                .show();
    }

    private void jumpToPage(int index) {
        if (pager == null || index < 0 || index >= model.size()) return;
        pager.scrollToPosition(index);
        updatePageInfo();
    }

    private void refreshCurrentPage() {
        adapter.notifyItemChanged(firstVisiblePage());
    }

    private void addBlankPage() {
        int current = firstVisiblePage();
        PdfAnnotModel.Slot slot = model.slot(current);
        float w = slot != null ? slot.widthPt : 595f;
        float h = slot != null ? slot.heightPt : 842f;
        int at = model.insertBlankPage(current, w, h);
        adapter.notifyDataSetChanged();
        pager.scrollToPosition(at);
        updatePageInfo();
        Toast.makeText(this, R.string.da_pdf_page_added, Toast.LENGTH_SHORT).show();
    }

    private void confirmSave() {
        final File target = PdfAnnotSaver.suggestedTarget(pdfFile);
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.da_pdf_save)
                .setMessage(getString(R.string.da_pdf_save_message, target.getName()))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, (dialog, which) -> doSave(target))
                .show();
    }

    private void doSave(File target) {
        loading.setVisibility(View.VISIBLE);
        Toast.makeText(this, R.string.da_pdf_saving, Toast.LENGTH_SHORT).show();
        saveExecutor.execute(() -> {
            String error = null;
            try {
                PdfAnnotSaver.save(pdfFile, model, target);
            } catch (Throwable t) {
                error = t.getMessage();
                if (error == null) error = t.getClass().getSimpleName();
                if (target.exists() && !target.delete()) {
                    // leave the partial file alone rather than pretend
                }
            }
            final String failure = error;
            handler.post(() -> {
                loading.setVisibility(View.GONE);
                if (failure != null) {
                    new MaterialAlertDialogBuilder(this)
                            .setTitle(R.string.da_pdf_save_failed)
                            .setMessage(failure)
                            .setPositiveButton(R.string.close, null)
                            .show();
                    return;
                }
                model.clearDirty();
                Toast.makeText(this, getString(R.string.da_pdf_saved, target.getName()), Toast.LENGTH_LONG).show();
                Intent intent = new Intent(this, PdfViewerActivity.class);
                intent.putExtra(PdfViewerActivity.EXTRA_FILE_PATH, target.getAbsolutePath());
                intent.putExtra(PdfViewerActivity.EXTRA_FILE_NAME, target.getName());
                startActivity(intent);
                finish();
            });
        });
    }

    @Override
    public void onTextRequested(int slot, RectF rectPt, float sizePt) {
        EditText input = new EditText(this);
        input.setHint(R.string.da_pdf_text_hint);
        input.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG_RTL);
        input.setGravity(Gravity.START);
        input.setMinLines(2);
        FrameLayout wrapper = new FrameLayout(this);
        int pad = dp(20);
        wrapper.setPadding(pad, dp(8), pad, 0);
        wrapper.addView(input);
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.da_pdf_text)
                .setView(wrapper)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, (dialog, which) -> {
                    String text = input.getText() == null ? "" : input.getText().toString().trim();
                    if (text.isEmpty()) return;
                    model.addOp(new PdfAnnotModel.TextOp(slot, rectPt, text, sizePt, color));
                    refreshCurrentPage();
                })
                .show();
    }

    @Override
    public void onOverlayChanged() {
        updatePageInfo();
    }

    private void cleanupRenderer() {
        synchronized (rendererLock) {
            if (renderer != null) {
                try {
                    renderer.close();
                } catch (Exception ignored) {
                }
                renderer = null;
            }
            if (pfd != null) {
                try {
                    pfd.close();
                } catch (Exception ignored) {
                }
                pfd = null;
            }
        }
    }

    @Override
    protected void onDestroy() {
        renderExecutor.shutdown();
        saveExecutor.shutdown();
        bitmapCache.evictAll();
        cleanupRenderer();
        super.onDestroy();
    }

    private class PageAdapter extends androidx.recyclerview.widget.RecyclerView.Adapter<PageAdapter.Holder> {

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_pdf_page, parent, false);
            return new Holder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            final int pos = position;
            PdfAnnotModel.Slot slot = model.slot(pos);
            if (slot == null) return;

            int bmpW = renderWidth;
            int bmpH = Math.max(1, (int) (slot.heightPt / Math.max(1f, slot.widthPt) * bmpW));

            int itemWidth = getResources().getDisplayMetrics().widthPixels;
            ViewGroup.LayoutParams itemLp = holder.itemView.getLayoutParams();
            if (itemLp != null && itemWidth > 0) {
                itemLp.height = Math.max(1, (int) (slot.heightPt / Math.max(1f, slot.widthPt) * itemWidth));
                holder.itemView.setLayoutParams(itemLp);
            }

            holder.overlay.bind(model, pos, slot.widthPt, slot.heightPt, bmpW, bmpH);
            holder.overlay.setTool(tool);
            holder.overlay.setColor(color);
            holder.overlay.setWidthPt(widthPt);
            holder.pageImageView.setTag(holder.overlay);

            Bitmap cached = bitmapCache.get(pos);
            if (cached != null && !cached.isRecycled()) {
                holder.loading.setVisibility(View.GONE);
                holder.pageImageView.setImageBitmap(cached);
                return;
            }

            holder.loading.setVisibility(View.VISIBLE);
            holder.pageImageView.setImageBitmap(null);

            final int sourcePage = slot.sourcePage;
            final int targetW = bmpW;
            final int targetH = bmpH;
            renderExecutor.execute(() -> {
                Bitmap bitmap = null;
                if (sourcePage < 0) {
                    bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888);
                    bitmap.eraseColor(Color.WHITE);
                } else {
                    synchronized (rendererLock) {
                        if (renderer == null || isFinishing() || isDestroyed()) return;
                        PdfRenderer.Page page = null;
                        try {
                            page = renderer.openPage(sourcePage);
                            bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888);
                            bitmap.eraseColor(Color.WHITE);
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                        } catch (Throwable ignored) {
                            bitmap = null;
                        } finally {
                            if (page != null) {
                                try {
                                    page.close();
                                } catch (Exception ignored) {
                                }
                            }
                        }
                    }
                }
                final Bitmap rendered = bitmap;
                if (rendered != null) bitmapCache.put(pos, rendered);
                handler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (holder.getBindingAdapterPosition() != pos) return;
                    holder.loading.setVisibility(View.GONE);
                    if (rendered != null) holder.pageImageView.setImageBitmap(rendered);
                });
            });
        }

        @Override
        public int getItemCount() {
            return model.size();
        }

        class Holder extends androidx.recyclerview.widget.RecyclerView.ViewHolder {
            final PdfZoomImageView pageImageView;
            final ProgressBar loading;
            final PdfAnnotOverlay overlay;

            Holder(@NonNull View itemView) {
                super(itemView);
                pageImageView = itemView.findViewById(R.id.pageImageView);
                loading = itemView.findViewById(R.id.pageLoading);
                overlay = new PdfAnnotOverlay();
                overlay.setHost(PdfEditActivity.this);
                pageImageView.setAnnotOverlay(overlay);
            }
        }
    }
}
