package com.example.chifaa.adapters;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.chifaa.R;
import com.example.chifaa.models.Organisation;
import com.example.chifaa.utils.AppConstants;
import com.example.chifaa.utils.DirectoryUtils;
import com.example.chifaa.utils.LabelUtils;
import com.example.chifaa.utils.ValidationUtils;

import java.time.LocalDate;
import java.util.List;

/** Gestion de l'annuaire : un service par carte, alerte orange au-delà de 12 mois. */
public class OrgAdminAdapter extends RecyclerView.Adapter<OrgAdminAdapter.Holder> {

    public interface OnOrgClick {
        void onOrgClick(Organisation o);
    }

    private final List<Organisation> orgs;
    private final OnOrgClick listener;
    private final LocalDate today;

    public OrgAdminAdapter(List<Organisation> orgs, LocalDate today, OnOrgClick listener) {
        this.orgs = orgs;
        this.today = today;
        this.listener = listener;
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_org_admin, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        final Organisation o = orgs.get(position);
        Context ctx = h.itemView.getContext();
        h.ivType.setImageResource(DirectoryUtils.iconFor(o.serviceType));
        h.tvId.setText(o.orgId);
        h.tvName.setText(o.name);
        h.tvMeta.setText(LabelUtils.label(ctx, R.array.service_types, AppConstants.SERVICE_TYPES, o.serviceType) + " · "
                + LabelUtils.label(ctx, R.array.governorates, AppConstants.GOVERNORATE_CODES, o.governorate));

        boolean outdated = ValidationUtils.isVerificationOutdated(o.verifiedDate, today);
        String date = LabelUtils.mediumDate(o.verifiedDate);
        h.tvVerified.setText(outdated ? ctx.getString(R.string.bo_org_outdated_fmt, date)
                : ctx.getString(R.string.directory_verified_fmt, date));
        h.tvVerified.setTextColor(ContextCompat.getColor(ctx, outdated ? R.color.state_warning : R.color.state_success));
        h.itemView.setOnClickListener(v -> listener.onOrgClick(o));
    }

    @Override
    public int getItemCount() {
        return orgs.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        final ImageView ivType;
        final TextView tvId, tvName, tvMeta, tvVerified;

        Holder(@NonNull View v) {
            super(v);
            ivType = v.findViewById(R.id.ivType);
            tvId = v.findViewById(R.id.tvId);
            tvName = v.findViewById(R.id.tvName);
            tvMeta = v.findViewById(R.id.tvMeta);
            tvVerified = v.findViewById(R.id.tvVerified);
        }
    }
}
