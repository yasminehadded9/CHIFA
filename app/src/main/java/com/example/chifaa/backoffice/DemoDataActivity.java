package com.example.chifaa.backoffice;

import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.example.chifaa.R;
import com.example.chifaa.database.BackofficeDataDao;
import com.example.chifaa.network.Async;
import com.example.chifaa.utils.UiUtils;

import java.util.Map;

/**
 * Étape 10 — Volumes du jeu de données fictif (administrateur uniquement).
 *
 * Le jeu de données (graine fixe 20261126, reproductible) est chargé par le SERVEUR dans
 * PostgreSQL au premier démarrage (server/src/seed.js). Cet écran lit les volumes auprès de
 * l'API et les compare aux objectifs du cahier des charges (section 7) :
 * au moins 200 utilisatrices fictives, 50 fiches, 30 services et 500 messages.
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
        // Le chargement se fait côté serveur : pas de bouton de chargement dans l'appli
        findViewById(R.id.btnLoad).setVisibility(View.GONE);
        findViewById(R.id.progress).setVisibility(View.GONE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!staffSession.isValid()) return;
        Async.run(this, () -> new BackofficeDataDao(this).datasetCounts(), this::afficher);
    }

    private void afficher(Map<String, Integer> counts) {
        LinearLayout rows = findViewById(R.id.countRows);
        rows.removeAllViews();
        int users = valeur(counts, "users"), kb = valeur(counts, "kb_items"),
                orgs = valeur(counts, "organisations"), messages = valeur(counts, "messages");
        ligne(rows, R.string.bo_ds_users, users, TARGET_USERS);
        ligne(rows, R.string.bo_ds_kb, kb, TARGET_KB);
        ligne(rows, R.string.bo_ds_orgs, orgs, TARGET_ORGS);
        ligne(rows, R.string.bo_ds_messages, messages, TARGET_MESSAGES);

        boolean loaded = users >= TARGET_USERS && kb >= TARGET_KB && orgs >= TARGET_ORGS && messages >= TARGET_MESSAGES;
        TextView state = findViewById(R.id.tvState);
        state.setText(loaded ? R.string.bo_ds_loaded : R.string.bo_ds_not_loaded);
        state.setTextColor(ContextCompat.getColor(this, loaded ? R.color.state_success : R.color.state_warning));
    }

    private static int valeur(Map<String, Integer> counts, String key) {
        Integer v = counts.get(key);
        return v == null ? 0 : v;
    }

    private void ligne(LinearLayout parent, int labelRes, int value, int target) {
        View row = getLayoutInflater().inflate(R.layout.item_stat_row, parent, false);
        ((TextView) row.findViewById(R.id.tvLabel)).setText(labelRes);
        TextView tv = row.findViewById(R.id.tvValue);
        tv.setText(getString(R.string.bo_ds_value_fmt, value, target));
        tv.setTextColor(ContextCompat.getColor(this, value >= target ? R.color.state_success : R.color.text_secondary));
        parent.addView(row);
    }

    /** android:onClick du bouton (masqué) : le jeu de données est chargé par le serveur. */
    public void charger(View v) {
        // rien à faire côté appli
    }
}
