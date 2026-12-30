package com.example.chifaa;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.chifaa.backoffice.StaffRoles;

import org.junit.Test;

/**
 * Règles de DROITS (cahier des charges, section 6 : « tests unitaires … au moins les règles
 * de consentement et de droits »). Matrice de la section 2 : chaque rôle ne voit que ce
 * dont il a besoin. On vérifie chaque droit pour les 5 rôles, plus un rôle inconnu.
 */
public class StaffRightsTest {

    private static final String DS = StaffRoles.DATA_STEWARD, CR = StaffRoles.CLINICAL_REVIEWER,
            SR = StaffRoles.SAFETY_REVIEWER, CT = StaffRoles.CONTENT_TEAM, AD = StaffRoles.ADMIN;

    private interface Right {
        boolean allowed(String role);
    }

    /** Vérifie qu'exactement les rôles attendus ont le droit (les autres et null : refusés). */
    private static void only(Right right, String... expected) {
        java.util.List<String> ok = java.util.Arrays.asList(expected);
        for (String role : StaffRoles.ALL) {
            assertEquals(role, ok.contains(role), right.allowed(role));
        }
        assertFalse("rôle inconnu", right.allowed("Visitor"));
        assertFalse("pas de rôle", right.allowed(null));
    }

    @Test public void fichesVoir()            { only(StaffRoles::canSeeContent, CR, CT); }
    @Test public void fichesRediger()         { only(StaffRoles::canEditContent, CT); }
    @Test public void fichesApprouver()       { only(StaffRoles::canReviewContent, CR); }
    @Test public void fileDeSecurite()        { only(StaffRoles::canHandleSafety, SR); }
    @Test public void annuaire()              { only(StaffRoles::canManageDirectory, CT); }
    @Test public void demandes()              { only(StaffRoles::canHandleRequests, DS); }
    @Test public void journalDAcces()         { only(StaffRoles::canSeeAccessLog, DS); }
    @Test public void tableauDeBord()         { only(StaffRoles::canSeeStats, DS, AD); }
    @Test public void comptesDuPersonnel()    { only(StaffRoles::canManageAccounts, AD); }
    @Test public void evaluationDesReponses() { only(StaffRoles::canReviewAnswers, CR); }
    @Test public void modulesDuJeu()          { only(StaffRoles::canManageGame, CT); }
    @Test public void consentements()         { only(StaffRoles::canSeeConsents, DS); }
    @Test public void identitesResponsableDesDonneesSeulement() { only(StaffRoles::canSeeIdentities, DS); }

    /** L'administrateur supervise : comptes, jeu de données, indicateurs agrégés. Rien d'autre. */
    @Test
    public void administrateurLimiteALaSupervision() {
        assertTrue(StaffRoles.canManageAccounts(AD));
        assertTrue(StaffRoles.canSeeStats(AD));
        assertFalse(StaffRoles.canSeeContent(AD) || StaffRoles.canEditContent(AD) || StaffRoles.canReviewContent(AD)
                || StaffRoles.canHandleSafety(AD) || StaffRoles.canManageDirectory(AD) || StaffRoles.canHandleRequests(AD)
                || StaffRoles.canSeeAccessLog(AD) || StaffRoles.canReviewAnswers(AD) || StaffRoles.canManageGame(AD)
                || StaffRoles.canSeeConsents(AD) || StaffRoles.canSeeIdentities(AD));
    }

    /** Même matrice que le serveur (server/src/lib/rights.js), qui la revérifie à chaque requête. */
    @Test
    public void memeMatriceQueLeServeur() throws Exception {
        java.io.File f = new java.io.File("../server/src/lib/rights.js");
        org.junit.Assume.assumeTrue("serveur absent", f.exists());
        String js = new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8);
        java.util.Map<String, String> consts = new java.util.HashMap<>();
        java.util.regex.Matcher c = java.util.regex.Pattern.compile("const (\\w+) = '([^']+)';").matcher(js);
        while (c.find()) consts.put(c.group(1), c.group(2));
        java.util.Map<String, Right> app = new java.util.HashMap<>();
        app.put("manageAccounts", StaffRoles::canManageAccounts);
        app.put("seeContent", StaffRoles::canSeeContent);
        app.put("editContent", StaffRoles::canEditContent);
        app.put("reviewContent", StaffRoles::canReviewContent);
        app.put("reviewAnswers", StaffRoles::canReviewAnswers);
        app.put("handleSafety", StaffRoles::canHandleSafety);
        app.put("manageDirectory", StaffRoles::canManageDirectory);
        app.put("manageGame", StaffRoles::canManageGame);
        app.put("handleRequests", StaffRoles::canHandleRequests);
        app.put("seeAccessLog", StaffRoles::canSeeAccessLog);
        app.put("seeStats", StaffRoles::canSeeStats);
        app.put("seeConsents", StaffRoles::canSeeConsents);
        app.put("seeIdentities", StaffRoles::canSeeIdentities);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\w+): \\[([A-Z_, ]*)\\]").matcher(js);
        int n = 0;
        while (m.find()) {
            Right r = app.get(m.group(1));
            assertTrue("droit inconnu dans l'appli : " + m.group(1), r != null);
            java.util.List<String> roles = new java.util.ArrayList<>();
            for (String k : m.group(2).split(",")) if (!k.trim().isEmpty()) roles.add(consts.get(k.trim()));
            for (String role : StaffRoles.ALL) assertEquals(m.group(1) + " / " + role, roles.contains(role), r.allowed(role));
            n++;
        }
        assertEquals(app.size(), n);
    }

    /** Séparation des tâches : on ne valide pas ce qu'on rédige. */
    @Test
    public void redactionEtValidationSepares() {
        assertTrue(StaffRoles.canEditContent(CT) && !StaffRoles.canReviewContent(CT));
        assertTrue(StaffRoles.canReviewContent(CR) && !StaffRoles.canEditContent(CR));
    }

    @Test
    public void prefixesDesCodes() {
        assertEquals("DS", StaffRoles.prefix(DS));
        assertEquals("CR", StaffRoles.prefix(CR));
        assertEquals("SR", StaffRoles.prefix(SR));
        assertEquals("CT", StaffRoles.prefix(CT));
        assertEquals("AD", StaffRoles.prefix(AD));
    }
}
