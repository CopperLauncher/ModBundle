package com.maxjubayeryt.modbundle.ui;

import android.graphics.BitmapFactory;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.maxjubayeryt.modbundle.R;

import java.io.File;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/** Worlds list for the Installed tab: name, size, last played, icon.png thumbnail. */
public class WorldAdapter extends RecyclerView.Adapter<WorldAdapter.Holder> {

    public interface Listener {
        void onWorldClick(Entry entry);
        void onDatapacks(Entry entry);
        void onExport(Entry entry);
        void onDelete(Entry entry);
    }

    public static class Entry {
        public final File dir;
        public final long size;
        public final long lastPlayed;
        public Entry(File dir, long size, long lastPlayed) {
            this.dir = dir; this.size = size; this.lastPlayed = lastPlayed;
        }
    }

    private final List<Entry> entries = new ArrayList<>();
    private final Listener listener;

    public WorldAdapter(@NonNull Listener listener) { this.listener = listener; }

    public void setEntries(@NonNull List<Entry> loaded) {
        entries.clear();
        entries.addAll(loaded);
        notifyDataSetChanged();
    }

    @NonNull @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_world, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        Entry entry = entries.get(position);
        holder.name.setText(entry.dir.getName());
        String played = DateFormat.getMediumDateFormat(holder.itemView.getContext())
                .format(new Date(entry.lastPlayed));
        holder.info.setText(formatSize(holder.itemView.getContext(), entry.size) + " · " + played);

        File iconFile = new File(entry.dir, "icon.png");
        holder.icon.setImageResource(R.drawable.ic_world);
        holder.icon.setTag(entry.dir.getAbsolutePath());
        if (iconFile.isFile()) {
            String path = entry.dir.getAbsolutePath();
            holder.icon.post(() -> {
                if (!path.equals(holder.icon.getTag())) return;
                try {
                    android.graphics.Bitmap bmp = BitmapFactory.decodeFile(iconFile.getAbsolutePath());
                    if (bmp != null && path.equals(holder.icon.getTag())) holder.icon.setImageBitmap(bmp);
                } catch (RuntimeException | OutOfMemoryError ignored) {}
            });
        }

        holder.itemView.setOnClickListener(v -> listener.onWorldClick(entry));
        holder.datapacks.setOnClickListener(v -> listener.onDatapacks(entry));
        holder.export.setOnClickListener(v -> listener.onExport(entry));
        holder.delete.setOnClickListener(v -> listener.onDelete(entry));
    }

    @Override public int getItemCount() { return entries.size(); }

    private static String formatSize(android.content.Context ctx, long bytes) {
        return android.text.format.Formatter.formatShortFileSize(ctx, bytes);
    }

    static class Holder extends RecyclerView.ViewHolder {
        final ImageView icon;
        final TextView name, info;
        final Button datapacks;
        final ImageButton export, delete;

        Holder(@NonNull View itemView) {
            super(itemView);
            icon = itemView.findViewById(R.id.world_icon);
            name = itemView.findViewById(R.id.world_name);
            info = itemView.findViewById(R.id.world_info);
            datapacks = itemView.findViewById(R.id.world_datapacks);
            export = itemView.findViewById(R.id.world_export);
            delete = itemView.findViewById(R.id.world_delete);
        }
    }
}
