package com.example.chifaa.utils;

import android.content.Context;

import androidx.appcompat.app.AppCompatActivity;

/**
 * Base de tous les écrans : applique la taille de texte choisie dans le Profil.
 * (La langue de l'interface reste gérée par AppCompat, qui s'applique par-dessus.)
 */
public abstract class ChifaaActivity extends AppCompatActivity {

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(TextScale.wrap(newBase));
    }
}
