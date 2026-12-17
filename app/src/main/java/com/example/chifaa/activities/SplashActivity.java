package com.example.chifaa.activities;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.animation.Animation;
import android.view.animation.AnimationUtils;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.example.chifaa.R;
import com.example.chifaa.database.DatabaseHelper;
import com.example.chifaa.dataset.DemoDataLoader;
import com.example.chifaa.utils.SessionManager;

/**
 * Écran de démarrage :
 *  1. affiche le logo avec une animation ;
 *  2. crée/ouvre la base SQLite (les 23 tables sont créées au tout premier lancement)
 *     et charge automatiquement le jeu de données fictif s'il n'est pas encore là (étape 10),
 *     en arrière-plan pour ne pas bloquer l'affichage ;
 *  3. redirige vers l'espace connecté, l'onboarding (première fois) ou l'accueil.
 */
@SuppressLint("CustomSplashScreen")
public class SplashActivity extends AppCompatActivity {

    private static final String TAG = "CHIFAA";
    private static final long SPLASH_DELAY_MS = 1800;

    private final Handler handler = new Handler(Looper.getMainLooper());
    /** Vrai une fois l'écran détruit : la préparation en arrière-plan ne doit plus rien ouvrir. */
    private volatile boolean destroyed;
    private final Runnable goNext = new Runnable() {
        @Override
        public void run() {
            ouvrirEcranSuivant();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);

        // Version affichée en bas de l'écran
        TextView tvVersion = findViewById(R.id.tvVersion);
        tvVersion.setText(getString(R.string.version_label, lireVersion()));

        // Animations
        View logo = findViewById(R.id.logoContainer);
        Animation logoAnim = AnimationUtils.loadAnimation(this, R.anim.splash_logo);
        logo.startAnimation(logoAnim);

        // Une animation par vue (une même instance ne doit pas être partagée)
        Animation nameAnim = AnimationUtils.loadAnimation(this, R.anim.fade_in_up);
        findViewById(R.id.tvAppName).startAnimation(nameAnim);

        Animation taglineAnim = AnimationUtils.loadAnimation(this, R.anim.fade_in_up);
        taglineAnim.setStartOffset(500);
        findViewById(R.id.tvTagline).startAnimation(taglineAnim);

        // Base + jeu de données fictif en arrière-plan ; on passe à la suite quand
        // la base est prête ET que l'animation a duré au moins SPLASH_DELAY_MS
        final long start = System.currentTimeMillis();
        new Thread(() -> {
            initialiserBase();
            new DemoDataLoader(getApplicationContext()).ensureLoaded();
            long remaining = SPLASH_DELAY_MS - (System.currentTimeMillis() - start);
            if (!destroyed) handler.postDelayed(goNext, Math.max(0, remaining));
        }).start();
    }

    /** Lit la version de l'application (versionName du build.gradle). */
    private String lireVersion() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "1.0";
        }
    }

    private void initialiserBase() {
        try {
            DatabaseHelper db = DatabaseHelper.getInstance(this);
            int nbTables = db.countTables();
            Log.i(TAG, "Base SQLite prête : " + nbTables + " tables");
        } catch (Exception e) {
            Log.e(TAG, "Erreur à la création de la base", e);
        }
    }

    private void ouvrirEcranSuivant() {
        SessionManager session = new SessionManager(this);
        Intent intent;
        if (session.isLoggedIn()) {
            intent = new Intent(this, HomeActivity.class);        // déjà connectée
        } else if (session.isOnboardingDone()) {
            intent = new Intent(this, WelcomeActivity.class);
        } else {
            intent = new Intent(this, OnboardingActivity.class);
        }
        startActivity(intent);
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish(); // on ne revient pas sur le splash avec le bouton retour
    }

    @Override
    protected void onDestroy() {
        // Si l'utilisatrice quitte pendant le splash, on annule la redirection
        destroyed = true;
        handler.removeCallbacks(goNext);
        super.onDestroy();
    }
}
