package com.example.chifaa.backoffice;

import android.content.Intent;
import android.widget.Toast;


import com.example.chifaa.R;
import com.example.chifaa.utils.ChifaaActivity;

/**
 * Base commune de tous les écrans du back-office (sauf la connexion).
 *
 *  - à chaque retour sur l'écran : la session doit exister et ne pas avoir expiré
 *    (15 min d'inactivité), sinon retour à la connexion ;
 *  - chaque écran déclare le droit nécessaire (isAllowed) : un rôle qui n'a pas
 *    ce droit est renvoyé, même s'il connaît le nom de l'écran ;
 *  - chaque toucher prolonge la session (onUserInteraction).
 */
public abstract class StaffBaseActivity extends ChifaaActivity {

    protected StaffSession staffSession;

    /** Droit nécessaire pour ouvrir cet écran (rôle connecté en paramètre). */
    protected abstract boolean isAllowed(String role);

    protected String staffId() { return staffSession.getStaffId(); }

    protected String role() { return staffSession.getRole(); }

    @Override
    protected void onResume() {
        super.onResume();
        if (staffSession == null) staffSession = new StaffSession(this);
        if (!staffSession.isValid()) {
            staffSession.logout();
            Toast.makeText(this, R.string.bo_session_expired, Toast.LENGTH_LONG).show();
            retourConnexion();
            return;
        }
        if (!isAllowed(staffSession.getRole())) {
            Toast.makeText(this, R.string.bo_not_allowed, Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        staffSession.touch();
    }

    @Override
    public void onUserInteraction() {
        super.onUserInteraction();
        if (staffSession != null && staffSession.isValid()) staffSession.touch();
    }

    /** Vérifie la session avant une action (l'écran a pu rester ouvert longtemps). */
    protected boolean sessionOk() {
        if (staffSession != null && staffSession.isValid()) return true;
        if (staffSession != null) staffSession.logout();
        Toast.makeText(this, R.string.bo_session_expired, Toast.LENGTH_LONG).show();
        retourConnexion();
        return false;
    }

    protected void retourConnexion() {
        Intent i = new Intent(this, StaffLoginActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(i);
        finish();
    }
}
