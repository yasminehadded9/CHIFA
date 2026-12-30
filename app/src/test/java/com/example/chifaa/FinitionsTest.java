package com.example.chifaa;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.chifaa.backoffice.StaffRoles;
import com.example.chifaa.database.DbSchema;
import com.example.chifaa.utils.AppConstants;

import org.junit.Test;

/**
 * Finitions : évaluation des réponses (extension), base centrale / copie locale, accès aux identités,
 * taille du texte. Tests sans téléphone (JVM).
 */
public class FinitionsTest {

    /** Le schéma PostgreSQL du serveur (dossier server/ du dépôt). */
    private static String schemaServeur() throws Exception {
        return new String(java.nio.file.Files.readAllBytes(
                new java.io.File("../server/db/schema.sql").toPath()), java.nio.charset.StandardCharsets.UTF_8);
    }

    @Test
    public void verdictsAlignesSurLaContrainteSql() throws Exception {
        assertEquals(3, DbSchema.ANSWER_VERDICTS.length);
        String sql = schemaServeur();
        String table = sql.substring(sql.indexOf("CREATE TABLE IF NOT EXISTS answer_reviews"));
        table = table.substring(0, table.indexOf(");"));
        for (String v : DbSchema.ANSWER_VERDICTS) assertTrue(v, table.contains("'" + v + "'"));
        // l'évaluation disparaît avec le message (droit à l'effacement), le relecteur reste
        assertTrue(table.contains("REFERENCES messages(message_id) ON DELETE CASCADE"));
        assertTrue(table.contains("REFERENCES staff(staff_id) ON DELETE RESTRICT"));
    }

    @Test
    public void baseCentraleEtCopieLocale() throws Exception {
        // PostgreSQL : 21 tables du catalogue + 7 extensions (notifications de l'équipe, numéros d'aide…)
        String sql = schemaServeur();
        int n = 0;
        for (int i = sql.indexOf("CREATE TABLE IF NOT EXISTS"); i >= 0; i = sql.indexOf("CREATE TABLE IF NOT EXISTS", i + 1)) n++;
        assertEquals(28, n);
        // Téléphone (SQLite) : seulement la copie hors ligne, aucune donnée personnelle
        assertEquals(4, DbSchema.CREATE_TABLES.length);
        for (String create : DbSchema.CREATE_TABLES) {
            for (String perso : new String[]{DbSchema.T_USERS, DbSchema.T_IDENTITIES, DbSchema.T_CONSENTS,
                    DbSchema.T_HEALTH_PROFILES, DbSchema.T_HEALTH_CHECKINS, DbSchema.T_MESSAGES, DbSchema.T_JOURNAL}) {
                assertFalse(create, create.startsWith("CREATE TABLE " + perso + " "));
            }
        }
    }

    @Test
    public void identitesReserveesAuResponsableDesDonnees() {
        for (String role : AppConstants.STAFF_ROLES) {
            assertEquals(role, "Data steward".equals(role), StaffRoles.canSeeIdentities(role));
        }
        assertFalse(StaffRoles.canSeeIdentities(null));
    }

    @Test
    public void niveauxDeTaille() {
        assertEquals(3, com.example.chifaa.utils.TextScale.LEVELS.length);
        assertEquals(1f, com.example.chifaa.utils.TextScale.LEVELS[0], 0f);
        for (int i = 1; i < 3; i++) {
            assertTrue(com.example.chifaa.utils.TextScale.LEVELS[i] > com.example.chifaa.utils.TextScale.LEVELS[i - 1]);
        }
    }

    /** La liste de détresse de l'appli et celle du serveur sont identiques. */
    @Test
    public void listeDeDetresseIdentiqueSurLeServeur() throws Exception {
        String js = new String(java.nio.file.Files.readAllBytes(
                new java.io.File("../server/src/lib/companion.js").toPath()), java.nio.charset.StandardCharsets.UTF_8);
        assertEquals(new java.util.TreeSet<>(java.util.Arrays.asList(com.example.chifaa.companion.CompanionKeywords.DISTRESS_CRITICAL)),
                listeJs(js, "DISTRESS_CRITICAL"));
        assertEquals(new java.util.TreeSet<>(java.util.Arrays.asList(com.example.chifaa.companion.CompanionKeywords.DISTRESS_HIGH)),
                listeJs(js, "DISTRESS_HIGH"));
    }

    private static java.util.Set<String> listeJs(String js, String name) {
        int start = js.indexOf("const " + name + " = [");
        String block = js.substring(start, js.indexOf("];", start));
        java.util.Set<String> out = new java.util.TreeSet<>();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("'([^']*)'|\"([^\"]*)\"").matcher(block);
        while (m.find()) out.add(m.group(1) != null ? m.group(1) : m.group(2));
        return out;
    }
}
