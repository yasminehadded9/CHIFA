package com.example.chifaa.activities;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.chifaa.R;
import com.example.chifaa.utils.BottomNav;
import com.example.chifaa.adapters.DashboardAdapter;
import com.example.chifaa.database.AccountDao;
import com.example.chifaa.database.AppointmentDao;
import com.example.chifaa.database.HealthDao;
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
public class HomeActivity extends AppCompatActivity implements DashboardAdapter.OnTileClickListener {

    public static final String EXTRA_NEW_ACCOUNT = "new_account";

    private SessionManager session;
    private AccountDao dao;
    private String userPid;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_home);
        BottomNav.setup(this, R.id.nav_home);   // barre du bas

        session = new SessionManager(this);
        dao = new AccountDao(this);
        userPid = session.getUserPid();

        // Sécurité : session absente ou compte introuvable -> retour à l'accueil
        if (userPid == null || !dao.userExists(userPid)) {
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
        afficherSalutation();
        afficherAujourdhui();
        afficherTuiles();
    }

    private void afficherSalutation() {
        String name = dao.getDisplayName(userPid);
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
    private void afficherTuiles() {
        List<DashboardTile> tiles = new ArrayList<>();
        tiles.add(new DashboardTile(DashboardTile.LIBRARY, R.drawable.ic_book,
                R.string.dash_library, R.string.dash_library_sub, R.color.brand_plum, true));
        tiles.add(new DashboardTile(DashboardTile.WELLBEING, R.drawable.ic_leaf,
                R.string.dash_wellbeing, R.string.dash_wellbeing_sub, R.color.brand_teal, true));
        tiles.add(new DashboardTile(DashboardTile.GAME, R.drawable.ic_school,
                R.string.dash_game, R.string.dash_game_sub, R.color.brand_raspberry, true));
        // M9 : l'enquête n'apparaît QUE si le consentement "Survey" est donné
        if (dao.hasConsent(userPid, AppConstants.CONSENT_SURVEY)) {
            tiles.add(new DashboardTile(DashboardTile.SURVEY, R.drawable.ic_poll,
                    R.string.dash_survey, R.string.dash_survey_sub, R.color.brand_teal, true));
        }
        tiles.add(new DashboardTile(DashboardTile.MY_DATA, R.drawable.ic_lock,
                R.string.dash_my_data, R.string.dash_my_data_sub, R.color.brand_amber, true));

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
                    session.logout();
                    Intent intent = new Intent(HomeActivity.this, WelcomeActivity.class);
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(intent);
                    finish();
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
    private void afficherAujourdhui() {
        boolean health = new HealthDao(this).hasHealthConsent(userPid);
        findViewById(R.id.rowCheckin).setVisibility(health ? View.VISIBLE : View.GONE);
        findViewById(R.id.rowAppointment).setVisibility(health ? View.VISIBLE : View.GONE);
        if (!health) return;

        // Bilan du jour (date locale)
        Checkin todayCheckin = new HealthDao(this).getCheckinOn(userPid, DateUtils.todayUtc());   // même convention que le bilan (UTC)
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
        Appointment next = new AppointmentDao(this).next(userPid);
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
        AppointmentDialog.show(this, userPid, this::afficherAujourdhui);
    }

    /** Toucher le prochain rendez-vous : le supprimer (rendez-vous annulé ou passé). */
    public void gererRendezVous(View v) {
        final Appointment next = new AppointmentDao(this).next(userPid);
        if (next == null) {
            ajouterRendezVous(v);
            return;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.appointment_delete_title)
                .setMessage(getString(R.string.appointment_delete_message_fmt, LabelUtils.appointment(next.at)))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.appointment_delete, (d, w) -> {
                    new AppointmentDao(this).delete(userPid, next.appointmentId);
                    afficherAujourdhui();
                })
                .show();
    }
}
