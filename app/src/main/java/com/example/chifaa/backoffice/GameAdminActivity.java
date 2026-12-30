package com.example.chifaa.backoffice;

import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.example.chifaa.R;
import com.example.chifaa.network.Async;
import com.example.chifaa.database.BackofficeDataDao;
import com.example.chifaa.utils.UiUtils;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.util.List;
import java.util.Locale;

/**
 * Équipe contenu — MODULES DU JEU (section 2 : « fiches, modules du jeu »).
 * Activer / désactiver un module : un module désactivé n'apparaît plus dans le jeu
 * des utilisatrices (les parties déjà jouées sont conservées).
 * Chiffres AGRÉGÉS seulement, et masqués sous 5 joueuses (même règle que B7).
 */
public class GameAdminActivity extends StaffBaseActivity {

    private BackofficeDataDao dao;
    private LinearLayout container;

    @Override
    protected boolean isAllowed(String role) {
        return StaffRoles.canManageGame(role);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_bo_scroll);
        UiUtils.setupHeader(this, 0, R.string.game_admin_title, R.string.game_admin_subtitle);
        dao = new BackofficeDataDao(this);
        container = findViewById(R.id.container);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!staffSession.isValid()) return;
        rafraichir();
    }

    private void rafraichir() {
        Async.run(this, dao::modules, this::afficher);
    }

    private void afficher(List<BackofficeDataDao.ModuleStats> modules) {
        container.removeAllViews();
        for (final BackofficeDataDao.ModuleStats m : modules) {
            View card = getLayoutInflater().inflate(R.layout.item_game_admin, container, false);
            ((TextView) card.findViewById(R.id.tvId)).setText(m.moduleId + " · " + m.topic);
            ((TextView) card.findViewById(R.id.tvTitle)).setText(m.title);
            ((TextView) card.findViewById(R.id.tvStats)).setText(stats(m));
            schemaScores(card, m);
            MaterialSwitch sw = card.findViewById(R.id.swActive);
            sw.setChecked(m.active);
            sw.setContentDescription(getString(R.string.game_admin_active));
            sw.setOnCheckedChangeListener((b, checked) -> {
                if (!sessionOk()) return;
                // Le serveur trace la modification ; la copie hors ligne des modules est resynchronisée
                Async.exec(this, () -> dao.setModuleActive(m.moduleId, checked), this::rafraichir, e -> {
                    rafraichir();   // état réel du module
                    return false;
                });
            });
            container.addView(card);
        }
    }

    private String stats(BackofficeDataDao.ModuleStats m) {
        String state = getString(m.active ? R.string.game_admin_on : R.string.game_admin_off);
        // Moins de 5 joueuses : le serveur ne renvoie aucun chiffre (règle B7)
        if (!m.statsShown || m.players < DashboardRules.MIN_GROUP) {
            return state + "\n" + getString(R.string.game_admin_small_fmt, DashboardRules.MIN_GROUP);
        }
        return state + " · " + getString(R.string.game_admin_players_fmt, m.players, m.completed);
    }

    /**
     * Schéma des scores moyens (sur 100) : une barre « avant », une barre « après », et le
     * gain en points. Masqué sous 5 joueuses, comme les chiffres.
     */
    private void schemaScores(View card, BackofficeDataDao.ModuleStats m) {
        LinearLayout chart = card.findViewById(R.id.scoreChart);
        TextView gain = card.findViewById(R.id.tvGain);
        chart.removeAllViews();
        boolean shown = m.statsShown && m.players >= DashboardRules.MIN_GROUP && m.avgPre != null && m.avgPost != null;
        chart.setVisibility(shown ? View.VISIBLE : View.GONE);
        gain.setVisibility(shown ? View.VISIBLE : View.GONE);
        if (!shown) return;
        barre(chart, getString(R.string.game_admin_before), m.avgPre, R.color.brand_plum_light);
        barre(chart, getString(R.string.game_admin_after), m.avgPost, R.color.brand_raspberry);
        long delta = Math.round(m.avgPost - m.avgPre);
        gain.setText(delta >= 0 ? getString(R.string.game_admin_gain_fmt, delta)
                : getString(R.string.game_admin_loss_fmt, -delta));
        int color = androidx.core.content.ContextCompat.getColor(this, delta >= 0 ? R.color.state_success : R.color.state_warning);
        gain.setTextColor(color);
    }

    private void barre(LinearLayout parent, String label, double score, int colorRes) {
        View row = getLayoutInflater().inflate(R.layout.item_bar_row, parent, false);
        int value = (int) Math.round(Math.max(0, Math.min(100, score)));
        ((TextView) row.findViewById(R.id.barLabel)).setText(label);
        ((TextView) row.findViewById(R.id.barValue)).setText(getString(R.string.game_admin_score_fmt, value));
        View fill = row.findViewById(R.id.barFill);
        fill.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                androidx.core.content.ContextCompat.getColor(this, colorRes)));
        poids(fill, value);
        poids(row.findViewById(R.id.barRest), 100 - value);
        row.setContentDescription(label + " : " + value + " / 100");
        parent.addView(row);
    }

    private static void poids(View v, int w) {
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) v.getLayoutParams();
        lp.weight = w;
        v.setLayoutParams(lp);
    }
}
