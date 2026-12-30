package com.example.chifaa.backoffice;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.example.chifaa.R;
import com.example.chifaa.network.Async;
import com.example.chifaa.database.BackofficeDataDao;
import com.example.chifaa.utils.AppConstants;
import com.example.chifaa.utils.LabelUtils;
import com.example.chifaa.utils.UiUtils;

import java.util.Map;

/**
 * Responsable des données — REGISTRE DES CONSENTEMENTS (section 2).
 * Effectifs par finalité et par statut, sans aucun identifiant : c'est la preuve,
 * pour l'audit, que chaque traitement repose sur un consentement daté et retirable.
 * Le détail d'une personne passe par l'écran Identités (motif obligatoire).
 */
public class ConsentRegisterActivity extends StaffBaseActivity {

    /** Finalités recueillies DANS l'application (les autres le sont hors application, sur papier). */
    static final java.util.Set<String> IN_APP = new java.util.HashSet<>(java.util.Arrays.asList(
            AppConstants.CONSENT_SERVICE, AppConstants.CONSENT_HEALTH, AppConstants.CONSENT_SURVEY));

    @Override
    protected boolean isAllowed(String role) {
        return StaffRoles.canSeeConsents(role);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_bo_scroll);
        UiUtils.setupHeader(this, 0, R.string.consents_title, R.string.consents_subtitle);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!staffSession.isValid()) return;
        // Effectifs seulement (aucune identité) ; consultation tracée par le serveur (Read, Audit)
        Async.run(this, () -> new BackofficeDataDao(this).consentRegister(), this::afficher);
    }

    private void afficher(Map<String, Map<String, Integer>> reg) {
        LinearLayout container = findViewById(R.id.container);
        container.removeAllViews();

        // Totaux en haut : donnés, retirés, expirés (toutes finalités)
        int given = 0, withdrawn = 0, expired = 0;
        for (Map<String, Integer> row : reg.values()) {
            given += nombre(row, AppConstants.STATUS_GIVEN);
            withdrawn += nombre(row, AppConstants.STATUS_WITHDRAWN);
            expired += nombre(row, "Expired");
        }
        LinearLayout totals = new LinearLayout(this);
        totals.setOrientation(LinearLayout.HORIZONTAL);
        container.addView(totals);
        total(totals, given, R.string.consents_total_given, "ok");
        total(totals, withdrawn, R.string.consents_total_withdrawn, "alert");
        total(totals, expired, R.string.consents_total_expired, "info");

        section(container, R.string.consents_section_in_app);
        for (Map.Entry<String, Map<String, Integer>> e : reg.entrySet()) {
            if (IN_APP.contains(e.getKey())) carte(container, e.getKey(), e.getValue(), true);
        }
        section(container, R.string.consents_section_off_app);
        for (Map.Entry<String, Map<String, Integer>> e : reg.entrySet()) {
            if (!IN_APP.contains(e.getKey())) carte(container, e.getKey(), e.getValue(), false);
        }

        TextView note = new TextView(this);
        note.setText(R.string.consents_note);
        note.setPadding(0, 32, 0, 0);
        note.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        container.addView(note);
    }

    private void total(LinearLayout parent, int value, int label, String tone) {
        View card = getLayoutInflater().inflate(R.layout.item_kpi, parent, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMarginEnd(parent.getChildCount() < 2 ? getResources().getDimensionPixelSize(R.dimen.space_s) : 0);
        card.setLayoutParams(lp);
        int color = ContextCompat.getColor(this, BackofficeHomeActivity.toneColor(tone));
        ((TextView) card.findViewById(R.id.kpiValue)).setText(String.valueOf(value));
        ((TextView) card.findViewById(R.id.kpiLabel)).setText(label);
        card.findViewById(R.id.kpiAccent).setBackgroundTintList(ColorStateList.valueOf(color));
        parent.addView(card);
    }

    private void section(LinearLayout container, int title) {
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextAppearance(R.style.TextAppearance_Chifaa_Title);
        t.setPadding(0, 40, 0, 0);
        container.addView(t);
    }

    private void carte(LinearLayout container, String purpose, Map<String, Integer> row, boolean inApp) {
        View card = getLayoutInflater().inflate(R.layout.item_consent_purpose, container, false);
        int g = nombre(row, AppConstants.STATUS_GIVEN);
        int w = nombre(row, AppConstants.STATUS_WITHDRAWN);
        int x = nombre(row, "Expired");
        int color = ContextCompat.getColor(this, inApp ? R.color.brand_plum : R.color.text_secondary);

        ImageView icon = card.findViewById(R.id.purposeIcon);
        icon.setImageResource(icone(purpose));
        icon.setImageTintList(ColorStateList.valueOf(color));
        card.findViewById(R.id.purposeIconBg).setBackgroundTintList(
                ColorStateList.valueOf(ColorUtils.setAlphaComponent(color, 30)));
        ((TextView) card.findViewById(R.id.purposeTitle)).setText(
                LabelUtils.label(this, R.array.consent_purposes, AppConstants.CONSENT_PURPOSES, purpose));
        ((TextView) card.findViewById(R.id.purposeGiven)).setText(String.valueOf(g));

        TextView tag = card.findViewById(R.id.purposeTag);
        tag.setText(inApp ? R.string.consents_tag_in_app : R.string.consents_tag_off_app);
        tag.setTextColor(ContextCompat.getColor(this, inApp ? R.color.brand_teal : R.color.state_warning));
        tag.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(this,
                inApp ? R.color.brand_teal_soft : R.color.state_warning_soft)));

        // Barre de répartition (vide et grise s'il n'y a encore aucun consentement)
        poids(card.findViewById(R.id.barGiven), g);
        poids(card.findViewById(R.id.barWithdrawn), w);
        poids(card.findViewById(R.id.barExpired), x);
        // Hors application et vide : l'étiquette jaune suffit, pas de phrase en plus
        TextView legend = card.findViewById(R.id.purposeLegend);
        if (g + w + x == 0 && !inApp) {
            legend.setVisibility(View.GONE);
        } else {
            legend.setText(g + w + x == 0 ? getString(R.string.consents_none_yet)
                    : getString(R.string.consents_line_fmt, g, w, x));
        }
        container.addView(card);
    }

    private static void poids(View bar, int n) {
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) bar.getLayoutParams();
        lp.weight = n;
        bar.setLayoutParams(lp);
    }

    private static int icone(String purpose) {
        if (AppConstants.CONSENT_SERVICE.equals(purpose)) return R.drawable.ic_check_circle;
        if (AppConstants.CONSENT_HEALTH.equals(purpose)) return R.drawable.ic_health;
        if (AppConstants.CONSENT_SURVEY.equals(purpose)) return R.drawable.ic_poll;
        if ("AI training reuse".equals(purpose)) return R.drawable.ic_chat;
        if ("Recording".equals(purpose)) return R.drawable.ic_journal;
        return R.drawable.ic_groups;
    }

    private static int nombre(Map<String, Integer> row, String status) {
        Integer n = row.get(status);
        return n == null ? 0 : n;
    }
}
