package com.example.chifaa.database;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.chifaa.models.ConsentRecord;
import com.example.chifaa.models.DataRequest;
import com.example.chifaa.network.ApiException;
import com.example.chifaa.network.Json;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.List;

/**
 * Lecture des réponses JSON de l'API (format décrit dans server/openapi.yaml).
 * Tests sans téléphone (JVM) : org.json est fourni en dépendance de test.
 */
public class ApiMappingTest {

    @Test
    public void consentementsLus() throws Exception {
        List<ConsentRecord> list = MyDataDao.consents(new JSONArray("[{\"consent_id\":\"c1\",\"purpose\":\"Health data\","
                + "\"version\":\"v1.0\",\"status\":\"Given\",\"given_at\":\"2026-12-01T10:00:00Z\",\"withdrawn_at\":null,"
                + "\"capture_method\":\"In-app checkbox\"}]"));
        assertEquals(1, list.size());
        assertEquals("Health data", list.get(0).purpose);
        assertEquals("Given", list.get(0).status);
        assertNull("JSON null -> null Java", list.get(0).withdrawnAt);
    }

    @Test
    public void accueilDuBackOfficeLu() throws Exception {
        com.example.chifaa.models.StaffHome h = StaffDao.parseHome(new JSONObject("{\"role\":\"Clinical reviewer\","
                + "\"stats\":[{\"key\":\"kb_to_review\",\"value\":2,\"tone\":\"warn\"},{\"key\":\"x\",\"value\":null,\"tone\":\"info\"}],"
                + "\"badges\":{\"content\":2,\"review\":5},\"reminders\":[{\"kind\":\"kb_expiring\",\"count\":1}],\"latest\":[],"
                + "\"kpis\":null,\"min_group\":5,\"notifications\":[{\"id\":\"n1\",\"kind\":\"kb_draft\",\"ref_id\":\"KB-0042\","
                + "\"detail\":\"Fiche fictive\",\"created_at\":\"2026-12-29T10:00:00Z\",\"read\":false}],\"unread\":1}"));
        assertEquals("Clinical reviewer", h.role);
        assertNull("pas de carte statistique dans cette réponse", h.chart);
        assertEquals(2, h.stats.size());
        assertEquals(2.0, h.stats.get(0).value, 0.001);
        assertNull("valeur absente", h.stats.get(1).value);
        assertEquals(2, h.badge("content"));
        assertEquals(0, h.badge("safety"));
        assertEquals("kb_expiring", h.reminders.get(0).kind);
        assertNull("pas d'indicateurs B7 pour ce rôle", h.kpis);
        assertEquals("KB-0042", h.notifications.get(0).refId);
        assertFalse(h.notifications.get(0).read);
        assertEquals(1, h.unread);

        h = StaffDao.parseHome(new JSONObject("{\"role\":\"Admin\",\"stats\":[],\"badges\":{},\"reminders\":[],\"latest\":[],"
                + "\"kpis\":[{\"key\":\"active\",\"value\":null,\"group_size\":null,\"group_size_ok\":false}],"
                + "\"notifications\":[],\"unread\":0}"));
        assertEquals(1, h.kpis.size());
        assertTrue("groupe de moins de 5 : masqué", h.kpis.get(0).masked);
    }

    @Test
    public void carteStatistiqueLue() throws Exception {
        com.example.chifaa.models.StaffHome h = StaffDao.parseHome(new JSONObject("{\"role\":\"Safety reviewer\","
                + "\"chart\":{\"key\":\"safety_week\",\"value\":12,\"series\":[3,1,2,0,2,3,1],\"delta\":-3,"
                + "\"chips\":[{\"key\":\"critical_open\",\"value\":2},{\"key\":\"avg_hours\",\"value\":4.2}]},"
                + "\"todo\":{\"kind\":\"safety_critical\",\"count\":2},\"stats\":[],\"badges\":{},\"reminders\":[],"
                + "\"latest\":[],\"kpis\":null,\"notifications\":[],\"unread\":0}"));
        assertEquals("safety_week", h.chart.key);
        assertEquals(12, h.chart.value);
        assertEquals(7, h.chart.series.size());
        assertEquals(Integer.valueOf(-3), h.chart.delta);
        assertEquals(4.2, h.chart.chips.get(1).value, 0.001);
        assertEquals("safety_critical", h.todo.kind);
        assertEquals(2, h.todo.count);

        h = StaffDao.parseHome(new JSONObject("{\"role\":\"Admin\",\"chart\":{\"key\":\"staff_logins\",\"value\":1,"
                + "\"series\":[0,0,0,0,0,0,1],\"staff_active\":3,\"chips\":[{\"key\":\"users_active_30d\",\"value\":null}]},"
                + "\"todo\":null,\"stats\":[],\"badges\":{},\"reminders\":[],\"latest\":[],\"kpis\":[],\"notifications\":[],\"unread\":0}"));
        assertEquals(Integer.valueOf(3), h.chart.staffActive);
        assertNull("moins de 5 personnes : masqué", h.chart.chips.get(0).value);
        assertNull(h.todo);
    }

    @Test
    public void demandesLues() throws Exception {
        List<DataRequest> list = MyDataDao.requests(new JSONArray("[{\"request_id\":\"REQ-001\",\"record_type\":\"Deletion request\","
                + "\"received_at\":\"2026-12-01\",\"closed_at\":null,\"user_pid\":null,\"inpdp_notified\":false}]"));
        assertEquals("REQ-001", list.get(0).requestId);
        assertTrue("non close = ouverte", list.get(0).isOpen());
        assertNull("compte supprimé : la demande reste sans lien", list.get(0).userPid);
    }

    @Test
    public void indicateurMasqueParLeServeur() throws Exception {
        // B7 : groupe < 5 -> le serveur ne renvoie ni la valeur ni la taille du groupe
        DashboardDao.Stat s = DashboardDao.stat(new JSONObject("{\"key\":\"x\",\"value\":null,\"group_size\":null,\"group_size_ok\":false}"));
        assertEquals(0, s.groupSize);
        assertFalse(com.example.chifaa.backoffice.DashboardRules.isShown(s.groupSize));
        DashboardDao.Stat ok = DashboardDao.stat(new JSONObject("{\"key\":\"x\",\"value\":4.25,\"group_size\":12,\"group_size_ok\":true}"));
        assertEquals(4.25, ok.value, 1e-9);
        assertTrue(com.example.chifaa.backoffice.DashboardRules.isShown(ok.groupSize));
    }

    @Test
    public void valeurNulleEnvoyeeExplicitement() {
        JSONObject o = Json.obj("display_name", null, "age_band", "40–49");
        assertTrue("null envoyé (le serveur efface le prénom)", o.has("display_name") && o.isNull("display_name"));
        assertEquals("40–49", Json.str(o, "age_band"));
    }

    @Test
    public void sessionExpireeSeulementPourUnJetonRefuse() {
        assertTrue(new ApiException(401, "session_expired", "x", null).isSessionExpired());
        assertTrue(new ApiException(401, "invalid_token", "x", null).isSessionExpired());
        // un mauvais mot de passe n'est pas une fin de session
        assertFalse(new ApiException(401, "bad_credentials", "x", null).isSessionExpired());
        assertFalse(new ApiException(403, "health_consent_required", "x", null).isSessionExpired());
    }
}
