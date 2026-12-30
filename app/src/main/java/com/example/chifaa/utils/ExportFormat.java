package com.example.chifaa.utils;

import java.util.List;
import java.util.Map;

/**
 * Mise en forme de l'export "Mes données" en JSON ou en CSV (Java pur, testé).
 *
 * Les données arrivent sous forme de sections :
 *   "profil" -> [ {user_pid: ..., age_band: ...} ],
 *   "consentements" -> [ {...}, {...} ], ...
 */
public final class ExportFormat {

    private ExportFormat() { }

    // ===================================================================== JSON

    public static String toJson(Map<String, String> meta, Map<String, List<Map<String, String>>> sections) {
        StringBuilder sb = new StringBuilder("{\n");
        sb.append("  \"export\": ");
        appendObject(sb, meta, "  ");
        for (Map.Entry<String, List<Map<String, String>>> section : sections.entrySet()) {
            sb.append(",\n  ").append(quote(section.getKey())).append(": [");
            List<Map<String, String>> rows = section.getValue();
            for (int i = 0; i < rows.size(); i++) {
                sb.append(i == 0 ? "\n    " : ",\n    ");
                appendObject(sb, rows.get(i), "    ");
            }
            sb.append(rows.isEmpty() ? "]" : "\n  ]");
        }
        return sb.append("\n}\n").toString();
    }

    private static void appendObject(StringBuilder sb, Map<String, String> obj, String indent) {
        sb.append("{");
        int i = 0;
        for (Map.Entry<String, String> e : obj.entrySet()) {
            sb.append(i++ == 0 ? "\n" : ",\n").append(indent).append("  ")
                    .append(quote(e.getKey())).append(": ")
                    .append(e.getValue() == null ? "null" : quote(e.getValue()));
        }
        sb.append(obj.isEmpty() ? "}" : "\n" + indent + "}");
    }

    /** Chaîne JSON avec échappement des caractères spéciaux. */
    static String quote(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"':  sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
            }
        }
        return sb.append('"').toString();
    }

    // ====================================================================== CSV

    /**
     * Format "long" : une ligne par valeur -> section;numéro;champ;valeur.
     * Lisible dans un tableur quel que soit le nombre de colonnes de chaque table.
     * Séparateur ";" (Excel en français) ; BOM UTF-8 pour l'arabe et les accents.
     */
    public static String toCsv(Map<String, String> meta, Map<String, List<Map<String, String>>> sections) {
        StringBuilder sb = new StringBuilder("\uFEFF");   // BOM UTF-8 : Excel lit les accents et l'arabe
        sb.append("section;ligne;champ;valeur\n");
        for (Map.Entry<String, String> e : meta.entrySet()) {
            row(sb, "export", 1, e.getKey(), e.getValue());
        }
        for (Map.Entry<String, List<Map<String, String>>> section : sections.entrySet()) {
            int n = 1;
            for (Map<String, String> obj : section.getValue()) {
                for (Map.Entry<String, String> e : obj.entrySet()) {
                    row(sb, section.getKey(), n, e.getKey(), e.getValue());
                }
                n++;
            }
        }
        return sb.toString();
    }

    private static void row(StringBuilder sb, String section, int n, String field, String value) {
        sb.append(csv(section)).append(';').append(n).append(';')
                .append(csv(field)).append(';').append(csv(value)).append('\n');
    }

    /** Champ CSV : entouré de guillemets si besoin, guillemets doublés. */
    static String csv(String value) {
        if (value == null) return "";
        boolean quote = value.contains(";") || value.contains("\"") || value.contains("\n") || value.contains("\r");
        String v = value.replace("\"", "\"\"");
        return quote ? "\"" + v + "\"" : v;
    }
}
