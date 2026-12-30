package com.example.chifaa.activities;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.chifaa.R;
import com.example.chifaa.utils.ChifaaActivity;
import com.example.chifaa.utils.BottomNav;
import com.example.chifaa.adapters.DashboardAdapter;
import com.example.chifaa.database.AccountDao;
import com.example.chifaa.models.UserProfile;
import com.example.chifaa.network.Async;
import com.example.chifaa.database.AppointmentDao;
import com.example.chifaa.database.HealthDao;
import com.example.chifaa.database.KbDao;
import com.example.chifaa.database.MyDataDao;
import com.example.chifaa.network.CatalogSync;
import com.example.chifaa.network.ApiException;
import com.example.chifaa.utils.NewsTracker;
import com.example.chifaa.utils.ReadHistory;
import com.example.chifaa.models.Appointment;
import com.example.chifaa.models.Checkin;
import com.example.chifaa.models.DashboardTile;
import com.example.chifaa.utils.AppConstants;
import com.example.chifaa.utils.AppointmentDialog;
import com.example.chifaa.utils.DateUtils;
import com.example.chifaa.utils.HelpSheet;
import com.example.chifaa.utils.LabelUtils;
import com.example.chifaa.utils.MoodPicker;
import com.example.chifaa.utils.SessionManager;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Tableau de bord : point d'entrée vers tous les modules.
 * La tuile "Espace santé" n'apparaît QUE si le consentement santé est donné (règle M3).
 */
public class HomeActivity extends ChifaaActivity implements DashboardAdapter.OnTileClickListener {

    public static final String EXTRA_NEW_ACCOUNT = "new_account";

    private SessionManager session;
    private String userPid;

    /** Tout ce qu'affiche l'accueil, chargé en un passage auprès de l'API. */
    private static class Etat {
        UserProfile profile;
        boolean health;
        Checkin todayCheckin;
        Appointment next;
        int newKb;              // fiches arrivées depuis la dernière visite, pas encore lues
        int answeredRequests;   // demandes auxquelles l'équipe a répondu
        boolean offline;        // serveur injoignable : seule la copie locale du catalogue est lue
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_home);
        BottomNav.setup(this, R.id.nav_home);   // barre du bas

        session = new SessionManager(this);
        userPid = session.getUserPid();

        // Sécurité : pas de session -> retour à l'accueil (un compte supprimé est refusé par le serveur)
        if (!session.isLoggedIn()) {
            session.logout();
            ouvrirAccueil();
            return;
        }

        if (getIntent().getBooleanExtra(EXTRA_NEW_ACCOUNT, false)) {
            findViewById(R.id.bannerNewAccount).setVisibility(View.VISIBLE);
        }

        // Date du jour, dans la langue de l'interface
        String today = DateFormat.getDateInstance(DateFormat.FULL).format(new Date());
        ((TextView) findViewById(R.id.tvDate)).setText(today);
    }

    /** Rafraîchi à chaque retour (ex. après modification du profil). */
    @Override
    protected void onResume() {
        super.onResume();
        BottomNav.select(this, R.id.nav_home);
        if (userPid == null) return;
        charger();
    }

    /** Profil, consentements, bilan du jour et prochain rendez-vous (hors du fil d'affichage). */
    private void charger() {
        Async.run(this, () -> {
            Etat e = new Etat();
            try {
                e.profile = new AccountDao(this).getProfile();
            } catch (ApiException x) {
                if (!x.isNetwork()) throw x;
                // Hors connexion : profil et consentements inconnus, on n'affiche que ce qui marche sans serveur
                e.offline = true;
                e.profile = new UserProfile();
            }
            e.health = e.profile.givenConsents.contains(AppConstants.CONSENT_HEALTH);
            if (e.health) {
                e.todayCheckin = new HealthDao(this).getCheckinOn(DateUtils.todayUtc());   // même convention que le bilan (UTC)
                e.next = new AppointmentDao(this).next();
            }
            compterNouveautes(e);
            return e;
        }, e -> {
            afficherSalutation(e.profile.displayName);
            afficherAujourdhui(e);
            afficherTuiles(e.profile.givenConsents.contains(AppConstants.CONSENT_SURVEY), e);
            BottomNav.refreshBadges(this);   // la copie hors ligne vient peut-être d'être mise à jour
        });
    }

    /**
     * Pastilles « nouveau » (hors du fil d'affichage) : la copie hors ligne est d'abord remise
     * à jour (rapide si rien n'a changé), puis comparée à ce que l'utilisatrice a déjà vu.
     * Hors ligne, on compare simplement avec la dernière copie reçue.
     */
    private void compterNouveautes(Etat e) {
        try {
            CatalogSync.sync(this);
        } catch (RuntimeException offline) {
            // pas de réseau : on garde la copie locale
        }
        NewsTracker news = new NewsTracker(this, userPid);
        if (CatalogSync.lastSync(this) > 0) {
            e.newKb = news.newKb(new KbDao(this).visibleIds(), new ReadHistory(this, userPid).getViewed()).size();
        }
        try {
            e.answeredRequests = news.answeredRequests(new MyDataDao(this).getRequests());
        } catch (RuntimeException offline) {
            e.answeredRequests = 0;
        }
    }

    private void afficherSalutation(String name) {
        TextView tvHello = findViewById(R.id.tvHello);
        TextView tvInitial = findViewById(R.id.tvAvatarInitial);
        View ribbon = findViewById(R.id.ivAvatarRibbon);

        if (name == null) {
            tvHello.setText(R.string.home_hello);
            tvInitial.setVisibility(View.GONE);
            ribbon.setVisibility(View.VISIBLE);
        } else {
            tvHello.setText(getString(R.string.home_hello_name, name));
            tvInitial.setText(name.substring(0, 1).toUpperCase());
            tvInitial.setVisibility(View.VISIBLE);
            ribbon.setVisibility(View.GONE);
        }
    }

    /**
     * Grille réduite : Santé, Annuaire et Profil sont dans la barre du bas.
     * Restent : Bibliothèque, Bien-être, Jeu, Enquête (si consentement), Mes données.
     */
    private void afficherTuiles(boolean surveyConsent, Etat e) {
        List<DashboardTile> tiles = new ArrayList<>();
        // Pastille : nombre de nouvelles fiches validées par l'équipe, pas encore lues
        tiles.add(new DashboardTile(DashboardTile.LIBRARY, R.drawable.ic_book,
                R.string.dash_library, R.string.dash_library_sub, R.color.brand_plum, true).setBadge(e.newKb));
        findViewById(R.id.tvHomeOffline).setVisibility(e.offline ? View.VISIBLE : View.GONE);
        if (e.offline) {
            // Sans serveur : la bibliothèque (copie locale) ; l'annuaire reste dans la barre du bas
            tiles.add(new DashboardTile(DashboardTile.DIRECTORY, R.drawable.ic_place,
                    R.string.nav_directory, R.string.home_offline_directory_sub, R.color.brand_teal, true));
            afficherGrille(tiles);
            return;
        }
        tiles.add(new DashboardTile(DashboardTile.WELLBEING, R.drawable.ic_leaf,
                R.string.dash_wellbeing, R.string.dash_wellbeing_sub, R.color.brand_teal, true));
        tiles.add(new DashboardTile(DashboardTile.GAME, R.drawable.ic_school,
                R.string.dash_game, R.string.dash_game_sub, R.color.brand_raspberry, true));
        // M9 : l'enquête n'apparaît QUE si le consentement "Survey" est donné
        if (surveyConsent) {
            tiles.add(new DashboardTile(DashboardTile.SURVEY, R.drawable.ic_poll,
                    R.string.dash_survey, R.string.dash_survey_sub, R.color.brand_teal, true));
        }
        // Pastille : l'équipe a répondu à une demande (correction, suppression)
        tiles.add(new DashboardTile(DashboardTile.MY_DATA, R.drawable.ic_lock,
                R.string.dash_my_data, R.string.dash_my_data_sub, R.color.brand_amber, true).setBadge(e.answeredRequests));

        afficherGrille(tiles);
    }

    private void afficherGrille(List<DashboardTile> tiles) {
        RecyclerView rv = findViewById(R.id.rvTiles);
        rv.setLayoutManager(new GridLayoutManager(this, 2));
        rv.setAdapter(new DashboardAdapter(tiles, this));
    }

    /** Clic sur une tuile. Les modules non encore développés affichent leur étape. */
    @Override
    public void onTileClick(DashboardTile tile) {
        switch (tile.getId()) {
            case DashboardTile.PROFILE:
                ouvrirProfil(null);
                break;
            case DashboardTile.HEALTH:
                startActivity(new Intent(this, HealthActivity.class));
                break;
            case DashboardTile.LIBRARY:
                startActivity(new Intent(this, LibraryActivity.class));
                break;
            case DashboardTile.DIRECTORY:
                startActivity(new Intent(this, DirectoryActivity.class));
                break;
            case DashboardTile.GAME:
                startActivity(new Intent(this, GameActivity.class));
                break;
            case DashboardTile.SURVEY:
                startActivity(new Intent(this, SurveyActivity.class));
                break;
            case DashboardTile.WELLBEING:
                startActivity(new Intent(this, WellbeingActivity.class));
                break;
            case DashboardTile.MY_DATA:
                startActivity(new Intent(this, MyDataActivity.class));
                break;
            default:
                break;
        }
    }

    /** Avatar ou tuile "Mon profil". */
    /**
     * android:onClick de l'icône de déconnexion du bandeau d'accueil
     * (même confirmation que dans le Profil).
     */
    public void seDeconnecter(View v) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.home_logout_confirm_title)
                .setMessage(R.string.home_logout_confirm_message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.home_logout, (dialog, which) -> {
                    // Session fermée sur le serveur ; hors ligne, elle est au moins effacée du téléphone
                    Async.exec(this, () -> new AccountDao(this).logout(), this::ouvrirAccueil,
                            e -> {
                                session.logout();
                                ouvrirAccueil();
                                return true;
                            });
                })
                .show();
    }

    public void ouvrirProfil(View v) {
        startActivity(new Intent(this, ProfileActivity.class));
    }

    /** Carte "Besoin d'en parler ?". */
    public void ouvrirCompagnon(View v) {
        startActivity(new Intent(this, ChatActivity.class));
    }

    private void ouvrirAccueil() {
        Intent intent = new Intent(this, WelcomeActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    // ============================================================ Carte « Aujourd'hui »

    /** Bilan du jour et prochain rendez-vous : seulement avec le consentement santé. */
    private void afficherAujourdhui(Etat e) {
        boolean health = e.health;
        findViewById(R.id.rowCheckin).setVisibility(health ? View.VISIBLE : View.GONE);
        findViewById(R.id.rowAppointment).setVisibility(health ? View.VISIBLE : View.GONE);
        if (!health) return;

        Checkin todayCheckin = e.todayCheckin;
        TextView tvCheckin = findViewById(R.id.tvTodayCheckin);
        ImageView ivCheckin = findViewById(R.id.ivTodayCheckin);
        View btnCheckin = findViewById(R.id.btnTodayCheckin);
        if (todayCheckin == null) {
            tvCheckin.setText(R.string.today_checkin_todo);
            ivCheckin.setImageResource(R.drawable.ic_heart);
            ivCheckin.setImageTintList(ContextCompat.getColorStateList(this, R.color.brand_raspberry));
            btnCheckin.setVisibility(View.VISIBLE);
        } else {
            int effects = todayCheckin.sideEffects.size();
            String mood = todayCheckin.mood == null ? ""
                    : getResources().getStringArray(R.array.moods)[todayCheckin.mood - 1];
            tvCheckin.setText(getString(R.string.today_checkin_done_fmt, mood,
                    getResources().getQuantityString(R.plurals.today_effects, effects, effects)));
            if (todayCheckin.mood != null) {
                ivCheckin.setImageResource(MoodPicker.ICONS[todayCheckin.mood - 1]);
                ivCheckin.setImageTintList(ContextCompat.getColorStateList(this, MoodPicker.COLORS[todayCheckin.mood - 1]));
            }
            btnCheckin.setVisibility(View.GONE);
        }

        // Prochain rendez-vous
        Appointment next = e.next;
        TextView tvApp = findViewById(R.id.tvTodayAppointment);
        tvApp.setText(next == null ? getString(R.string.today_appointment_none)
                : getString(R.string.today_appointment_fmt, LabelUtils.appointment(next.at),
                next.label == null ? "" : " · " + next.label));
    }

    /** android:onClick « Faire mon bilan ». */
    public void faireBilan(View v) {
        startActivity(new Intent(this, CheckinActivity.class));
    }

    /** android:onClick « Respirer ». */
    public void ouvrirRespiration(View v) {
        startActivity(new Intent(this, BreathingActivity.class));
    }

    /** android:onClick de la pastille « Besoin d'aide ? ». */
    public void ouvrirAide(View v) {
        HelpSheet.show(this);
    }

    /** android:onClick « Ajouter » (rendez-vous). */
    public void ajouterRendezVous(View v) {
        AppointmentDialog.show(this, this::charger);
    }

    /** Toucher le prochain rendez-vous : le supprimer (rendez-vous annulé ou passé). */
    public void gererRendezVous(View v) {
        Async.run(this, () -> new AppointmentDao(this).next(), next -> {
            if (next == null) ajouterRendezVous(v);
            else confirmerSuppression(next);
        });
    }

    private void confirmerSuppression(final Appointment next) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.appointment_delete_title)
                .setMessage(getString(R.string.appointment_delete_message_fmt, LabelUtils.appointment(next.at)))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.appointment_delete, (d, w) ->
                        Async.exec(this, () -> new AppointmentDao(this).delete(next.appointmentId), this::charger))
                .show();
    }
}
