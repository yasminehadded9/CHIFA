package com.example.chifaa.database;

import android.content.Context;

import com.example.chifaa.models.ConsentRecord;
import com.example.chifaa.models.DataRequest;
import com.example.chifaa.network.ApiClient;
import com.example.chifaa.network.Json;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Mes données (M7) via l'API : consentements (voir, retirer, redonner) et demandes.
 * Un retrait ne supprime rien : le serveur garde le consentement (statut Withdrawn + date) comme preuve.
 */
public class MyDataDao {

    private final ApiClient api;

    public MyDataDao(Context context) {
        api = ApiClient.get(context);
    }

    public List<ConsentRecord> getConsents() {
        return consents(api.getArray("/me/consents", ApiClient.Auth.USER));
    }

    public void withdrawConsent(String consentId) {
        api.post("/me/consents/" + ApiClient.q(consentId) + "/withdraw", null, ApiClient.Auth.USER);
    }

    public void giveConsent(String purpose) {
        api.post("/me/consents", Json.obj("purpose", purpose), ApiClient.Auth.USER);
    }

    public boolean hasActiveConsent(String purpose) {
        for (ConsentRecord c : getConsents()) {
            if (purpose.equals(c.purpose) && "Given".equals(c.status)) return true;
        }
        return false;
    }

    public List<DataRequest> getRequests() {
        return requests(api.getArray("/me/requests", ApiClient.Auth.USER));
    }

    public DataRequest getPendingDeletion() {
        return pending(DataRequest.DELETION);
    }

    public DataRequest getPendingRectification() {
        return pending(DataRequest.RECTIFICATION);
    }

    private DataRequest pending(String type) {
        for (DataRequest r : getRequests()) {
            if (type.equals(r.recordType) && r.isOpen()) return r;
        }
        return null;
    }

    /** Demande de suppression (le serveur évite les doublons). */
    public void requestDeletion() {
        api.post("/me/requests", Json.obj("type", "deletion"), ApiClient.Auth.USER);
    }

    public void requestRectification(String detail) {
        api.post("/me/requests", Json.obj("type", "rectification", "detail", detail.trim()), ApiClient.Auth.USER);
    }

    static List<ConsentRecord> consents(JSONArray a) {
        List<ConsentRecord> list = new ArrayList<>();
        for (JSONObject o : Json.objects(a)) {
            ConsentRecord c = new ConsentRecord();
            c.consentId = Json.str(o, "consent_id");
            c.purpose = Json.str(o, "purpose");
            c.version = Json.str(o, "version");
            c.status = Json.str(o, "status");
            c.givenAt = Json.str(o, "given_at");
            c.withdrawnAt = Json.str(o, "withdrawn_at");
            c.captureMethod = Json.str(o, "capture_method");
            list.add(c);
        }
        return list;
    }

    static List<DataRequest> requests(JSONArray a) {
        List<DataRequest> list = new ArrayList<>();
        for (JSONObject o : Json.objects(a)) {
            DataRequest r = new DataRequest();
            r.requestId = Json.str(o, "request_id");
            r.recordType = Json.str(o, "record_type");
            r.receivedAt = Json.str(o, "received_at");
            r.closedAt = Json.str(o, "closed_at");
            r.outcome = Json.str(o, "outcome");
            r.userPid = Json.str(o, "user_pid");
            r.handledBy = Json.str(o, "handled_by");
            r.inpdpNotified = Json.bool(o, "inpdp_notified", false);
            list.add(r);
        }
        return list;
    }
}
