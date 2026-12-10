package io.github.iamalisufyan.stremioplus.tvnative.ui;

import android.content.Context;
import androidx.recyclerview.widget.RecyclerView;

/**
 * A row of cards whose own size never changes (full width, fixed height). When a card inside it widens
 * or the row scrolls, only this row is laid out again; a plain RecyclerView would make Android re-lay
 * the whole page on every remote press, which costs 20-30 ms a move on the TV.
 */
public final class RowList extends RecyclerView {
    private boolean pending;
    private final Runnable relayout = () -> {
        pending = false;
        if (getWidth() == 0 || getParent() == null) return;
        measure(MeasureSpec.makeMeasureSpec(getWidth(), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(getHeight(), MeasureSpec.EXACTLY));
        layout(getLeft(), getTop(), getRight(), getBottom());
    };

    public RowList(Context c) { super(c); }

    @Override public void requestLayout() {
        // Before the first layout, or while the page is laying out anyway, behave as usual.
        if (!isLaidOut() || isInLayout() || getParent() == null || getParent().isLayoutRequested()) {
            super.requestLayout();
            return;
        }
        forceLayout();                         // mark this row only, then lay it out in the next frame
        if (!pending) { pending = true; postOnAnimation(relayout); }
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(relayout);
        pending = false;
        super.onDetachedFromWindow();
    }

}
