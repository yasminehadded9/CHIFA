package com.example.chifaa;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.chifaa.backoffice.DashboardRules;
import com.example.chifaa.backoffice.RequestRules;
import com.example.chifaa.backoffice.SafetyRules;
import com.example.chifaa.utils.ValidationUtils;

import org.junit.Test;

import java.time.LocalDate;
import java.util.Locale;

/** Back-office B3 (file de sécurité) et B4 (annuaire) : règles métier. */
public class BackofficeRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 26);

    // ------------------------------------------------------------------ B3

    @Test
    public void triParGravite() {
        assertTrue(SafetyRules.severityRank("Critical") < SafetyRules.severityRank("High"));
        assertTrue(SafetyRules.severityRank("High") < SafetyRules.severityRank("Medium"));
        assertTrue(SafetyRules.severityRank("Medium") < SafetyRules.severityRank("Low"));
    }

    @Test
    public void transitionsDeStatut() {
        assertTrue(SafetyRules.canTransition("Open", "In progress"));
        assertFalse(SafetyRules.canTransition("Open", "Resolved"));      // il faut d'abord un référent
        assertTrue(SafetyRules.canTransition("In progress", "Resolved"));
        assertFalse(SafetyRules.canTransition("In progress", "Closed")); // pas de clôture sans résolution
        assertTrue(SafetyRules.canTransition("Resolved", "Closed"));
        assertTrue(SafetyRules.canTransition("Resolved", "In progress")); // réouverture
        assertFalse(SafetyRules.canTransition("Closed", "In progress"));  // clos = définitif
    }

    @Test
    public void controleDeResolution() {
        assertEquals(SafetyRules.ResolveResult.NO_REVIEWER, SafetyRules.validateResolution(null, "Resource shared", null, null));
        assertEquals(SafetyRules.ResolveResult.NO_ACTION, SafetyRules.validateResolution("SR-01", null, null, null));
        assertEquals(SafetyRules.ResolveResult.OK, SafetyRules.validateResolution("SR-01", "Human contacted", null, null));
        assertEquals(SafetyRules.ResolveResult.NO_ORG, SafetyRules.validateResolution("SR-01", "Referral", null, "Contacted"));
        assertEquals(SafetyRules.ResolveResult.NO_OUTCOME, SafetyRules.validateResolution("SR-01", "Referral", "ORG-003", null));
        assertEquals(SafetyRules.ResolveResult.NO_OUTCOME, SafetyRules.validateResolution("SR-01", "Referral", "ORG-003", "N/A"));
        assertEquals(SafetyRules.ResolveResult.OK, SafetyRules.validateResolution("SR-01", "Referral", "ORG-003", "Contacted"));
        assertEquals("N/A", SafetyRules.outcomeToStore("Resource shared", "Attended"));
        assertEquals("Attended", SafetyRules.outcomeToStore("Referral", "Attended"));
    }

    @Test
    public void delaiDeResolutionCalcule() {
        assertEquals(130, SafetyRules.minutesBetween("2026-11-26T10:00:00Z", "2026-11-26T12:10:00Z"));
        assertEquals(1500, SafetyRules.minutesBetween("2026-11-25T10:00:00Z", "2026-11-26T11:00:00Z"));
        assertEquals(-1, SafetyRules.minutesBetween("2026-11-26T12:00:00Z", "2026-11-26T10:00:00Z"));
        assertEquals(-1, SafetyRules.minutesBetween("pas une date", "2026-11-26T10:00:00Z"));
        long[] p = SafetyRules.split(1500);   // 1 j 1 h 0 min
        assertEquals(1, p[0]);
        assertEquals(1, p[1]);
        assertEquals(0, p[2]);
    }

    // ------------------------------------------------------------------ B4

    @Test
    public void telephoneFacultatifDuService() {
        assertEquals(ValidationUtils.PhoneResult.OK, ValidationUtils.validateOptionalPhone(""));
        assertEquals(ValidationUtils.PhoneResult.OK, ValidationUtils.validateOptionalPhone("71 234 567"));
        assertEquals(ValidationUtils.PhoneResult.WRONG_LENGTH, ValidationUtils.validateOptionalPhone("7123"));
        assertEquals(ValidationUtils.PhoneResult.BAD_PREFIX, ValidationUtils.validateOptionalPhone("11234567"));
    }

    @Test
    public void dateDeVerification() {
        assertEquals(ValidationUtils.DateResult.OK, ValidationUtils.validateVerificationDate("2026-11-26", TODAY));
        assertEquals(ValidationUtils.DateResult.OK, ValidationUtils.validateVerificationDate("2025-11-26", TODAY));
        assertEquals(ValidationUtils.DateResult.TOO_OLD, ValidationUtils.validateVerificationDate("2025-11-25", TODAY));
        assertEquals(ValidationUtils.DateResult.FUTURE, ValidationUtils.validateVerificationDate("2026-11-27", TODAY));
        assertEquals(ValidationUtils.DateResult.EMPTY, ValidationUtils.validateVerificationDate("", TODAY));
    }

    @Test
    public void alerteDouzeMois() {
        assertFalse(ValidationUtils.isVerificationOutdated("2025-11-26", TODAY));   // pile 12 mois : encore valable
        assertTrue(ValidationUtils.isVerificationOutdated("2025-11-25", TODAY));    // plus de 12 mois
        assertTrue(ValidationUtils.isVerificationOutdated(null, TODAY));
    }

    @Test
    public void identifiantDeService() {
        assertEquals("ORG-031", ValidationUtils.nextOrgId(30));
        assertEquals("ORG-001", ValidationUtils.nextOrgId(0));
        assertNull(ValidationUtils.nextOrgId(999));
    }

    // ------------------------------------------------------------- B5

    @Test
    public void delaiDesDemandes() {
        assertEquals(3, RequestRules.delayDays("2026-11-23", null, TODAY));          // en cours
        assertEquals(1, RequestRules.delayDays("2026-11-20", "2026-11-21", TODAY));  // clôturée
        assertEquals(0, RequestRules.delayDays("2026-11-26", "2026-11-26", TODAY));
        assertEquals(-1, RequestRules.delayDays("pas une date", null, TODAY));
    }

    @Test
    public void suppressionParExecutionSeulement() {
        assertFalse(RequestRules.canCloseManually("Deletion request", true));
        assertTrue(RequestRules.canCloseManually("Rectification", true));
        assertFalse(RequestRules.canCloseManually("Rectification", false));           // déjà clôturée
        assertTrue(RequestRules.canExecuteDeletion("Deletion request", true, "pid"));
        assertFalse(RequestRules.canExecuteDeletion("Deletion request", true, null)); // compte déjà supprimé
        assertFalse(RequestRules.canExecuteDeletion("Access request", true, "pid"));
        assertTrue(RequestRules.concernsInpdp("Incident / breach"));
        assertFalse(RequestRules.concernsInpdp("Rectification"));
    }

    @Test
    public void suiteDonneeGardeLaDemande() {
        assertEquals("Demande : gouvernorat faux\n→ Corrigé en Sfax",
                RequestRules.mergeOutcome("Demande : gouvernorat faux", "Corrigé en Sfax"));
        assertEquals("Copie envoyée", RequestRules.mergeOutcome(null, "Copie envoyée"));
    }

    // ------------------------------------------------------------- B7

    @Test
    public void petitsEffectifsMasques() {
        assertNull(DashboardRules.count(4, 4));
        assertEquals("5", DashboardRules.count(5, 5));
        assertEquals("12", DashboardRules.count(12, 7));   // 12 questions posées par 7 personnes
        assertNull(DashboardRules.count(30, 3));           // 30 questions mais 3 personnes : masqué
        assertNull(DashboardRules.average(4.5, 2, Locale.FRANCE));
        assertEquals("4,2", DashboardRules.average(4.24, 6, Locale.FRANCE));
    }
}
