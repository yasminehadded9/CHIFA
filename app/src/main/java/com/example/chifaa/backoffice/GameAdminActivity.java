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
        String line = getString(R.string.game_admin_players_fmt, m.players, m.completed);
        if (m.avgPre != null && m.avgPost != null) {
            line += "\n" + getString(R.string.game_admin_scores_fmt,
                    String.format(Locale.ROOT, "%.0f", m.avgPre), String.format(Locale.ROOT, "%.0f", m.avgPost));
        }
        return state + "\n" + line;
    }
}
