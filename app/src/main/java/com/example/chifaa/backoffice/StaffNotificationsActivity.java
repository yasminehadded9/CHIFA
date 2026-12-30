package com.example.chifaa.backoffice;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.example.chifaa.R;
import com.example.chifaa.database.StaffDao;
import com.example.chifaa.models.StaffHome;
import com.example.chifaa.network.Async;
import com.example.chifaa.utils.AppConstants;
import com.example.chifaa.utils.LabelUtils;
import com.example.chifaa.utils.UiUtils;
import com.google.android.material.button.MaterialButton;

/**
 * Notifications de l'équipe (ouvertes par la cloche de l'accueil) : nouvelle fiche à relire,
 * fiche validée ou retirée, nouvelle alerte, alerte attribuée, nouvelle demande.
 * Aucune donnée personnelle : au plus un titre de fiche, une gravité ou un type de demande.
 */
public class StaffNotificationsActivity extends StaffBaseActivity {

    @Override
    protected boolean isAllowed(String role) {
        return role != null;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_bo_scroll);
        UiUtils.setupHeader(this, 0, R.string.bo_notifs_title, R.string.bo_notifs_subtitle);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!staffSession.isValid()) return;
        charger();
    }

    private void charger() {
        Async.run(this, () -> new StaffDao(this).home(), this::afficher);
    }

    private void afficher(StaffHome h) {
        LinearLayout container = findViewById(R.id.container);
        container.removeAllViews();

        if (h.unread > 0) {
            MaterialButton all = new MaterialButton(this);
            all.setText(R.string.bo_notifs_mark_read);
            all.setOnClickListener(v -> {
                if (!sessionOk()) return;
                Async.exec(this, () -> new StaffDao(this).markNotificationsRead(), this::charger);
            });
            container.addView(all);
        }
        if (h.notifications.isEmpty()) {
            // État vide illustré, avec un texte propre au rôle
            View empty = getLayoutInflater().inflate(R.layout.item_empty_notifications, container, false);
            ((TextView) empty.findViewById(R.id.tvEmptyText)).setText(texteVide(role()));
            container.addView(empty);
            return;
        }
        for (final StaffHome.Notification n : h.notifications) {
            View row = getLayoutInflater().inflate(R.layout.item_home_row, container, false);
            int color = ContextCompat.getColor(this, n.read ? R.color.text_secondary : R.color.brand_raspberry);
            ImageView icon = row.findViewById(R.id.rowIcon);
            icon.setImageResource(icone(n.kind));
            icon.setImageTintList(ColorStateList.valueOf(color));
            row.findViewById(R.id.rowIconBg).setBackgroundTintList(
                    ColorStateList.valueOf(ColorUtils.setAlphaComponent(color, 30)));
            ((TextView) row.findViewById(R.id.rowTitle)).setText(texte(n));
            ((TextView) row.findViewById(R.id.rowMeta)).setText(LabelUtils.mediumDateTimeUtc(n.createdAt));
            row.findViewById(R.id.rowDot).setVisibility(n.read ? View.GONE : View.VISIBLE);
            row.setOnClickListener(v -> ouvrir(n));
            container.addView(row);
        }
    }

    static int texteVide(String role) {
        if (StaffRoles.SAFETY_REVIEWER.equals(role)) return R.string.bo_notifs_empty_safety;
        if (StaffRoles.CLINICAL_REVIEWER.equals(role)) return R.string.bo_notifs_empty_clinical;
        if (StaffRoles.CONTENT_TEAM.equals(role)) return R.string.bo_notifs_empty_content;
        if (StaffRoles.DATA_STEWARD.equals(role)) return R.string.bo_notifs_empty_data;
        return R.string.bo_notifs_empty_text;
    }

    /** Texte d'une notification (aucune donnée personnelle). */
    private String texte(StaffHome.Notification n) {
        String d = n.detail == null ? "" : n.detail;
        switch (n.kind == null ? "" : n.kind) {
            case "kb_draft":        return getString(R.string.bo_notif_kb_draft_fmt, d);
            case "kb_approved":     return getString(R.string.bo_notif_kb_approved_fmt, d);
            case "kb_retired":      return getString(R.string.bo_notif_kb_retired_fmt, d);
            case "safety_new":      return getString(R.string.bo_notif_safety_new_fmt,
                    LabelUtils.label(this, R.array.severities, AppConstants.SEVERITIES, d));
            case "safety_assigned": return getString(R.string.bo_notif_safety_assigned_fmt,
                    LabelUtils.label(this, R.array.severities, AppConstants.SEVERITIES, d));
            case "request_new":     return getString(R.string.bo_notif_request_new_fmt,
                    LabelUtils.label(this, R.array.record_types, AppConstants.RECORD_TYPES, d));
            default:                return d;
        }
    }

    private static int icone(String kind) {
        if (kind == null) return R.drawable.ic_bell;
        if (kind.equals("kb_approved")) return R.drawable.ic_check_circle;
        if (kind.equals("kb_retired")) return R.drawable.ic_block;
        if (kind.startsWith("kb")) return R.drawable.ic_book;
        if (kind.startsWith("safety")) return R.drawable.ic_warning;
        if (kind.startsWith("request")) return R.drawable.ic_shield;
        return R.drawable.ic_bell;
    }

    private void ouvrir(StaffHome.Notification n) {
        if (!sessionOk()) return;
        String k = n.kind == null ? "" : n.kind;
        Intent i = null;
        if (k.equals("kb_draft") && StaffRoles.canReviewContent(role())) {
            i = new Intent(this, KbReviewActivity.class).putExtra(KbReviewActivity.EXTRA_ID, n.refId);
        } else if (k.startsWith("kb_")) {
            i = new Intent(this, KbAdminActivity.class);
        } else if (k.startsWith("safety_")) {
            i = new Intent(this, SafetyEventActivity.class).putExtra(SafetyEventActivity.EXTRA_ID, n.refId);
        } else if (k.equals("request_new")) {
            i = new Intent(this, RequestDetailActivity.class).putExtra(RequestDetailActivity.EXTRA_ID, n.refId);
        }
        if (i != null) startActivity(i);
    }
}
