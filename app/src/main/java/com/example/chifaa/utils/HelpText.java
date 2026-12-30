package com.example.chifaa.utils;

import android.content.Context;

import com.example.chifaa.R;
import com.example.chifaa.network.CatalogSync;

/**
 * Textes des numéros d'aide (carte de détresse, aide rapide).
 * Les numéros sont FOURNIS PAR L'ÉQUIPE CHIFAA dans le back-office (équipe contenu) et
 * arrivent avec le catalogue ; l'appli n'en invente aucun. Sans numéro saisi : une consigne
 * sans numéro.
 */
public final class HelpText {

    private HelpText() { }

    /** @param texts contexte des textes (langue de la conversation) ; @param app contexte de l'appli */
    public static String emergency(Context texts, Context app) {
        String n = CatalogSync.emergencyNumber(app);
        return n == null ? texts.getString(R.string.chat_distress_emergency)
                : texts.getString(R.string.chat_distress_emergency_fmt, n);
    }

    public static String listening(Context texts, Context app) {
        String n = CatalogSync.listeningLine(app);
        return n == null ? texts.getString(R.string.chat_distress_resource)
                : texts.getString(R.string.chat_distress_resource_fmt, n);
    }
}
