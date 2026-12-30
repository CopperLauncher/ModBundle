package com.maxjubayeryt.modbundle.ui;

import android.view.LayoutInflater;
import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.maxjubayeryt.modbundle.R;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** Screenshots grid for the Installed tab. Thumbnails via Glide (already a dependency). */
public class ScreenshotAdapter extends RecyclerView.Adapter<ScreenshotAdapter.Holder> {

    public interface Listener {
        void onShotClick(File file);
        boolean onShotLongClick(File file);
    }

    private final List<File> shots = new ArrayList<>();
    private final Listener listener;

    public ScreenshotAdapter(@NonNull Listener listener) { this.listener = listener; }

    public void setShots(@NonNull List<File> loaded) {
        shots.clear();
        shots.addAll(loaded);
        notifyDataSetChanged();
    }

    @NonNull @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        android.view.View v = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_screenshot, parent, false);
        return new Holder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        File file = shots.get(position);
        holder.image.setTag(file);
        Glide.with(holder.image.getContext()).load(file).centerCrop()
                .placeholder(R.drawable.bg_icon_placeholder)
                .into(holder.image);
        holder.image.setOnClickListener(v -> listener.onShotClick(file));
        holder.image.setOnLongClickListener(v -> listener.onShotLongClick(file));
    }

    @Override public int getItemCount() { return shots.size(); }

    static class Holder extends RecyclerView.ViewHolder {
        final ImageView image;
        Holder(@NonNull android.view.View itemView) {
            super(itemView);
            image = itemView.findViewById(R.id.screenshot_image);
        }
    }
}
