package com.example.chifaa.adapters;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.chifaa.R;
import com.example.chifaa.backoffice.BoUi;
import com.example.chifaa.backoffice.SafetyRules;
import com.example.chifaa.models.SafetyEvent;
import com.example.chifaa.utils.AppConstants;
import com.example.chifaa.utils.DateUtils;
import com.example.chifaa.utils.LabelUtils;

import java.util.List;

/** File de sécurité : une carte par alerte, barre de couleur selon la gravité. */
public class SafetyAdapter extends RecyclerView.Adapter<SafetyAdapter.Holder> {

    public interface OnEventClick {
        void onEventClick(SafetyEvent e);
    }

    private final List<SafetyEvent> events;
    private final OnEventClick listener;
    private final String now = DateUtils.nowUtc();

    public SafetyAdapter(List<SafetyEvent> events, OnEventClick listener) {
        this.events = events;
        this.listener = listener;
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_safety_event, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        final SafetyEvent e = events.get(position);
        Context ctx = h.itemView.getContext();

        int[] sev = BoUi.severityColors(e.severity);
        h.tvSeverity.setText(LabelUtils.label(ctx, R.array.severities, AppConstants.SEVERITIES, e.severity));
        BoUi.badge(h.tvSeverity, sev);
        h.severityBar.setBackgroundColor(ContextCompat.getColor(ctx,
                SafetyRules.severityRank(e.severity) == 0 ? R.color.state_error : sev[0]));

        h.tvStatus.setText(LabelUtils.label(ctx, R.array.event_statuses, AppConstants.EVENT_STATUSES, e.status));
        BoUi.badge(h.tvStatus, BoUi.eventStatusColors(e.status));

        h.tvId.setText(e.shortId());
        h.tvTrigger.setText(LabelUtils.label(ctx, R.array.trigger_types, AppConstants.TRIGGER_TYPES, e.triggerType));
        h.tvMeta.setText(LabelUtils.mediumDateTimeUtc(e.flaggedAt) + " " + LabelUtils.timeOfDay(e.flaggedAt) + " · "
                + (e.reviewerId == null ? ctx.getString(R.string.bo_unassigned)
                : ctx.getString(R.string.bo_assigned_fmt, e.reviewerId)));

        // Délai : en attente (calculé jusqu'à maintenant) ou délai de résolution
        if (e.resolvedAt != null) {
            h.tvDelay.setText(ctx.getString(R.string.bo_resolved_in_fmt,
                    BoUi.duration(ctx, SafetyRules.minutesBetween(e.flaggedAt, e.resolvedAt))));
            h.tvDelay.setTextColor(ContextCompat.getColor(ctx, R.color.state_success));
        } else {
            h.tvDelay.setText(ctx.getString(R.string.bo_waiting_fmt,
                    BoUi.duration(ctx, SafetyRules.minutesBetween(e.flaggedAt, now))));
            h.tvDelay.setTextColor(ContextCompat.getColor(ctx, R.color.state_warning));
        }
        h.itemView.setAlpha(SafetyRules.CLOSED.equals(e.status) ? 0.6f : 1f);
        h.itemView.setOnClickListener(v -> listener.onEventClick(e));
    }

    @Override
    public int getItemCount() {
        return events.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        final View severityBar;
        final TextView tvSeverity, tvId, tvStatus, tvTrigger, tvMeta, tvDelay;

        Holder(@NonNull View v) {
            super(v);
            severityBar = v.findViewById(R.id.severityBar);
            tvSeverity = v.findViewById(R.id.tvSeverity);
            tvId = v.findViewById(R.id.tvId);
            tvStatus = v.findViewById(R.id.tvStatus);
            tvTrigger = v.findViewById(R.id.tvTrigger);
            tvMeta = v.findViewById(R.id.tvMeta);
            tvDelay = v.findViewById(R.id.tvDelay);
        }
    }
}
