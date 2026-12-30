package com.example.chifaa;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.example.chifaa.database.KbSeedData;
import com.example.chifaa.dataset.DemoDataset;
import com.example.chifaa.utils.ValidationUtils;

import org.junit.Test;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Étape 10 — Jeu de données fictif : reproductible, volumes du cahier des charges,
 * et respect des règles de consentement de l'application.
 */
public class DemoDatasetTest {

    private static DemoDataset.Config config(String safetyReviewer) {
        DemoDataset.Config c = new DemoDataset.Config();
        c.today = LocalDate.of(2026, 11, 26);
        c.nextConsentNumber = 4;
        c.nextRequestNumber = 7;
        c.nextKbNumber = 27;
        c.safetyReviewer = safetyReviewer;
        c.requestHandler = "DS-01";
        for (int i = 1; i <= 30; i++) c.orgIds.add(String.format("ORG-%03d", i));
        return c;
    }

    @Test
    public void reproductible() {
        assertEquals(DemoDataset.generate(config("SR-01")), DemoDataset.generate(config("SR-01")));
    }

    @Test
    public void volumesDuCahierDesCharges() {
        Map<String, Integer> n = DemoDataset.counts(DemoDataset.generate(config("SR-01")));
        assertEquals(200, (int) n.get("users"));
        assertEquals(200, (int) n.get("identities"));
        assertTrue("au moins 500 messages", n.get("messages") >= 500);
        assertEquals("24 fiches existantes + 26 = 50", 50, KbSeedData.ITEMS.length + n.get("kb_items"));
        assertTrue(n.get("safety_events") > 0);
        assertTrue(n.get("survey_responses") > 0);
    }

    @Test
    public void reglesDeConsentementRespectees() {
        List<DemoDataset.Row> rows = DemoDataset.generate(config("SR-01"));
        Set<String> healthGiven = new HashSet<>(), surveyGiven = new HashSet<>();
        for (DemoDataset.Row r : rows) {
            if (!r.table.equals("consents") || !"Given".equals(r.values.get("consent_status"))) continue;
            if ("Health data".equals(r.values.get("consent_purpose"))) healthGiven.add((String) r.values.get("user_pid"));
            if ("Survey".equals(r.values.get("consent_purpose"))) surveyGiven.add((String) r.values.get("consent_id"));
        }
        for (DemoDataset.Row r : rows) {
            if (r.table.equals("health_profiles")) {
                assertTrue("Espace santé sans consentement santé", healthGiven.contains((String) r.values.get("user_pid")));
            }
            if (r.table.equals("survey_responses")) {
                assertTrue("Enquête sans consentement enquête", surveyGiven.contains((String) r.values.get("consent_id")));
            }
        }
    }

    @Test
    public void chaqueAlerteAUnMessageDeDetresse() {
        List<DemoDataset.Row> rows = DemoDataset.generate(config("SR-01"));
        Set<String> distressSessions = new HashSet<>();
        for (DemoDataset.Row r : rows) {
            if (r.table.equals("messages") && Integer.valueOf(1).equals(r.values.get("distress_flag"))
                    && "User".equals(r.values.get("sender_role"))) {
                distressSessions.add((String) r.values.get("session_id"));
            }
        }
        int alerts = 0;
        for (DemoDataset.Row r : rows) {
            if (!r.table.equals("safety_events")) continue;
            alerts++;
            assertTrue(distressSessions.contains((String) r.values.get("session_id")));
        }
        assertEquals(distressSessions.size(), alerts);
    }

    @Test
    public void sansReferentToutesLesAlertesRestentOuvertes() {
        for (DemoDataset.Row r : DemoDataset.generate(config(null))) {
            if (r.table.equals("safety_events")) {
                assertEquals("Open", r.values.get("event_status"));
                assertEquals(null, r.values.get("reviewer_id"));
            }
        }
    }

    @Test
    public void telephonesFictifsValidesEtUniques() {
        Set<String> phones = new HashSet<>();
        for (DemoDataset.Row r : DemoDataset.generate(config("SR-01"))) {
            if (!r.table.equals("identities")) continue;
            String phone = (String) r.values.get(DemoDataset.PHONE_PLAIN);
            assertEquals(ValidationUtils.PhoneResult.OK, ValidationUtils.validatePhone(phone));
            assertTrue(phones.add(phone));
        }
        assertEquals("39990001", DemoDataset.phoneOf(1));
        assertEquals("39990200", DemoDataset.phoneOf(200));
    }

    @Test
    public void identifiantsALaSuiteDeLExistant() {
        List<DemoDataset.Row> rows = DemoDataset.generate(config("SR-01"));
        String firstKb = null, firstConsent = null, firstRequest = null;
        for (DemoDataset.Row r : rows) {
            if (firstKb == null && r.table.equals("kb_items")) firstKb = (String) r.values.get("content_id");
            if (firstConsent == null && r.table.equals("consents")) firstConsent = (String) r.values.get("consent_id");
            if (firstRequest == null && r.table.equals("data_requests")) firstRequest = (String) r.values.get("request_id");
        }
        assertEquals("KB-0027", firstKb);
        assertEquals("CS-00004", firstConsent);
        assertEquals("REQ-007", firstRequest);
    }
}
