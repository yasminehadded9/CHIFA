import com.example.chifaa.database.DirectorySeedData;
import com.example.chifaa.database.KbSeedData;
import com.example.chifaa.dataset.DemoDataset;
import com.example.chifaa.game.GameContent;

import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Exporte le jeu de données FICTIF de l'application (mêmes classes Java, même graine)
 * en JSON pour la base PostgreSQL du serveur : server/db/seed/dataset.json.
 *
 * Usage (depuis la racine du dépôt) :
 *   javac -d /tmp/seed app/src/main/java/com/example/chifaa/dataset/DemoDataset.java \
 *     app/src/main/java/com/example/chifaa/dataset/DemoKbData.java \
 *     app/src/main/java/com/example/chifaa/database/KbSeedData.java \
 *     app/src/main/java/com/example/chifaa/database/DirectorySeedData.java \
 *     app/src/main/java/com/example/chifaa/game/GameContent.java \
 *     app/src/main/java/com/example/chifaa/utils/AppConstants.java server/tools/ExportSeed.java
 *   java -cp /tmp/seed ExportSeed 2026-12-28 server/db/seed/dataset.json
 */
public class ExportSeed {

    public static void main(String[] args) throws Exception {
        LocalDate today = LocalDate.parse(args[0]);
        StringBuilder out = new StringBuilder("{\n");
        out.append("\"generated_for\": ").append(q(today.toString())).append(",\n");
        out.append("\"seed\": ").append(DemoDataset.SEED).append(",\n");

        // Fiches de base (24) : colonnes de KbSeedData
        out.append("\"kb_items\": [\n");
        for (int i = 0; i < KbSeedData.ITEMS.length; i++) {
            String[] it = KbSeedData.ITEMS[i];
            out.append("{\"content_id\":").append(q(it[0])).append(",\"topic\":").append(q(it[1]))
               .append(",\"language\":").append(q(it[2])).append(",\"title\":").append(q(it[3]))
               .append(",\"content_text\":").append(q(it[4])).append(",\"source_type\":").append(q(it[5]))
               .append(",\"source_reference\":").append(q(KbSeedData.SOURCE_REF))
               .append(",\"evidence_level\":").append(q(it[6])).append(",\"local_applicability\":").append(q(it[7]))
               .append(",\"approval_status\":").append(q(it[8])).append(",\"review_date\":").append(q(it[9]))
               .append(",\"expiry_date\":").append(q(it[10])).append(",\"content_version\":").append(q(it[11]))
               .append(",\"superseded_by\":").append(q(it[12]))
               .append(",\"clinical_reviewer\":").append(q(it[9] != null ? KbSeedData.REVIEWER : null))
               .append(",\"is_fictional\":1}").append(i < KbSeedData.ITEMS.length - 1 ? ",\n" : "\n");
        }
        out.append("],\n");

        // Annuaire (30 services) et langues
        out.append("\"organisations\": [\n");
        for (int i = 0; i < DirectorySeedData.ITEMS.length; i++) {
            String[] it = DirectorySeedData.ITEMS[i];
            out.append("{\"org_id\":").append(q(it[0])).append(",\"org_name\":").append(q(it[1]))
               .append(",\"service_type\":").append(q(it[2])).append(",\"governorate\":").append(q(it[3]))
               .append(",\"contact_phone\":").append(q(it[4])).append(",\"address\":").append(q(it[5]))
               .append(",\"cost\":").append(q(it[6])).append(",\"verified_date\":").append(q(it[7]))
               .append(",\"verification_method\":").append(q(it[8])).append(",\"languages\":[");
            String[] langs = it[9].split(",");
            for (int j = 0; j < langs.length; j++) out.append(q(langs[j].trim())).append(j < langs.length - 1 ? "," : "");
            out.append("]}").append(i < DirectorySeedData.ITEMS.length - 1 ? ",\n" : "\n");
        }
        out.append("],\n");

        // Modules du jeu
        out.append("\"game_modules\": [\n");
        for (int i = 0; i < GameContent.MODULES.length; i++) {
            GameContent.Module m = GameContent.MODULES[i];
            out.append("{\"module_id\":").append(q(m.id)).append(",\"title\":").append(q(m.titleFr))
               .append(",\"topic\":").append(q(m.topic)).append(",\"active\":1}")
               .append(i < GameContent.MODULES.length - 1 ? ",\n" : "\n");
        }
        out.append("],\n");

        // Jeu de données (DemoDataset) : mêmes règles que l'application
        DemoDataset.Config cfg = new DemoDataset.Config();
        cfg.today = today;
        cfg.nextConsentNumber = 1;
        cfg.nextRequestNumber = 1;
        cfg.nextKbNumber = KbSeedData.ITEMS.length + 1;
        for (String[] it : DirectorySeedData.ITEMS) cfg.orgIds.add(it[0]);
        List<DemoDataset.Row> rows = DemoDataset.generate(cfg);
        out.append("\"rows\": [\n");
        for (int i = 0; i < rows.size(); i++) {
            DemoDataset.Row r = rows.get(i);
            out.append("{\"table\":").append(q(r.table)).append(",\"values\":{");
            int j = 0;
            for (Map.Entry<String, Object> e : r.values.entrySet()) {
                if (j++ > 0) out.append(",");
                out.append(q(e.getKey())).append(":");
                Object v = e.getValue();
                if (v == null) out.append("null");
                else if (v instanceof Number) out.append(v);
                else out.append(q(v.toString()));
            }
            out.append("}}").append(i < rows.size() - 1 ? ",\n" : "\n");
        }
        out.append("]\n}\n");
        Files.createDirectories(Paths.get(args[1]).getParent());
        Files.write(Paths.get(args[1]), out.toString().getBytes(StandardCharsets.UTF_8));
        System.out.println(DemoDataset.counts(rows));
    }

    private static String q(String s) {
        if (s == null) return "null";
        StringBuilder b = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                default:
                    if (c < 0x20) b.append(String.format("\\u%04x", (int) c)); else b.append(c);
            }
        }
        return b.append('"').toString();
    }
}
