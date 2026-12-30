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
import com.example.chifaa.database.BackofficeDataDao;
import com.example.chifaa.network.Async;
import com.example.chifaa.utils.UiUtils;

import java.util.Map;

/**
 * Jeu de données fictif (administrateur uniquement), en lecture seule.
 *
 * Le jeu de données (graine fixe 20261126, reproductible) est chargé par le SERVEUR dans
 * PostgreSQL au premier démarrage (server/src/seed.js). Cet écran montre :
 *  - l'état (complet ou non) ;
 *  - les 4 volumes demandés, chacun avec sa barre de progression vers l'objectif
 *    (200 utilisatrices, 50 fiches, 30 services, 500 messages) ;
 *  - ce qui est aussi généré (consentements, bilans, alertes, réponses à l'enquête) ;
 *  - trois garanties courtes (aucune personne réelle, reproductible, rien n'est remplacé).
 */
public class DemoDataActivity extends StaffBaseActivity {

    static final int TARGET_USERS = 200, TARGET_KB = 50, TARGET_ORGS = 30, TARGET_MESSAGES = 500;

    @Override
    protected boolean isAllowed(String role) {
        return StaffRoles.canManageAccounts(role);   // administrateur
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_demo_data);
        UiUtils.setupHeader(this, 0, R.string.bo_ds_title, R.string.bo_ds_subtitle);
        afficherGaranties();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!staffSession.isValid()) return;
        Async.run(this, () -> new BackofficeDataDao(this).datasetCounts(), this::afficher);
    }

    private void afficher(Map<String, Integer> counts) {
        int users = valeur(counts, "users"), kb = valeur(counts, "kb_items"),
                orgs = valeur(counts, "organisations"), messages = valeur(counts, "messages");

        // 1. État
        boolean loaded = users >= TARGET_USERS && kb >= TARGET_KB && orgs >= TARGET_ORGS && messages >= TARGET_MESSAGES;
        int color = ContextCompat.getColor(this, loaded ? R.color.state_success : R.color.state_warning);
        ImageView icon = findViewById(R.id.stateIcon);
        icon.setImageResource(loaded ? R.drawable.ic_check_circle : R.drawable.ic_warning);
        icon.setImageTintList(ColorStateList.valueOf(color));
        findViewById(R.id.stateIconBg).setBackgroundTintList(ColorStateList.valueOf(ColorUtils.setAlphaComponent(color, 36)));
        ((TextView) findViewById(R.id.tvState)).setText(loaded ? R.string.bo_ds_loaded : R.string.bo_ds_incomplete);
        ((TextView) findViewById(R.id.tvStateSub)).setText(loaded ? R.string.bo_ds_loaded_sub : R.string.bo_ds_not_loaded);

        // 2. Volumes demandés (2 × 2)
        LinearLayout rows = findViewById(R.id.countRows);
        rows.removeAllViews();
        LinearLayout r1 = rangee(rows), r2 = rangee(rows);
        volume(r1, R.drawable.ic_groups, R.color.brand_plum, R.string.bo_ds_users, users, TARGET_USERS);
        volume(r1, R.drawable.ic_book, R.color.brand_raspberry, R.string.bo_ds_kb, kb, TARGET_KB);
        volume(r2, R.drawable.ic_place, R.color.brand_teal, R.string.bo_ds_orgs, orgs, TARGET_ORGS);
        volume(r2, R.drawable.ic_chat, R.color.brand_amber, R.string.bo_ds_messages, messages, TARGET_MESSAGES);

        // 3. Aussi générés
        LinearLayout also = findViewById(R.id.alsoRows);
        also.removeAllViews();
        ligne(also, R.string.bo_ds_consents, valeur(counts, "consents"));
        ligne(also, R.string.bo_ds_checkins, valeur(counts, "health_checkins"));
        ligne(also, R.string.bo_ds_alerts, valeur(counts, "safety_events"));
        ligne(also, R.string.bo_ds_surveys, valeur(counts, "survey_responses"));
    }

    private LinearLayout rangee(LinearLayout parent) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        if (parent.getChildCount() > 0) lp.topMargin = getResources().getDimensionPixelSize(R.dimen.space_s) + 4;
        parent.addView(row, lp);
        return row;
    }

    private void volume(LinearLayout row, int iconRes, int colorRes, int label, int value, int target) {
        View card = getLayoutInflater().inflate(R.layout.item_dataset_count, row, false);
        int color = ContextCompat.getColor(this, colorRes);
        ImageView iv = card.findViewById(R.id.countIcon);
        iv.setImageResource(iconRes);
        iv.setImageTintList(ColorStateList.valueOf(color));
        card.findViewById(R.id.countIconBg).setBackgroundTintList(ColorStateList.valueOf(ColorUtils.setAlphaComponent(color, 30)));
        ((TextView) card.findViewById(R.id.countValue)).setText(String.valueOf(value));
        ((TextView) card.findViewById(R.id.countLabel)).setText(label);
        boolean ok = value >= target;
        TextView tv = card.findViewById(R.id.countTarget);
        tv.setText(getString(ok ? R.string.bo_ds_target_ok_fmt : R.string.bo_ds_target_fmt, target));
        tv.setTextColor(ContextCompat.getColor(this, ok ? R.color.state_success : R.color.text_hint));
        poids(card.findViewById(R.id.countFill), Math.min(value, target));
        poids(card.findViewById(R.id.countRest), Math.max(0, target - value));
        card.setContentDescription(getString(label) + " : " + value + ", " + tv.getText());
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) card.getLayoutParams();
        if (row.getChildCount() > 0) lp.setMarginStart(getResources().getDimensionPixelSize(R.dimen.space_s) + 4);
        row.addView(card, lp);
    }

    private void ligne(LinearLayout parent, int label, int value) {
        View row = getLayoutInflater().inflate(R.layout.item_legend_row, parent, false);
        row.findViewById(R.id.legendDot).setBackgroundTintList(
                ColorStateList.valueOf(ContextCompat.getColor(this, R.color.brand_rose)));
        ((TextView) row.findViewById(R.id.legendLabel)).setText(label);
        ((TextView) row.findViewById(R.id.legendValue)).setText(String.valueOf(value));
        row.setMinimumHeight(getResources().getDimensionPixelSize(R.dimen.touch_min));
        parent.addView(row);
    }

    /** Trois garanties courtes, chacune avec son icône. */
    private void afficherGaranties() {
        LinearLayout facts = findViewById(R.id.factRows);
        garantie(facts, R.drawable.ic_shield, R.string.bo_ds_fact_fictional);
        garantie(facts, R.drawable.ic_history, R.string.bo_ds_fact_seed);
        garantie(facts, R.drawable.ic_lock, R.string.bo_ds_fact_kept);
    }

    private void garantie(LinearLayout parent, int iconRes, int text) {
        View row = getLayoutInflater().inflate(R.layout.item_home_row, parent, false);
        int color = ContextCompat.getColor(this, R.color.brand_plum);
        ImageView iv = row.findViewById(R.id.rowIcon);
        iv.setImageResource(iconRes);
        iv.setImageTintList(ColorStateList.valueOf(color));
        row.findViewById(R.id.rowIconBg).setBackgroundTintList(ColorStateList.valueOf(ColorUtils.setAlphaComponent(color, 30)));
        ((TextView) row.findViewById(R.id.rowTitle)).setText(text);
        row.findViewById(R.id.rowMeta).setVisibility(View.GONE);
        row.setBackground(null);
        View chevron = ((LinearLayout) row).getChildAt(((LinearLayout) row).getChildCount() - 1);
        chevron.setVisibility(View.GONE);
        parent.addView(row);
    }

    private static void poids(View v, int w) {
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) v.getLayoutParams();
        lp.weight = w;
        v.setLayoutParams(lp);
    }

    private static int valeur(Map<String, Integer> counts, String key) {
        Integer v = counts.get(key);
        return v == null ? 0 : v;
    }
}
