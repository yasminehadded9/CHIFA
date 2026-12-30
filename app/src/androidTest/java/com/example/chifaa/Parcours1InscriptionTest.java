package com.example.chifaa;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.withEffectiveVisibility;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static com.example.chifaa.TestHelpers.chooseItem;
import static com.example.chifaa.TestHelpers.forceClick;
import static com.example.chifaa.TestHelpers.readCode;
import static com.example.chifaa.TestHelpers.setText;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import androidx.test.core.app.ActivityScenario;
import androidx.test.espresso.matcher.ViewMatchers;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.example.chifaa.activities.WelcomeActivity;
import com.example.chifaa.database.AccountDao;
import com.example.chifaa.database.MyDataDao;
import com.example.chifaa.models.ConsentRecord;
import com.example.chifaa.utils.AppConstants;
import com.example.chifaa.utils.SessionManager;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * Parcours 1 — INSCRIPTION (cahier des charges, section 6).
 * Accueil → 18 ans (refus contrôlé) → 3 consentements → profil (champs obligatoires
 * contrôlés) → téléphone → code SMS simulé → tableau de bord.
 * Vérifie aussi auprès de l'API : compte créé, session ouverte, 3 consentements donnés.
 */
@RunWith(AndroidJUnit4.class)
public class Parcours1InscriptionTest {

    @Before
    public void deconnecter() {
        new SessionManager(TestHelpers.context()).logout();
        TestHelpers.attendreLApi();
    }

    @After
    public void liberer() {
        TestHelpers.libererLApi();
    }

    @Test
    public void inscriptionComplete() {
        String phone = TestHelpers.uniquePhone();
        try (ActivityScenario<WelcomeActivity> s = ActivityScenario.launch(WelcomeActivity.class)) {

            // 1. Accueil -> « Créer mon compte »
            onView(withId(R.id.btnCreateAccount)).perform(forceClick());

            // 2. Âge : continuer sans répondre est refusé, puis « 18 ans ou plus »
            onView(withText(R.string.action_continue)).perform(forceClick());
            onView(withId(R.id.tvAgeError)).check(matches(withEffectiveVisibility(ViewMatchers.Visibility.VISIBLE)));
            onView(withId(R.id.cardAdult)).perform(forceClick());
            onView(withText(R.string.action_continue)).perform(forceClick());

            // 3. Trois consentements (service, santé, enquête) : case à cocher obligatoire
            onView(withText(R.string.consent_accept)).perform(forceClick());
            onView(withId(R.id.tvConsentError)).check(matches(withEffectiveVisibility(ViewMatchers.Visibility.VISIBLE)));
            for (int i = 0; i < 3; i++) {
                onView(withId(R.id.cbRead)).perform(forceClick());
                onView(withText(R.string.consent_accept)).perform(forceClick());
            }

            // 4. Profil : les trois listes sont obligatoires
            onView(withText(R.string.action_continue)).perform(forceClick());
            CharSequence[] error = new CharSequence[1];
            onView(withId(R.id.tilAgeBand)).perform(TestHelpers.readError(error));
            assertNotNull("erreur « tranche d'âge obligatoire »", error[0]);
            onView(withId(R.id.acAgeBand)).perform(chooseItem(2));      // 40–49
            onView(withId(R.id.acGovernorate)).perform(chooseItem(0));
            onView(withId(R.id.acLanguage)).perform(chooseItem(1));     // français
            onView(withText(R.string.action_continue)).perform(forceClick());

            // 5. Téléphone (8 chiffres) puis code SMS simulé
            onView(withId(R.id.etPhone)).perform(setText(phone));
            onView(withId(R.id.btnSendCode)).perform(forceClick());
            String[] code = new String[1];
            onView(withId(R.id.tvSmsBody)).perform(readCode(code));
            assertNotNull("code affiché dans le SMS simulé", code[0]);
            // 6 chiffres saisis : l'écran vérifie le code tout seul (pas de clic sur « Vérifier »)
            onView(withId(R.id.etOtp)).perform(setText(code[0]));

            // 6. Tableau de bord : barre du bas et carte « Aujourd'hui »
            onView(withId(R.id.bottomNav)).check(matches(withEffectiveVisibility(ViewMatchers.Visibility.VISIBLE)));
            onView(withId(R.id.cardToday)).check(matches(withEffectiveVisibility(ViewMatchers.Visibility.VISIBLE)));
        }

        // Vérifications auprès de l'API (la base centrale est sur le serveur)
        String pid = new SessionManager(TestHelpers.context()).getUserPid();
        assertNotNull("connectée après l'inscription", pid);
        assertEquals("profil enregistré", pid, new AccountDao(TestHelpers.context()).getProfile().userPid);
        int given = 0;
        for (ConsentRecord c : new MyDataDao(TestHelpers.context()).getConsents()) {
            if (AppConstants.STATUS_GIVEN.equals(c.status)) given++;
        }
        assertEquals("3 consentements donnés", 3, given);
        // Téléphone chiffré (jamais en clair) : vérifié côté serveur (server/test/auth.test.js)
    }
}
