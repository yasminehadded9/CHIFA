package com.example.chifaa.database;

import android.content.Context;

import com.example.chifaa.models.JournalEntry;
import com.example.chifaa.network.ApiClient;
import com.example.chifaa.network.Json;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Journal de bien-être (extension) via l'API. Le texte est chiffré par le serveur (AES-256-GCM)
 * et n'est renvoyé déchiffré qu'à son autrice.
 */
public class JournalDao {

    private final ApiClient api;

    public JournalDao(Context context) {
        api = ApiClient.get(context);
    }

    public List<JournalEntry> list() {
        List<JournalEntry> list = new ArrayList<>();
        for (JSONObject o : Json.objects(api.getArray("/me/journal", ApiClient.Auth.USER))) {
            JournalEntry e = new JournalEntry();
            e.entryId = Json.str(o, "entry_id");
            e.date = Json.str(o, "date");
            e.mood = Json.integer(o, "mood");
            e.text = Json.str(o, "text");
            list.add(e);
        }
        return list;
    }

    /** @param mood 1–5, ou 0 / négatif = pas d'humeur */
    public void add(String date, int mood, String text) {
        api.post("/me/journal", Json.obj("date", date, "mood", mood >= 1 ? mood : null, "text", text), ApiClient.Auth.USER);
    }

    public void delete(String entryId) {
        api.delete("/me/journal/" + ApiClient.q(entryId), ApiClient.Auth.USER);
    }
}
