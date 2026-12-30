package com.example.chifaa;

import static org.junit.Assert.assertEquals;

import com.example.chifaa.utils.ExportFormat;

import org.junit.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Tests de l'export "Mes données" (JSON et CSV). */
public class ExportFormatTest {

    private static Map<String, String> meta() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("date", "2026-11-25T15:00:00Z");
        return m;
    }

    private static Map<String, List<Map<String, String>>> sections() {
        Map<String, String> row = new LinkedHashMap<>();
        row.put("texte", "Il a dit \"bonjour\"; puis\nau revoir");
        row.put("vide", null);
        row.put("arabe", "مرحبا");
        List<Map<String, String>> rows = new ArrayList<>();
        rows.add(row);
        Map<String, List<Map<String, String>>> s = new LinkedHashMap<>();
        s.put("messages", rows);
        s.put("vide", new ArrayList<Map<String, String>>());
        return s;
    }

    @Test
    public void jsonEchappeLesCaracteresSpeciaux() {
        String json = ExportFormat.toJson(meta(), sections());
        assertEquals(true, json.contains("\"texte\": \"Il a dit \\\"bonjour\\\"; puis\\nau revoir\""));
        assertEquals(true, json.contains("\"vide\": null"));
        assertEquals(true, json.contains("\"arabe\": \"مرحبا\""));
        assertEquals(true, json.contains("\"vide\": []"));
        assertEquals(true, json.trim().startsWith("{") && json.trim().endsWith("}"));
    }

    @Test
    public void csvProtegeLesPointsVirgulesEtGuillemets() {
        String csv = ExportFormat.toCsv(meta(), sections());
        assertEquals(true, csv.startsWith("\uFEFFsection;ligne;champ;valeur\n"));
        assertEquals(true, csv.contains("messages;1;texte;\"Il a dit \"\"bonjour\"\"; puis\nau revoir\""));
        assertEquals(true, csv.contains("messages;1;vide;\n"));
        assertEquals(true, csv.contains("messages;1;arabe;مرحبا\n"));
    }
}
