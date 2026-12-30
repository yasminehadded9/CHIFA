package com.example.chifaa;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.example.chifaa.database.AppointmentDao;
import com.example.chifaa.database.HealthDao;
import com.example.chifaa.database.MyDataDao;
import com.example.chifaa.database.SurveyDao;
import com.example.chifaa.models.ConsentRecord;
import com.example.chifaa.network.ApiException;
import com.example.chifaa.utils.AppConstants;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * Règles de CONSENTEMENT vues depuis l'appli, contre le vrai serveur.
 * C'est l'API qui refuse (HTTP 403 health_consent_required / survey_consent_required) :
 * aucun écran ne peut contourner la règle. Les mêmes règles sont testées directement sur
 * l'API par les tests unitaires du serveur (server/test/consent.test.js).
 */
@RunWith(AndroidJUnit4.class)
public class ConsentRulesTest {

    private HealthDao health;
    private MyDataDao myData;

    /** Nouvelle utilisatrice avec le seul consentement « service ». */
    @Before
    public void creerCompte() {
        TestHelpers.inscrire(false, false);
        health = new HealthDao(TestHelpers.context());
        myData = new MyDataDao(TestHelpers.context());
    }

    private void santeRefusee() {
        try {
            health.getCheckins();
            fail("lecture de santé sans consentement : doit être refusée");
        } catch (ApiException expected) {
            assertEquals(403, expected.status);
            assertTrue(expected.is(HealthDao.CONSENT_REQUIRED));
        }
        try {
            new AppointmentDao(TestHelpers.context()).upcoming();
            fail("rendez-vous sans consentement : doit être refusé");
        } catch (ApiException expected) {
            assertEquals(403, expected.status);
        }
    }

    @Test
    public void santeInterditeSansConsentement() {
        assertFalse(health.hasHealthConsent());
        santeRefusee();
    }

    @Test
    public void santeAutoriseeApresConsentementPuisRefuseeApresRetrait() {
        myData.giveConsent(AppConstants.CONSENT_HEALTH);
        assertTrue(health.hasHealthConsent());
        assertEquals(0, health.getCheckins().size());   // accès autorisé

        // Retrait : la règle s'applique immédiatement
        for (ConsentRecord c : myData.getConsents()) {
            if (AppConstants.CONSENT_HEALTH.equals(c.purpose) && c.isGiven()) myData.withdrawConsent(c.consentId);
        }
        assertFalse(health.hasHealthConsent());
        santeRefusee();
    }

    @Test
    public void enqueteSeulementAvecConsentement() {
        SurveyDao survey = new SurveyDao(TestHelpers.context());
        assertFalse("pas de consentement enquête", survey.hasSurveyConsent());
        myData.giveConsent(AppConstants.CONSENT_SURVEY);
        assertTrue(survey.hasSurveyConsent());
        assertNull("pas encore répondu", survey.getAnswerDate());
    }

    @Test
    public void retraitConserveLaPreuve() {
        myData.giveConsent(AppConstants.CONSENT_SURVEY);
        for (ConsentRecord c : myData.getConsents()) {
            if (AppConstants.CONSENT_SURVEY.equals(c.purpose) && c.isGiven()) myData.withdrawConsent(c.consentId);
        }
        // Le consentement n'est pas effacé : statut « Withdrawn » + date de retrait (preuve)
        int withdrawn = 0;
        for (ConsentRecord c : myData.getConsents()) {
            if (AppConstants.CONSENT_SURVEY.equals(c.purpose) && AppConstants.STATUS_WITHDRAWN.equals(c.status)
                    && c.withdrawnAt != null) withdrawn++;
        }
        assertEquals(1, withdrawn);
    }
}
