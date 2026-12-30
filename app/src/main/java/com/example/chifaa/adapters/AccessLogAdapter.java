package com.example.chifaa.adapters;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.chifaa.R;
import com.example.chifaa.backoffice.BoUi;
import com.example.chifaa.models.AccessLogEntry;
import com.example.chifaa.utils.AppConstants;
import com.example.chifaa.utils.LabelUtils;

import java.util.List;

/** B6 : une ligne du journal (qui, quoi, quand, pourquoi). Lecture seule. */
public class AccessLogAdapter extends RecyclerView.Adapter<AccessLogAdapter.Holder> {

    private final List<AccessLogEntry> entries;

    public AccessLogAdapter(List<AccessLogEntry> entries) {
        this.entries = entries;
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_access_log, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        AccessLogEntry e = entries.get(position);
        Context ctx = h.itemView.getContext();
        h.tvAction.setText(LabelUtils.label(ctx, R.array.log_actions, AppConstants.LOG_ACTIONS, e.action));
        BoUi.badge(h.tvAction, BoUi.logActionColors(e.action));
        h.tvWho.setText(e.staffId);
        h.tvWhen.setText(LabelUtils.mediumDateTimeUtc(e.accessedAt) + " " + LabelUtils.timeOfDay(e.accessedAt));
        // Référence pseudonyme raccourcie (les UUID font 36 caractères)
        String ref = e.recordRef.length() > 16 ? e.recordRef.substring(0, 13) + "…" : e.recordRef;
        h.tvWhat.setText(ctx.getString(R.string.bo_log_line_fmt, e.table, ref));
        h.tvWhy.setText(ctx.getString(R.string.bo_log_why_fmt,
                LabelUtils.label(ctx, R.array.log_purposes, AppConstants.LOG_PURPOSES, e.purpose)));
    }

    @Override
    public int getItemCount() {
        return entries.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        final TextView tvAction, tvWho, tvWhen, tvWhat, tvWhy;

        Holder(@NonNull View v) {
            super(v);
            tvAction = v.findViewById(R.id.tvAction);
            tvWho = v.findViewById(R.id.tvWho);
            tvWhen = v.findViewById(R.id.tvWhen);
            tvWhat = v.findViewById(R.id.tvWhat);
            tvWhy = v.findViewById(R.id.tvWhy);
        }
    }
}
