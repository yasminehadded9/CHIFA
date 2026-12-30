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
import com.example.chifaa.backoffice.RequestRules;
import com.example.chifaa.models.DataRequest;
import com.example.chifaa.utils.AppConstants;
import com.example.chifaa.utils.LabelUtils;

import java.time.LocalDate;
import java.util.List;

/** B5 : une carte par demande, avec le délai de traitement calculé. */
public class RequestAdminAdapter extends RecyclerView.Adapter<RequestAdminAdapter.Holder> {

    public interface OnRequestClick {
        void onRequestClick(DataRequest r);
    }

    private final List<DataRequest> requests;
    private final LocalDate today;
    private final OnRequestClick listener;

    public RequestAdminAdapter(List<DataRequest> requests, LocalDate today, OnRequestClick listener) {
        this.requests = requests;
        this.today = today;
        this.listener = listener;
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_request_admin, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        final DataRequest r = requests.get(position);
        Context ctx = h.itemView.getContext();
        h.tvId.setText(r.requestId);
        h.tvType.setText(LabelUtils.label(ctx, R.array.record_types, AppConstants.RECORD_TYPES, r.recordType));
        h.tvMeta.setText(ctx.getString(R.string.bo_req_received) + " " + LabelUtils.mediumDate(r.receivedAt) + " · "
                + (r.handledBy == null ? ctx.getString(R.string.bo_unassigned)
                : ctx.getString(R.string.bo_assigned_fmt, r.handledBy)));
        String days = ctx.getString(R.string.bo_req_days_fmt, (int) RequestRules.delayDays(r.receivedAt, r.closedAt, today));
        if (r.isOpen()) {
            h.tvStatus.setText(R.string.request_open);
            BoUi.badge(h.tvStatus, new int[]{R.color.state_warning, R.color.state_warning_soft});
            h.tvDelay.setText(ctx.getString(R.string.bo_req_delay_running) + " " + days);
            h.tvDelay.setTextColor(ContextCompat.getColor(ctx, R.color.state_warning));
        } else {
            h.tvStatus.setText(R.string.request_closed);
            BoUi.badge(h.tvStatus, new int[]{R.color.state_success, R.color.state_success_soft});
            h.tvDelay.setText(ctx.getString(R.string.bo_req_delay) + " : " + days);
            h.tvDelay.setTextColor(ContextCompat.getColor(ctx, R.color.state_success));
        }
        h.itemView.setOnClickListener(v -> listener.onRequestClick(r));
    }

    @Override
    public int getItemCount() {
        return requests.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        final TextView tvId, tvStatus, tvType, tvMeta, tvDelay;

        Holder(@NonNull View v) {
            super(v);
            tvId = v.findViewById(R.id.tvId);
            tvStatus = v.findViewById(R.id.tvStatus);
            tvType = v.findViewById(R.id.tvType);
            tvMeta = v.findViewById(R.id.tvMeta);
            tvDelay = v.findViewById(R.id.tvDelay);
        }
    }
}
