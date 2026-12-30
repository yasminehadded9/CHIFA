package com.example.chifaa.utils;

import androidx.core.content.ContextCompat;
import com.example.chifaa.database.DirectoryDao;
import com.example.chifaa.network.CatalogSync;
import com.google.android.material.badge.BadgeDrawable;
import android.content.Intent;
import android.view.MenuItem;

import androidx.appcompat.app.AppCompatActivity;

import com.example.chifaa.R;
import com.example.chifaa.activities.ChatActivity;
import com.example.chifaa.activities.DirectoryActivity;
import com.example.chifaa.activities.HealthActivity;
import com.example.chifaa.activities.HomeActivity;
import com.example.chifaa.activities.MyDataActivity;
import com.example.chifaa.activities.ProfileActivity;
import com.example.chifaa.database.HealthDao;
import com.example.chifaa.network.Async;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * Barre du bas de l'espace utilisatrice : Accueil, Compagnon, Santé, Annuaire, Moi.
 *  - Un écran déjà ouvert est ramené au premier plan (pas de doublon dans la pile) ;
 *  - Accueil vide la pile au-dessus de lui ;
 *  - Santé sans consentement santé : on explique, sans ouvrir l'écran
 *    (même règle qu'ailleurs : aucune lecture de données de santé sans consentement).
 */
public final class BottomNav {

    private BottomNav() { }

    /** À appeler dans onCreate, après setContentView. */
    public static void setup(final AppCompatActivity activity, final int currentItem) {
        BottomNavigationView nav = activity.findViewById(R.id.bottomNav);
        if (nav == null) return;
        nav.getMenu().findItem(currentItem).setChecked(true);
        nav.setOnItemSelectedListener((MenuItem item) -> {
            int id = item.getItemId();
            if (id == currentItem) return true;
            ouvrir(activity, id);
            return false;   // l'onglet actif change avec l'écran affiché, pas avant
        });
        nav.setOnItemReselectedListener(item -> { });
    }

    /** À appeler dans onResume : l'écran ramené au premier plan remet son onglet en surbrillance. */
    public static void select(AppCompatActivity activity, int currentItem) {
        BottomNavigationView nav = activity.findViewById(R.id.bottomNav);
        if (nav != null) nav.getMenu().findItem(currentItem).setChecked(true);
        refreshBadges(activity);
    }

    /**
     * Pastille numérique sur l'onglet Annuaire : services arrivés depuis la dernière ouverture
     * de l'annuaire (calcul local sur la copie hors ligne, rien n'est envoyé au serveur).
     */
    public static void refreshBadges(AppCompatActivity activity) {
        BottomNavigationView nav = activity.findViewById(R.id.bottomNav);
        String pid = new SessionManager(activity).getUserPid();
        if (nav == null || pid == null) return;
        int n = 0;
        if (CatalogSync.lastSync(activity) > 0) {   // pas de point de départ avant la 1re synchronisation
            n = new NewsTracker(activity, pid).newOrganisations(new DirectoryDao(activity).allIds());
        }
        if (n > 0) {
            BadgeDrawable badge = nav.getOrCreateBadge(R.id.nav_directory);
            badge.setBackgroundColor(ContextCompat.getColor(activity, R.color.brand_raspberry));
            badge.setBadgeTextColor(ContextCompat.getColor(activity, R.color.white));
            badge.setMaxCharacterCount(2);
            badge.setNumber(n);
            badge.setVisible(true);
        } else {
            nav.removeBadge(R.id.nav_directory);
        }
    }

    private static void ouvrir(final AppCompatActivity a, int id) {
        Class<?> target;
        if (id == R.id.nav_home) target = HomeActivity.class;
        else if (id == R.id.nav_companion) target = ChatActivity.class;
        else if (id == R.id.nav_directory) target = DirectoryActivity.class;
        else if (id == R.id.nav_me) target = ProfileActivity.class;
        else {
            // Santé : le SERVEUR dit si le consentement santé est actif
            Async.run(a, () -> new HealthDao(a).hasHealthConsent(), consent -> {
                if (consent) {
                    demarrer(a, HealthActivity.class);
                } else {
                    new MaterialAlertDialogBuilder(a)
                            .setIcon(R.drawable.ic_lock)
                            .setTitle(R.string.health_no_consent_title)
                            .setMessage(R.string.nav_health_no_consent)
                            .setNegativeButton(R.string.cancel, null)
                            .setPositiveButton(R.string.nav_manage_consents,
                                    (d, w) -> a.startActivity(new Intent(a, MyDataActivity.class)))
                            .show();
                }
            });
            return;
        }
        demarrer(a, target);
    }

    private static void demarrer(AppCompatActivity a, Class<?> target) {
        Intent intent = new Intent(a, target);
        intent.addFlags(target == HomeActivity.class
                ? Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP
                : Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        a.startActivity(intent);
        a.overridePendingTransition(0, 0);
    }
}
