package com.example.chifaa.backoffice;

import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.example.chifaa.R;
import com.example.chifaa.network.Async;
import com.example.chifaa.database.DashboardDao;
import com.example.chifaa.database.DbSchema;
import com.example.chifaa.utils.AppConstants;
import com.example.chifaa.utils.LabelUtils;
import com.example.chifaa.utils.UiUtils;
import com.google.android.material.card.MaterialCardView;

import java.util.List;
import java.util.Locale;

/**
 * B7 — Tableau de bord agrégé : utilisatrices actives, sujets les plus demandés,
 * notes moyennes, alertes de sécurité par statut.
 * Aucun chiffre pour un groupe de moins de 5 personnes (DashboardRules) : on affiche « < 5 ».
 */
public class StatsActivity extends StaffBaseActivity {

    private LinearLayout container;

    @Override
    protected boolean isAllowed(String role) {
        return StaffRoles.canSeeStats(role);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_stats);
        UiUtils.setupHeader(this, 0, R.string.bo_stats_title, R.string.bo_stats_subtitle);
        container = findViewById(R.id.statsContainer);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!staffSession.isValid()) return;
        // Indicateurs calculés ET masqués (< 5) par le serveur ; consultation tracée (Read, Analysis)
        Async.run(this, () -> new DashboardDao(this).load(), this::afficher);
    }

    private void afficher(DashboardDao.Dashboard d) {
        container.removeAllViews();
        Locale locale = getResources().getConfiguration().getLocales().get(0);

        // 1. Utilisatrices
        LinearLayout users = section(R.string.bo_stats_users);
        DashboardDao.Stat active = d.active;
        DashboardDao.Stat registered = d.registered;
        ligne(users, getString(R.string.bo_stats_active), DashboardRules.count((int) active.value, active.groupSize), -1);
        ligne(users, getString(R.string.bo_stats_registered), DashboardRules.count((int) registered.value, registered.groupSize), -1);

        // 2. Sujets les plus demandés (groupe = utilisatrices distinctes ayant posé la question)
        LinearLayout topics = section(R.string.bo_stats_topics);
        List<DashboardDao.Stat> list = d.topTopics;
        if (list.isEmpty()) {
            note(topics, getString(R.string.bo_stats_topics_empty));
        }
        for (DashboardDao.Stat s : list) {
            String v = DashboardRules.count((int) s.value, s.groupSize);
            ligne(topics, LabelUtils.label(this, R.array.kb_topics, AppConstants.KB_TOPICS, s.key),
                    v == null ? null : getString(R.string.bo_stats_topic_value_fmt, v), s.groupSize);
        }

        // 3. Notes moyennes
        LinearLayout ratings = section(R.string.bo_stats_ratings);
        DashboardDao.Stat companion = d.companionRating;
        DashboardDao.Stat survey = d.surveySatisfaction;
        ligne(ratings, getString(R.string.bo_stats_rating_companion),
                DashboardRules.average(companion.value, companion.groupSize, locale), companion.groupSize);
        ligne(ratings, getString(R.string.bo_stats_rating_survey),
                DashboardRules.average(survey.value, survey.groupSize, locale), survey.groupSize);

        // 4. Alertes de sécurité par statut
        LinearLayout safety = section(R.string.bo_stats_safety);
        for (DashboardDao.Stat s : d.safetyByStatus) {
            ligne(safety, LabelUtils.label(this, R.array.event_statuses, AppConstants.EVENT_STATUSES, s.key),
                    DashboardRules.count((int) s.value, s.groupSize), -1);
        }

        TextView legend = new TextView(this);
        legend.setText(R.string.bo_stats_masked_note);
        legend.setTextAppearance(R.style.TextAppearance_Chifaa_Caption);
        int p = Math.round(8 * getResources().getDisplayMetrics().density);
        legend.setPadding(p, p, p, p);
        container.addView(legend);
    }

    /** Carte de section avec son titre ; renvoie le conteneur des lignes. */
    private LinearLayout section(int titleRes) {
        TextView title = (TextView) getLayoutInflater().inflate(R.layout.item_section_title, container, false);
        title.setText(titleRes);
        container.addView(title);
        MaterialCardView card = (MaterialCardView) getLayoutInflater().inflate(R.layout.item_section_card, container, false);
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        card.addView(rows);
        container.addView(card);
        return rows;
    }

    /**
     * @param value     valeur affichée, ou null = masquée (« < 5 »)
     * @param groupSize taille du groupe à montrer sous le libellé (-1 = ne pas l'afficher)
     */
    private void ligne(LinearLayout parent, String label, String value, int groupSize) {
        View row = getLayoutInflater().inflate(R.layout.item_stat_row, parent, false);
        ((TextView) row.findViewById(R.id.tvLabel)).setText(label);
        TextView tvValue = row.findViewById(R.id.tvValue);
        TextView tvGroup = row.findViewById(R.id.tvGroup);
        if (value == null) {
            tvValue.setText(R.string.bo_stats_masked);
            tvValue.setTextColor(ContextCompat.getColor(this, R.color.text_hint));
            tvGroup.setVisibility(View.GONE);   // la taille du groupe trahirait le chiffre masqué
        } else {
            tvValue.setText(value);
            if (groupSize >= 0) {
                tvGroup.setVisibility(View.VISIBLE);
                tvGroup.setText(getString(R.string.bo_stats_group_fmt, String.valueOf(groupSize)));
            }
        }
        parent.addView(row);
    }

    private void note(LinearLayout parent, String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextAppearance(R.style.TextAppearance_Chifaa_Caption);
        int p = Math.round(16 * getResources().getDisplayMetrics().density);
        tv.setPadding(p, p, p, p);
        parent.addView(tv);
    }
}
