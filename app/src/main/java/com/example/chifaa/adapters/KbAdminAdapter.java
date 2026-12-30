package com.example.chifaa.adapters;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.chifaa.R;
import com.example.chifaa.backoffice.BoUi;
import com.example.chifaa.database.KbAdminDao;
import com.example.chifaa.models.KbItem;
import com.example.chifaa.utils.AppConstants;
import com.example.chifaa.utils.LabelUtils;

import java.time.LocalDate;
import java.util.List;

/** Liste des fiches du back-office (tous statuts), avec badge de statut et alerte de revue. */
public class KbAdminAdapter extends RecyclerView.Adapter<KbAdminAdapter.Holder> {

    public interface OnItemClick {
        void onItemClick(KbItem item);
    }

    private final List<KbItem> items;
    private final OnItemClick listener;

    public KbAdminAdapter(List<KbItem> items, OnItemClick listener) {
        this.items = items;
        this.listener = listener;
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_kb_admin, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        final KbItem k = items.get(position);
        Context ctx = h.itemView.getContext();
        h.tvId.setText(k.contentId + " · " + k.contentVersion);
        h.tvTitle.setText(k.title);
        h.tvMeta.setText(LabelUtils.label(ctx, R.array.kb_topics, AppConstants.KB_TOPICS, k.topic) + " · "
                + LabelUtils.label(ctx, R.array.content_languages, AppConstants.CONTENT_LANGUAGES, k.language));

        h.tvStatus.setText(LabelUtils.label(ctx, R.array.approval_statuses, AppConstants.APPROVAL_STATUSES, k.approvalStatus));
        int[] colors = BoUi.statusColors(k.approvalStatus);
        h.tvStatus.setTextColor(ContextCompat.getColor(ctx, colors[0]));
        h.tvStatus.setBackgroundResource(R.drawable.bg_badge_optional);
        h.tvStatus.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(ctx, colors[1])));

        // Alerte : fiche approuvée dont la date de revue est dépassée, ou nouvelle version en cours
        String alert = null;
        if (AppConstants.APPROVED.equals(k.approvalStatus)) {
            if (k.expiryDate != null && k.expiryDate.compareTo(LocalDate.now().toString()) < 0) {
                alert = ctx.getString(R.string.bo_kb_expired);
            } else if (k.supersededBy != null) {
                alert = ctx.getString(R.string.bo_kb_replaced_by_fmt, k.supersededBy);
            }
        }
        h.tvAlert.setVisibility(alert == null ? View.GONE : View.VISIBLE);
        h.tvAlert.setText(alert);
        h.itemView.setAlpha(KbAdminDao.RETIRED.equals(k.approvalStatus) ? 0.6f : 1f);
        h.itemView.setOnClickListener(v -> listener.onItemClick(k));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        final TextView tvId, tvStatus, tvTitle, tvMeta, tvAlert;

        Holder(@NonNull View v) {
            super(v);
            tvId = v.findViewById(R.id.tvId);
            tvStatus = v.findViewById(R.id.tvStatus);
            tvTitle = v.findViewById(R.id.tvTitle);
            tvMeta = v.findViewById(R.id.tvMeta);
            tvAlert = v.findViewById(R.id.tvAlert);
        }
    }
}
