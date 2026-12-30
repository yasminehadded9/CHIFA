package com.example.chifaa;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.withEffectiveVisibility;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static com.example.chifaa.TestHelpers.clickChild;
import static com.example.chifaa.TestHelpers.forceClick;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.view.ViewGroup;

import androidx.test.core.app.ActivityScenario;
import androidx.test.espresso.Espresso;
import androidx.test.espresso.UiController;
import androidx.test.espresso.ViewAction;
import androidx.test.espresso.matcher.ViewMatchers;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.example.chifaa.activities.CheckinActivity;
import com.example.chifaa.database.HealthDao;
import com.example.chifaa.models.Checkin;
import com.example.chifaa.utils.AppConstants;
import com.example.chifaa.utils.DateUtils;

import org.hamcrest.Matcher;
import org.hamcrest.Matchers;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * Parcours 2 — BILAN (cahier des charges, section 6).
 * Utilisatrice fictive avec consentement santé → nouveau bilan du jour :
 * humeur obligatoire (refus contrôlé), « Fatigue » à « Fort », enregistrement.
 * Vérifie auprès de l'API : bilan daté d'aujourd'hui, humeur 4, Fatigue d'intensité 3.
 */
@RunWith(AndroidJUnit4.class)
public class Parcours2BilanTest {

    @Before
    public void connecter() {
        TestHelpers.demoUserWithHealthConsent();   // session ouverte auprès de l'API
        // Un seul bilan par date : on retire celui d'aujourd'hui s'il existe (test relançable)
        HealthDao dao = new HealthDao(TestHelpers.context());
        Checkin today = dao.getCheckinOn(DateUtils.todayUtc());
        if (today != null) dao.deleteCheckin(today.checkinId);
        TestHelpers.attendreLApi();
    }

    @After
    public void liberer() {
        TestHelpers.libererLApi();
    }

    /** Choisit « Fort » (4e bouton) sur la ligne de l'effet n° row. */
    private static ViewAction strongOnRow(final int row) {
        return new ViewAction() {
            @Override public Matcher<android.view.View> getConstraints() { return Matchers.any(android.view.View.class); }
            @Override public String getDescription() { return "Fort sur la ligne " + row; }
            @Override public void perform(UiController ui, android.view.View view) {
                ViewGroup line = (ViewGroup) ((ViewGroup) view).getChildAt(row);
                ViewGroup group = line.findViewById(R.id.toggleIntensity);
                group.getChildAt(3).performClick();
                TestHelpers.pause(ui);
            }
        };
    }

    @Test
    public void bilanAvecHumeurEtIntensite() {
        try (ActivityScenario<CheckinActivity> s = ActivityScenario.launch(CheckinActivity.class)) {
            // Enregistrer sans humeur : refusé, message affiché
            onView(withId(R.id.btnSaveCheckin)).perform(forceClick());
            onView(withId(R.id.tvMoodError)).check(matches(withEffectiveVisibility(ViewMatchers.Visibility.VISIBLE)));

            // Humeur « Bien » (4e visage), Fatigue (1re ligne) « Fort », puis enregistrer
            onView(withId(R.id.moodRow)).perform(clickChild(3));
            onView(withId(R.id.effectsContainer)).perform(strongOnRow(0));
            onView(withId(R.id.btnSaveCheckin)).perform(forceClick());
            // Attendre la réponse de l'API avant de fermer l'écran et de vérifier
            Espresso.onIdle();
        }

        Checkin saved = new HealthDao(TestHelpers.context()).getCheckinOn(DateUtils.todayUtc());
        assertNotNull("bilan du jour enregistré", saved);
        assertEquals("humeur", Integer.valueOf(4), saved.mood);
        assertEquals("Fatigue : fort", 3, saved.intensityOf(AppConstants.SIDE_EFFECTS[0]));
        assertEquals("un seul effet", 1, saved.sideEffects.size());
    }
}
