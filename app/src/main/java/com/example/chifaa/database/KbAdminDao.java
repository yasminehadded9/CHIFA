package com.example.chifaa.database;

import android.content.Context;

import com.example.chifaa.models.KbItem;
import com.example.chifaa.network.ApiClient;
import com.example.chifaa.network.Json;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Validation des contenus (B2) via l'API : brouillons (équipe contenu), validation et retrait
 * (relecteur clinique). Le serveur contrôle le rôle à chaque requête et journalise les actions.
 * Une fiche validée ne se modifie jamais : on crée une nouvelle version (vX.Y+1).
 */
public class KbAdminDao {

    public static final String DRAFT = "Draft";
    public static final String RETIRED = "Retired";

    private final ApiClient api;

    public KbAdminDao(Context context) {
        api = ApiClient.get(context);
    }

    public List<KbItem> list(String status, String keyword) {
        StringBuilder path = new StringBuilder("/admin/kb?");
        if (status != null) path.append("status=").append(ApiClient.q(status)).append('&');
        if (keyword != null && !keyword.trim().isEmpty()) path.append("q=").append(ApiClient.q(keyword.trim()));
        List<KbItem> list = new ArrayList<>();
        for (JSONObject o : Json.objects(api.getArray(path.toString(), ApiClient.Auth.STAFF))) list.add(item(o));
        return list;
    }

    public KbItem get(String contentId) {
        return item(api.getObject("/admin/kb/" + ApiClient.q(contentId), ApiClient.Auth.STAFF));
    }

    /** Fiche et version précédente (celle qu'elle remplace), en un appel. */
    public KbItem[] getWithPrevious(String contentId) {
        JSONObject o = api.getObject("/admin/kb/" + ApiClient.q(contentId), ApiClient.Auth.STAFF);
        JSONObject prev = o.optJSONObject("previous_version");
        return new KbItem[]{item(o), prev == null ? null : item(prev)};
    }

    public String createDraft(KbItem k) {
        return Json.str(api.postObject("/admin/kb", body(k), ApiClient.Auth.STAFF), "content_id");
    }

    public void updateDraft(String contentId, KbItem k) {
        api.put("/admin/kb/" + ApiClient.q(contentId), body(k), ApiClient.Auth.STAFF);
    }

    /** Nouvelle version en brouillon (ou le brouillon déjà en cours) ; renvoie son identifiant. */
    public String createNewVersion(String contentId) {
        return Json.str(api.postObject("/admin/kb/" + ApiClient.q(contentId) + "/new-version", null, ApiClient.Auth.STAFF), "content_id");
    }

    /** Validation : date de revue = aujourd'hui et code du relecteur = membre connecté (fixés par le serveur). */
    public void approve(String contentId, String expiryDate, String evidenceLevel) {
        api.post("/admin/kb/" + ApiClient.q(contentId) + "/approve",
                Json.obj("expiry_date", expiryDate, "evidence_level", evidenceLevel), ApiClient.Auth.STAFF);
    }

    public void retire(String contentId) {
        api.post("/admin/kb/" + ApiClient.q(contentId) + "/retire", null, ApiClient.Auth.STAFF);
    }

    private static JSONObject body(KbItem k) {
        return Json.obj("title", k.title, "topic", k.topic, "language", k.language, "content_text", k.contentText,
                "source_type", k.sourceType, "source_reference", k.sourceReference,
                "evidence_level", k.evidenceLevel, "local_applicability", k.localApplicability);
    }

    static KbItem item(JSONObject o) {
        KbItem k = new KbItem();
        k.contentId = Json.str(o, "content_id");
        k.title = Json.str(o, "title");
        k.topic = Json.str(o, "topic");
        k.language = Json.str(o, "language");
        k.contentText = Json.str(o, "content_text");
        k.sourceType = Json.str(o, "source_type");
        k.sourceReference = Json.str(o, "source_reference");
        k.evidenceLevel = Json.str(o, "evidence_level");
        k.reviewDate = Json.str(o, "review_date");
        k.expiryDate = Json.str(o, "expiry_date");
        k.contentVersion = Json.str(o, "content_version");
        k.fictional = Json.bool(o, "is_fictional", true);
        k.approvalStatus = Json.str(o, "approval_status");
        k.clinicalReviewer = Json.str(o, "clinical_reviewer");
        k.localApplicability = Json.str(o, "local_applicability");
        k.supersededBy = Json.str(o, "superseded_by");
        return k;
    }
}
