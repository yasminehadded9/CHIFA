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
import com.example.chifaa.database.DashboardDao;
import com.example.chifaa.database.DbSchema;
import com.example.chifaa.utils.AppConstants;
import com.example.chifaa.utils.LabelUtils;
import com.example.chifaa.utils.UiUtils;
import com.example.chifaa.views.DonutView;

import java.util.ArrayList;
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

    /**
     * Tableau de bord en 3 blocs : 4 indicateurs clés, les sujets les plus demandés (barres),
     * les alertes par statut (anneau). Tout chiffre d'un groupe de moins de 5 est masqué.
     */
    private void afficher(DashboardDao.Dashboard d) {
        container.removeAllViews();
        Locale locale = getResources().getConfiguration().getLocales().get(0);

        // 1. Indicateurs clés (2 × 2)
        String registered = DashboardRules.count((int) d.registered.value, d.registered.groupSize);
        LinearLayout row1 = rangee();
        kpi(row1, R.drawable.ic_groups, R.color.brand_plum, getString(R.string.bo_stats_active),
                DashboardRules.count((int) d.active.value, d.active.groupSize),
                registered == null ? null : getString(R.string.bo_stats_of_registered_fmt, registered));
        kpi(row1, R.drawable.ic_person, R.color.brand_raspberry, getString(R.string.bo_stats_registered),
                registered, getString(R.string.bo_stats_all_time));
        LinearLayout row2 = rangee();
        kpi(row2, R.drawable.ic_chat, R.color.brand_teal, getString(R.string.bo_stats_rating_companion),
                note(DashboardRules.average(d.companionRating.value, d.companionRating.groupSize, locale)),
                groupe(d.companionRating.groupSize));
        kpi(row2, R.drawable.ic_check_circle, R.color.brand_amber, getString(R.string.bo_stats_rating_survey),
                note(DashboardRules.average(d.surveySatisfaction.value, d.surveySatisfaction.groupSize, locale)),
                groupe(d.surveySatisfaction.groupSize));

        // 2. Sujets les plus demandés au compagnon (barres proportionnelles)
        LinearLayout topics = carte(R.string.bo_stats_topics, R.string.bo_stats_topics_sub);
        if (d.topTopics.isEmpty()) texte(topics, getString(R.string.bo_stats_topics_empty));
        int maxTopic = 1;
        for (DashboardDao.Stat s : d.topTopics) {
            if (DashboardRules.count((int) s.value, s.groupSize) != null) maxTopic = Math.max(maxTopic, (int) s.value);
        }
        for (DashboardDao.Stat s : d.topTopics) {
            String v = DashboardRules.count((int) s.value, s.groupSize);
            barre(topics, LabelUtils.label(this, R.array.kb_topics, AppConstants.KB_TOPICS, s.key),
                    v == null ? getString(R.string.bo_stats_masked) : v, v == null ? 0 : (int) s.value, maxTopic);
        }

        // 3. Alertes de sécurité par statut (anneau + légende)
        LinearLayout safety = carte(R.string.bo_stats_safety, R.string.bo_stats_safety_sub);
        View donutCard = getLayoutInflater().inflate(R.layout.item_stats_donut, safety, false);
        LinearLayout legend = donutCard.findViewById(R.id.donutLegend);
        int[] palette = {R.color.brand_raspberry, R.color.brand_amber, R.color.brand_teal, R.color.brand_plum_light};
        List<Integer> values = new ArrayList<>(), colors = new ArrayList<>();
        int total = 0;
        boolean anyMasked = false;
        for (int i = 0; i < d.safetyByStatus.size(); i++) {
            DashboardDao.Stat s = d.safetyByStatus.get(i);
            String v = DashboardRules.count((int) s.value, s.groupSize);
            int color = ContextCompat.getColor(this, palette[i % palette.length]);
            if (v == null) {
                anyMasked = true;
            } else {
                values.add((int) s.value);
                colors.add(color);
                total += (int) s.value;
            }
            View item = getLayoutInflater().inflate(R.layout.item_legend_row, legend, false);
            item.findViewById(R.id.legendDot).setBackgroundTintList(ColorStateList.valueOf(color));
            ((TextView) item.findViewById(R.id.legendLabel)).setText(
                    LabelUtils.label(this, R.array.event_statuses, AppConstants.EVENT_STATUSES, s.key));
            ((TextView) item.findViewById(R.id.legendValue)).setText(v == null ? getString(R.string.bo_stats_masked) : v);
            legend.addView(item);
        }
        ((DonutView) donutCard.findViewById(R.id.donut)).setData(values, colors);
        ((TextView) donutCard.findViewById(R.id.donutTotal)).setText(String.valueOf(total) + (anyMasked ? "+" : ""));
        ((TextView) donutCard.findViewById(R.id.donutLabel)).setText(R.string.bo_stats_alerts_label);
        safety.addView(donutCard);

        TextView foot = new TextView(this);
        foot.setText(R.string.bo_stats_masked_note);
        foot.setTextAppearance(R.style.TextAppearance_Chifaa_Caption);
        int p = Math.round(8 * getResources().getDisplayMetrics().density);
        foot.setPadding(p, 2 * p, p, p);
        container.addView(foot);
    }

    private LinearLayout rangee() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        if (container.getChildCount() > 0) lp.topMargin = getResources().getDimensionPixelSize(R.dimen.space_s) + 4;
        container.addView(row, lp);
        return row;
    }

    /** Un indicateur clé. value null = masqué (« < 5 »), sans la taille du groupe. */
    private void kpi(LinearLayout row, int icon, int colorRes, String label, String value, String caption) {
        View card = getLayoutInflater().inflate(R.layout.item_stats_kpi, row, false);
        int color = ContextCompat.getColor(this, colorRes);
        ImageView iv = card.findViewById(R.id.kpiIcon);
        iv.setImageResource(icon);
        iv.setImageTintList(ColorStateList.valueOf(color));
        card.findViewById(R.id.kpiIconBg).setBackgroundTintList(ColorStateList.valueOf(ColorUtils.setAlphaComponent(color, 30)));
        ((TextView) card.findViewById(R.id.kpiLabel)).setText(label);
        TextView tv = card.findViewById(R.id.kpiValue);
        TextView cap = card.findViewById(R.id.kpiCaption);
        if (value == null) {
            tv.setText(R.string.bo_stats_masked);
            tv.setTextColor(ContextCompat.getColor(this, R.color.text_hint));
            cap.setText(R.string.bo_stats_masked_short);   // la taille du groupe trahirait le chiffre
        } else {
            tv.setText(value);
            cap.setText(caption);
            cap.setVisibility(caption == null ? View.GONE : View.VISIBLE);
        }
        card.setContentDescription(label + " : " + tv.getText());
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) card.getLayoutParams();
        if (row.getChildCount() > 0) lp.setMarginStart(getResources().getDimensionPixelSize(R.dimen.space_s) + 4);
        row.addView(card, lp);
    }

    private String note(String avg) {
        return avg == null ? null : avg + "/5";
    }

    private String groupe(int groupSize) {
        return getString(R.string.bo_stats_group_fmt, String.valueOf(groupSize));
    }

    /** Carte de section ; renvoie son contenu. */
    private LinearLayout carte(int title, int subtitle) {
        View card = getLayoutInflater().inflate(R.layout.item_stats_card, container, false);
        ((TextView) card.findViewById(R.id.cardTitle)).setText(title);
        ((TextView) card.findViewById(R.id.cardSubtitle)).setText(subtitle);
        container.addView(card);
        return card.findViewById(R.id.cardBody);
    }

    private void barre(LinearLayout parent, String label, String value, int n, int max) {
        View row = getLayoutInflater().inflate(R.layout.item_bar_row, parent, false);
        ((TextView) row.findViewById(R.id.barLabel)).setText(label);
        ((TextView) row.findViewById(R.id.barValue)).setText(value);
        poids(row.findViewById(R.id.barFill), n);
        poids(row.findViewById(R.id.barRest), Math.max(0, max - n));
        row.setContentDescription(label + " : " + value);
        parent.addView(row);
    }

    private static void poids(View v, int w) {
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) v.getLayoutParams();
        lp.weight = w;
        v.setLayoutParams(lp);
    }

    private void texte(LinearLayout parent, String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextAppearance(R.style.TextAppearance_Chifaa_Caption);
        parent.addView(tv);
    }
}
