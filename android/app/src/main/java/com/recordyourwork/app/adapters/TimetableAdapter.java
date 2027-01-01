package com.recordyourwork.app.adapters;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.recordyourwork.app.R;
import com.recordyourwork.app.database.ActivityEntity;
import java.util.ArrayList;
import java.util.List;

public class TimetableAdapter extends RecyclerView.Adapter<TimetableAdapter.SlotViewHolder> {

    public interface OnActivityClickListener {
        void onClick(ActivityEntity activity);
    }

    public static class HourRow {
        public int hour;
        public boolean currentHour;
        public List<ActivityEntity> activities = new ArrayList<>();
    }

    private final List<HourRow> rows = new ArrayList<>();
    private final OnActivityClickListener listener;

    public TimetableAdapter(OnActivityClickListener listener) {
        this.listener = listener;
    }

    public void submitData(List<HourRow> newRows) {
        rows.clear();
        rows.addAll(newRows);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public SlotViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_timetable_slot, parent, false);
        return new SlotViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull SlotViewHolder holder, int position) {
        HourRow row = rows.get(position);
        String label = String.format("%02d:00 - %02d:00", row.hour, (row.hour + 1) % 24);
        if (row.currentHour) {
            label += " (NOW)";
        }
        holder.tvHour.setText(label);

        if (row.activities.isEmpty()) {
            holder.tvBody.setText("Available planning slot");
            holder.itemView.setOnClickListener(null);
        } else {
            StringBuilder sb = new StringBuilder();
            for (ActivityEntity a : row.activities) {
                if (sb.length() > 0) sb.append("\n");
                sb.append(a.title)
                        .append(" [")
                        .append(a.startTime)
                        .append("-")
                        .append(a.endTime)
                        .append(" · ")
                        .append(a.status)
                        .append("]");
            }
            holder.tvBody.setText(sb.toString());
            holder.itemView.setOnClickListener(v -> {
                if (listener != null && !row.activities.isEmpty()) {
                    listener.onClick(row.activities.get(0));
                }
            });
        }
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    static class SlotViewHolder extends RecyclerView.ViewHolder {
        final TextView tvHour;
        final TextView tvBody;

        SlotViewHolder(@NonNull View itemView) {
            super(itemView);
            tvHour = itemView.findViewById(R.id.tvSlotHour);
            tvBody = itemView.findViewById(R.id.tvSlotBody);
        }
    }
}
