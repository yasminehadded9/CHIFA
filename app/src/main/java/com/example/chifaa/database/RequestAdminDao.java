package com.example.chifaa.database;

import android.content.Context;

import com.example.chifaa.models.DataRequest;
import com.example.chifaa.network.ApiClient;
import com.example.chifaa.network.Json;

import java.util.List;

/**
 * Demandes des utilisatrices (B5) via l'API. La suppression d'un compte est exécutée par le
 * serveur en une transaction : cascade sur les données personnelles, preuves conservées sans lien.
 */
public class RequestAdminDao {

    public static final String FILTER_OPEN = "open";
    public static final String FILTER_CLOSED = "closed";

    private final ApiClient api;

    public RequestAdminDao(Context context) {
        api = ApiClient.get(context);
    }

    public List<DataRequest> list(String filter) {
        String path = filter == null ? "/admin/requests" : "/admin/requests?filter=" + ApiClient.q(filter);
        return MyDataDao.requests(api.getArray(path, ApiClient.Auth.STAFF));
    }

    /** Une demande (consultation journalisée par le serveur). */
    public DataRequest get(String requestId) {
        org.json.JSONArray one = new org.json.JSONArray().put(api.getObject("/admin/requests/" + ApiClient.q(requestId), ApiClient.Auth.STAFF));
        return MyDataDao.requests(one).get(0);
    }

    public int countOpen() {
        return list(FILTER_OPEN).size();
    }

    public void takeCharge(String requestId) {
        api.post("/admin/requests/" + ApiClient.q(requestId) + "/take", null, ApiClient.Auth.STAFF);
    }

    public void close(String requestId, String answer, boolean inpdpNotified) {
        api.post("/admin/requests/" + ApiClient.q(requestId) + "/close",
                Json.obj("answer", answer, "inpdp_notified", inpdpNotified), ApiClient.Auth.STAFF);
    }

    public void executeDeletion(String requestId, String answer) {
        api.post("/admin/requests/" + ApiClient.q(requestId) + "/execute-deletion", Json.obj("answer", answer), ApiClient.Auth.STAFF);
    }
}
