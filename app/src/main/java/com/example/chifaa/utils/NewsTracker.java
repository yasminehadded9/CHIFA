package com.example.chifaa.utils;

import android.content.Context;
import android.content.SharedPreferences;

import com.example.chifaa.models.DataRequest;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Pastilles « nouveau » côté utilisatrice, calculées sur le téléphone (rien n'est envoyé au serveur) :
 *  - Bibliothèque : fiches validées arrivées depuis la dernière visite et pas encore lues ;
 *  - Annuaire : services ajoutés depuis la dernière ouverture de l'annuaire ;
 *  - Mes données : demande (correction, suppression) à laquelle l'équipe a répondu.
 *
 * Au premier calcul, tout ce qui existe déjà sert de point de départ (aucune pastille
 * pour le contenu présent à l'installation). Les ensembles sont propres à chaque compte.
 */
public class NewsTracker {

    private static final String PREFS = "chifaa_news";
    private final SharedPreferences prefs;
    private final String suffix;

    public NewsTracker(Context context, String userPid) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        suffix = "_" + userPid;
    }

    // ------------------------------------------------------------ logique pure (testée)

    /** Éléments présents qui n'étaient pas connus. */
    public static Set<String> newIds(Collection<String> current, Collection<String> known) {
        Set<String> out = new HashSet<>(current);
        out.removeAll(known);
        return out;
    }

    /** Demandes traitées par l'équipe (correction ou suppression closes) : leurs identifiants. */
    public static Set<String> answeredRequestIds(List<DataRequest> requests) {
        Set<String> out = new HashSet<>();
        for (DataRequest r : requests) {
            boolean handledByTeam = DataRequest.RECTIFICATION.equals(r.recordType)
                    || DataRequest.DELETION.equals(r.recordType);
            if (handledByTeam && r.closedAt != null) out.add(r.requestId);
        }
        return out;
    }

    /** Texte d'une pastille : rien sous 1, « 9+ » au-delà de 9. */
    public static String badgeText(int n) {
        if (n <= 0) return "";
        return n > 9 ? "9+" : String.valueOf(n);
    }

    // ---------------------------------------------------------------- Bibliothèque

    /** Nouvelles fiches : visibles, ni connues au départ, ni déjà lues. */
    public Set<String> newKb(Set<String> visible, Set<String> viewed) {
        Set<String> known = known("kb", visible);
        known.addAll(viewed);
        return newIds(visible, known);
    }

    // -------------------------------------------------------------------- Annuaire

    public int newOrganisations(Set<String> current) {
        return newIds(current, known("org", current)).size();
    }

    /** L'annuaire a été ouvert : tous les services actuels sont vus. */
    public void markOrganisationsSeen(Set<String> current) {
        put("org", new HashSet<>(current));
    }

    // ---------------------------------------------------------------- Mes données

    public int answeredRequests(List<DataRequest> requests) {
        Set<String> answered = answeredRequestIds(requests);
        return newIds(answered, known("req", answered)).size();
    }

    public void markRequestsSeen(List<DataRequest> requests) {
        Set<String> known = get("req");
        Set<String> all = known == null ? new HashSet<String>() : known;
        all.addAll(answeredRequestIds(requests));
        put("req", all);
    }

    // --------------------------------------------------------------------- stockage

    /** Ensemble connu ; s'il n'existe pas encore, l'état actuel devient le point de départ. */
    private Set<String> known(String name, Set<String> baseline) {
        Set<String> k = get(name);
        if (k == null) {
            k = new HashSet<>(baseline);
            put(name, k);
        }
        return new HashSet<>(k);
    }

    private Set<String> get(String name) {
        Set<String> s = prefs.getStringSet(name + suffix, null);
        return s == null ? null : new HashSet<>(s);
    }

    private void put(String name, Set<String> values) {
        prefs.edit().putStringSet(name + suffix, new HashSet<>(values)).apply();
    }
}
