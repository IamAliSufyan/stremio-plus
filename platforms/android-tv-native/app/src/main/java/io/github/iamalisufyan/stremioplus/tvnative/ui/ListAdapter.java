package io.github.iamalisufyan.stremioplus.tvnative.ui;

import android.view.View;
import android.view.ViewGroup;

import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

/** A focusable list whose rows are made and filled by two small functions. */
public final class ListAdapter<T> extends RecyclerView.Adapter<ListAdapter.Holder> {
    public interface Make { View make(ViewGroup parent); }
    public interface Bind<T> { void bind(View v, T item, int position); }
    public interface Click<T> { void click(T item, int position); }

    private final List<T> items = new ArrayList<>();
    private final Make make;
    private final Bind<T> bind;
    private final Click<T> click;
    public Click<T> onFocus;
    public Click<T> onLongClick;

    public ListAdapter(Make make, Bind<T> bind, Click<T> click) { this.make = make; this.bind = bind; this.click = click; }

    public void set(List<T> list) { items.clear(); items.addAll(list); notifyDataSetChanged(); }
    public T get(int i) { return items.get(i); }
    public int indexOf(T item) { return items.indexOf(item); }
    @Override public int getItemCount() { return items.size(); }

    @Override public Holder onCreateViewHolder(ViewGroup parent, int type) {
        View v = make.make(parent);
        v.setFocusable(true);
        v.setClickable(true);
        Holder h = new Holder(v);
        v.setOnClickListener(x -> { int p = h.getBindingAdapterPosition(); if (p >= 0) click.click(items.get(p), p); });
        v.setOnLongClickListener(x -> {
            int p = h.getBindingAdapterPosition();
            if (p >= 0 && onLongClick != null) { onLongClick.click(items.get(p), p); return true; }
            return false;
        });
        v.setOnFocusChangeListener((x, f) -> { int p = h.getBindingAdapterPosition(); if (f && p >= 0 && onFocus != null) onFocus.click(items.get(p), p); });
        return h;
    }

    @Override public void onBindViewHolder(Holder h, int position) { bind.bind(h.itemView, items.get(position), position); }

    public static final class Holder extends RecyclerView.ViewHolder { Holder(View v) { super(v); } }
}
