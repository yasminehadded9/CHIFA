package com.example.chifaa.database;

import android.content.Context;

import com.example.chifaa.models.Appointment;
import com.example.chifaa.network.ApiClient;
import com.example.chifaa.network.Json;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Rendez-vous médicaux (extension, carte « Aujourd'hui ») via l'API.
 * Heure LOCALE du téléphone ("yyyy-MM-ddTHH:mm") ; consentement santé exigé par le serveur.
 */
public class AppointmentDao {

    private static final DateTimeFormatter MINUTE = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");

    private final ApiClient api;

    public AppointmentDao(Context context) {
        api = ApiClient.get(context);
    }

    private static String now() {
        return LocalDateTime.now().format(MINUTE);
    }

    /** Prochain rendez-vous à venir, ou null. */
    public Appointment next() {
        List<Appointment> l = list("next");
        return l.isEmpty() ? null : l.get(0);
    }

    public List<Appointment> upcoming() {
        return list("upcoming");
    }

    public List<Appointment> all() {
        return list("all");
    }

    private List<Appointment> list(String scope) {
        JSONArray a = api.getArray("/me/health/appointments?scope=" + scope + "&now=" + ApiClient.q(now()), ApiClient.Auth.USER);
        List<Appointment> list = new ArrayList<>();
        for (JSONObject o : Json.objects(a)) {
            Appointment ap = new Appointment();
            ap.appointmentId = Json.str(o, "appointment_id");
            ap.at = Json.str(o, "at");
            ap.label = Json.str(o, "label");
            list.add(ap);
        }
        return list;
    }

    public void add(String at, String label) {
        String l = label == null || label.trim().isEmpty() ? null : label.trim();
        api.post("/me/health/appointments", Json.obj("at", at, "label", l, "now", now()), ApiClient.Auth.USER);
    }

    public void delete(String appointmentId) {
        api.delete("/me/health/appointments/" + ApiClient.q(appointmentId), ApiClient.Auth.USER);
    }
}
