package com.example.chifaa;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AutoCompleteTextView;
import android.widget.EditText;
import android.widget.TextView;

import androidx.test.espresso.IdlingRegistry;
import androidx.test.espresso.IdlingResource;
import androidx.test.espresso.UiController;
import androidx.test.espresso.ViewAction;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.chifaa.database.AccountDao;
import com.example.chifaa.database.HealthDao;
import com.example.chifaa.dataset.DemoDataset;
import com.example.chifaa.models.SignupData;
import com.example.chifaa.network.Async;
import com.example.chifaa.utils.AppConstants;
import com.example.chifaa.utils.DateUtils;

import org.hamcrest.Matcher;
import org.hamcrest.Matchers;


import java.util.regex.Pattern;

/**
 * Outils partagés par les tests d'interface.
 *
 * PRÉREQUIS : le serveur CHIFAA tourne (docker compose up) et l'appli a été compilée avec
 * son certificat (copié automatiquement dans app/src/main/assets). Les codes SMS sont
 * simulés : le serveur les renvoie et l'appli les affiche, les tests les lisent à l'écran.
 *
 * Les écrans de CHIFAA défilent (formulaires longs) : plutôt que de dépendre de la taille
 * de l'écran de l'émulateur, on agit directement sur les vues (clic, saisie, choix dans
 * une liste déroulante). Ce sont les MÊMES méthodes que celles appelées par un vrai toucher.
 */
public final class TestHelpers {

    private TestHelpers() { }

    public static Context context() {
        return InstrumentationRegistry.getInstrumentation().getTargetContext();
    }

    /** Clic sans exiger que la vue soit visible à l'écran (formulaires qui défilent). */
    // ================================================================ Mode démonstration

    /**
     * Pause après chaque action (clic, saisie, choix), pour suivre les tests à l'œil, par
     * exemple devant le jury. 0 = vitesse normale des tests.
     * Se règle aussi au lancement, sans modifier le code : argument d'instrumentation
     * « demoPauseMs » (Run › Edit Configurations › Instrumentation arguments : demoPauseMs = 1500).
     */
    public static final long DEMO_PAUSE_MS = 1500;

    private static long demoPause() {
        try {
            String arg = androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("demoPauseMs");
            if (arg != null) return Long.parseLong(arg.trim());
        } catch (Exception ignored) {
            // argument absent ou invalide : valeur par défaut
        }
        return DEMO_PAUSE_MS;
    }

    /** Laisse l'écran se mettre à jour, puis attend la pause de démonstration. */
    static void pause(UiController ui) {
        ui.loopMainThreadUntilIdle();
        long ms = demoPause();
        if (ms > 0) ui.loopMainThreadForAtLeast(ms);
    }

    public static ViewAction forceClick() {
        return new ViewAction() {
            @Override public Matcher<View> getConstraints() { return Matchers.any(View.class); }
            @Override public String getDescription() { return "clic direct"; }
            @Override public void perform(UiController ui, View view) {
                view.performClick();
                pause(ui);
            }
        };
    }

    /** Saisie de texte dans un champ, même hors écran. */
    public static ViewAction setText(final String text) {
        return new ViewAction() {
            @Override public Matcher<View> getConstraints() { return Matchers.any(View.class); }
            @Override public String getDescription() { return "saisie : " + text; }
            @Override public void perform(UiController ui, View view) {
                ((EditText) view).setText(text);
                pause(ui);
            }
        };
    }

    /** Choix de l'élément n° position d'une liste déroulante (comme un toucher dans la liste). */
    public static ViewAction chooseItem(final int position) {
        return new ViewAction() {
            @Override public Matcher<View> getConstraints() { return Matchers.any(View.class); }
            @Override public String getDescription() { return "choix n° " + position; }
            @Override public void perform(UiController ui, View view) {
                AutoCompleteTextView ac = (AutoCompleteTextView) view;
                Object item = ac.getAdapter().getItem(position);
                ac.setText(item.toString(), false);
                ac.getOnItemClickListener().onItemClick(null, view, position, position);
                pause(ui);
            }
        };
    }

    /** Clic sur l'enfant n° index d'un conteneur (humeur, ligne d'effet…). */
    public static ViewAction clickChild(final int index) {
        return new ViewAction() {
            @Override public Matcher<View> getConstraints() { return Matchers.any(View.class); }
            @Override public String getDescription() { return "clic sur l'enfant " + index; }
            @Override public void perform(UiController ui, View view) {
                ((ViewGroup) view).getChildAt(index).performClick();
                pause(ui);
            }
        };
    }

    /** Lit le code à 6 chiffres affiché dans un SMS simulé. */
    public static ViewAction readCode(final String[] out) {
        return new ViewAction() {
            @Override public Matcher<View> getConstraints() { return Matchers.any(View.class); }
            @Override public String getDescription() { return "lecture du code"; }
            @Override public void perform(UiController ui, View view) {
                java.util.regex.Matcher m = Pattern.compile("\\d{6}").matcher(((TextView) view).getText());
                out[0] = m.find() ? m.group() : null;
            }
        };
    }

    /** Lit le message d'erreur d'un champ (TextInputLayout). */
    public static ViewAction readError(final CharSequence[] out) {
        return new ViewAction() {
            @Override public Matcher<View> getConstraints() { return Matchers.any(View.class); }
            @Override public String getDescription() { return "lecture de l'erreur"; }
            @Override public void perform(UiController ui, View view) {
                out[0] = ((com.google.android.material.textfield.TextInputLayout) view).getError();
            }
        };
    }

    // ================================================================ Serveur API

    /**
     * Espresso attend la fin des appels à l'API (fil de fond + affichage du résultat).
     * À enregistrer dans @Before, et à retirer dans @After.
     */
    public static final IdlingResource API = new IdlingResource() {
        private volatile ResourceCallback callback;
        @Override public String getName() { return "API CHIFAA"; }
        @Override public boolean isIdleNow() {
            boolean idle = Async.isIdle();
            // Espresso exige d'être prévenu à chaque fois que la ressource redevient libre
            ResourceCallback c = callback;
            if (idle && c != null) c.onTransitionToIdle();
            return idle;
        }
        @Override public void registerIdleTransitionCallback(ResourceCallback cb) {
            callback = cb;
            Async.setIdleListener(() -> { ResourceCallback c = callback; if (c != null) c.onTransitionToIdle(); });
        }
    };

    public static void attendreLApi() {
        IdlingRegistry.getInstance().register(API);
    }

    public static void libererLApi() {
        IdlingRegistry.getInstance().unregister(API);
        Async.setIdleListener(null);
    }

    /**
     * Numéro de test aléatoire (préfixe 2, jamais un numéro fictif 3999…).
     * Le serveur refuse un numéro déjà inscrit : la probabilité de collision est négligeable.
     */
    public static String uniquePhone() {
        return "2" + String.format(java.util.Locale.US, "%07d", new java.util.Random().nextInt(10_000_000));
    }

    /** Inscription directe par l'API (consentement service seul, sauf options). */
    public static String inscrire(boolean health, boolean survey) {
        SignupData d = new SignupData();
        d.ageConfirmed18plus = true;
        d.serviceConsentAt = DateUtils.nowUtc();
        if (health) d.healthConsentAt = DateUtils.nowUtc();
        if (survey) d.surveyConsentAt = DateUtils.nowUtc();
        d.ageBand = "40–49";
        d.governorate = AppConstants.GOVERNORATE_CODES[0];
        d.preferredLanguage = "French";
        d.phone = uniquePhone();
        AccountDao dao = new AccountDao(context());
        AccountDao.Challenge c = dao.requestCode(d.phone, "signup");
        return dao.signup(d, c.id, c.simulatedCode);   // code SMS simulé renvoyé par le serveur
    }

    /**
     * Connexion d'une utilisatrice fictive AVEC consentement santé (jeu de données chargé
     * par le serveur au premier démarrage). Renvoie son pseudonyme.
     */
    public static String demoUserWithHealthConsent() {
        AccountDao accounts = new AccountDao(context());
        HealthDao health = new HealthDao(context());
        for (int i = 1; i <= DemoDataset.USERS; i++) {
            AccountDao.Challenge c;
            try {
                c = accounts.requestCode(DemoDataset.phoneOf(i), "login");
            } catch (com.example.chifaa.network.ApiException e) {
                // Un code par numéro toutes les 30 s : le test précédent vient d'utiliser ce numéro
                if (e.is("resend_too_soon")) continue;
                throw e;
            }
            String pid = accounts.login(c.id, c.simulatedCode);
            if (health.hasHealthConsent()) return pid;
            accounts.logout();
        }
        throw new IllegalStateException("Aucune utilisatrice fictive avec consentement santé : le serveur est-il lancé ?");
    }
}
