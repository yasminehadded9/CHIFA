package com.example.chifaa.database;

import android.content.Context;

import com.example.chifaa.models.Organisation;
import com.example.chifaa.network.ApiClient;
import com.example.chifaa.network.CatalogSync;
import com.example.chifaa.network.Json;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Gestion de l'annuaire (B4) via l'API : ajout, modification, vérification.
 * Le serveur signale les services non vérifiés depuis plus de 12 mois (outdated).
 * Après chaque modification, la copie hors ligne du téléphone est resynchronisée.
 */
public class DirectoryAdminDao {

    private final Context context;
    private final ApiClient api;

    public DirectoryAdminDao(Context context) {
        this.context = context.getApplicationContext();
        api = ApiClient.get(context);
    }

    /** Services, les plus anciennement vérifiés d'abord. */
    public List<Organisation> list(boolean onlyOutdated, String keyword) {
        StringBuilder path = new StringBuilder("/admin/organisations?");
        if (onlyOutdated) path.append("outdated=true&");
        if (keyword != null && !keyword.trim().isEmpty()) path.append("q=").append(ApiClient.q(keyword.trim()));
        List<Organisation> list = new ArrayList<>();
        for (JSONObject o : Json.objects(api.getArray(path.toString(), ApiClient.Auth.STAFF))) list.add(org(o));
        return list;
    }

    public int countOutdated() {
        return list(true, null).size();
    }

    /** Ajout : le serveur attribue l'identifiant ORG-###. */
    public String create(Organisation o) {
        JSONObject body = body(o);
        try {
            body.put("verified_date", o.verifiedDate).put("verification_method", o.verificationMethod);
        } catch (org.json.JSONException e) {
            throw new IllegalArgumentException(e);
        }
        String id = Json.str(api.postObject("/admin/organisations", body, ApiClient.Auth.STAFF), "org_id");
        resync();
        return id;
    }

    /** Modification des informations : la date de vérification n'est PAS changée (action à part). */
    public void update(String orgId, Organisation o) {
        api.put("/admin/organisations/" + ApiClient.q(orgId), body(o), ApiClient.Auth.STAFF);
        resync();
    }

    public void verify(String orgId, String dateIso, String method) {
        api.post("/admin/organisations/" + ApiClient.q(orgId) + "/verify",
                Json.obj("verified_date", dateIso, "verification_method", method), ApiClient.Auth.STAFF);
        resync();
    }

    /** Numéros d'aide actuels : [urgence, ligne d'écoute] (null = pas encore saisi). */
    public String[] helpResources() {
        org.json.JSONObject r = api.getObject("/admin/help-resources", ApiClient.Auth.STAFF);
        org.json.JSONObject e = r.optJSONObject("emergency"), l = r.optJSONObject("listening_line");
        return new String[]{e == null ? null : Json.str(e, "phone"), l == null ? null : Json.str(l, "phone")};
    }

    /** Enregistre les numéros fournis par l'équipe CHIFAA (vide = retiré). @throws ApiException invalid_phone */
    public void saveHelpResources(String emergency, String listeningLine) {
        api.put("/admin/help-resources", Json.obj("emergency", emergency, "listening_line", listeningLine), ApiClient.Auth.STAFF);
        resync();   // la copie hors ligne (et donc la carte de détresse) suit
    }

    private void resync() {
        try {
            CatalogSync.sync(context);
        } catch (RuntimeException ignored) {
            // la copie locale sera mise à jour à la prochaine synchronisation
        }
    }

    private static JSONObject body(Organisation o) {
        return Json.obj("org_name", o.name, "service_type", o.serviceType, "governorate", o.governorate,
                "contact_phone", o.phone, "address", o.address, "cost", o.cost, "languages", Json.array(o.languages));
    }

    static Organisation org(JSONObject o) {
        Organisation g = new Organisation();
        g.orgId = Json.str(o, "org_id");
        g.name = Json.str(o, "org_name");
        g.serviceType = Json.str(o, "service_type");
        g.governorate = Json.str(o, "governorate");
        g.phone = Json.str(o, "contact_phone");
        g.address = Json.str(o, "address");
        g.cost = Json.str(o, "cost");
        g.verifiedDate = Json.str(o, "verified_date");
        g.verificationMethod = Json.str(o, "verification_method");
        g.languages = Json.strings(o.optJSONArray("languages"));
        return g;
    }
}
