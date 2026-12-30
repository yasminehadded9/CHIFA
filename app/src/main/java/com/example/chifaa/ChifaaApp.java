package com.example.chifaa;

import android.app.Application;
import android.net.ConnectivityManager;
import android.net.Network;

import com.example.chifaa.network.CatalogSync;

/**
 * Application : au démarrage et à CHAQUE retour du réseau, la copie hors ligne
 * (fiches, annuaire, modules du jeu) est resynchronisée avec l'API (section 6).
 */
public class ChifaaApp extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        CatalogSync.syncInBackground(this);
        ConnectivityManager cm = getSystemService(ConnectivityManager.class);
        if (cm != null) {
            cm.registerDefaultNetworkCallback(new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(Network network) {
                    CatalogSync.syncInBackground(ChifaaApp.this);
                }
            });
        }
    }
}
