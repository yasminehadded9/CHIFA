package com.example.chifaa.backoffice;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.example.chifaa.R;
import com.example.chifaa.activities.WelcomeActivity;
import com.example.chifaa.database.StaffDao;
import com.example.chifaa.models.StaffMember;
import com.example.chifaa.network.Async;
import com.example.chifaa.utils.AppConstants;
import com.example.chifaa.utils.LabelUtils;
import com.example.chifaa.utils.UiUtils;
import com.example.chifaa.utils.ValidationUtils;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

/**
 * Profil d'un membre de l'équipe, EN LIBRE-SERVICE (tous les rôles) :
 *  - son compte (code, identifiant, rôle, date de création, double authentification) ;
 *  - ce que son rôle permet, et seulement cela (même matrice que le serveur) ;
 *  - changement de SON mot de passe, avec le mot de passe actuel.
 * L'administrateur crée et désactive les comptes mais ne connaît ni ne remplace
 * le mot de passe d'un collègue.
 */
public class StaffProfileActivity extends StaffBaseActivity {

    private StaffDao dao;
    private TextInputLayout tilCurrent, tilNew, tilConfirm;
    private TextInputEditText etCurrent, etNew, etConfirm;

    @Override
    protected boolean isAllowed(String role) {
        return role != null;   // chacun son propre profil
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_staff_profile);
        UiUtils.setupHeader(this, 0, R.string.bo_profile_title, R.string.bo_profile_subtitle);
        dao = new StaffDao(this);
        tilCurrent = findViewById(R.id.tilCurrent);
        tilNew = findViewById(R.id.tilNew);
        tilConfirm = findViewById(R.id.tilConfirm);
        etCurrent = findViewById(R.id.etCurrent);
        etNew = findViewById(R.id.etNew);
        etConfirm = findViewById(R.id.etConfirm);
        UiUtils.clearErrorOnInput(tilCurrent);
        UiUtils.clearErrorOnInput(tilNew);
        UiUtils.clearErrorOnInput(tilConfirm);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!staffSession.isValid()) return;
        afficherDroits(role());
        Async.run(this, dao::me, this::afficherCompte);
    }

    private void afficherCompte(StaffMember me) {
        if (me.role != null && !me.role.equals(role())) {
            staffSession.setRole(me.role);
            afficherDroits(me.role);
        }
        String roleLabel = LabelUtils.label(this, R.array.staff_roles, AppConstants.STAFF_ROLES, me.role);
        ((TextView) findViewById(R.id.tvAvatar)).setText(StaffRoles.prefix(me.role));
        ((TextView) findViewById(R.id.tvLogin)).setText(me.login);
        ((TextView) findViewById(R.id.tvRole)).setText(getString(R.string.bo_profile_role_fmt, me.staffId, roleLabel));
        ((TextView) findViewById(R.id.tvMeta)).setText(getString(R.string.bo_profile_meta_fmt,
                LabelUtils.mediumDateTimeUtc(me.createdAt),
                getString(me.mfaEnabled ? R.string.bo_profile_mfa_on : R.string.bo_profile_mfa_off)));
    }

    /** Liste lisible des droits du rôle (la même matrice que le serveur, qui la revérifie). */
    private void afficherDroits(String role) {
        LinearLayout list = findViewById(R.id.rightsList);
        list.removeAllViews();
        droit(list, StaffRoles.canManageAccounts(role), R.drawable.ic_groups, R.string.bo_right_accounts);
        droit(list, StaffRoles.canEditContent(role), R.drawable.ic_edit, R.string.bo_right_edit_content);
        droit(list, StaffRoles.canReviewContent(role), R.drawable.ic_check_circle, R.string.bo_right_review_content);
        droit(list, StaffRoles.canReviewAnswers(role), R.drawable.ic_chat, R.string.bo_right_review_answers);
        droit(list, StaffRoles.canHandleSafety(role), R.drawable.ic_warning, R.string.bo_right_safety);
        droit(list, StaffRoles.canManageDirectory(role), R.drawable.ic_place, R.string.bo_right_directory);
        droit(list, StaffRoles.canManageGame(role), R.drawable.ic_school, R.string.bo_right_game);
        droit(list, StaffRoles.canHandleRequests(role), R.drawable.ic_shield, R.string.bo_right_requests);
        droit(list, StaffRoles.canSeeConsents(role), R.drawable.ic_check_circle, R.string.bo_right_consents);
        droit(list, StaffRoles.canSeeIdentities(role), R.drawable.ic_lock, R.string.bo_right_identities);
        droit(list, StaffRoles.canSeeAccessLog(role), R.drawable.ic_history, R.string.bo_right_log);
        droit(list, StaffRoles.canSeeStats(role), R.drawable.ic_chart, R.string.bo_right_stats);
        droit(list, true, R.drawable.ic_person, R.string.bo_right_own_profile);
    }

    private void droit(LinearLayout list, boolean allowed, int icon, int text) {
        if (!allowed) return;
        View row = getLayoutInflater().inflate(R.layout.item_home_row, list, false);
        int color = ContextCompat.getColor(this, R.color.brand_plum);
        ImageView iv = row.findViewById(R.id.rowIcon);
        iv.setImageResource(icon);
        iv.setImageTintList(ColorStateList.valueOf(color));
        row.findViewById(R.id.rowIconBg).setBackgroundTintList(
                ColorStateList.valueOf(ColorUtils.setAlphaComponent(color, 30)));
        ((TextView) row.findViewById(R.id.rowTitle)).setText(text);
        row.findViewById(R.id.rowMeta).setVisibility(View.GONE);
        // Ligne d'information (pas de navigation) : pas de chevron cliquable
        row.setClickable(false);
        row.setBackground(null);
        View chevron = ((LinearLayout) row).getChildAt(((LinearLayout) row).getChildCount() - 1);
        chevron.setVisibility(View.GONE);
        list.addView(row);
    }

    /** android:onClick de « Enregistrer le nouveau mot de passe ». */
    public void changerMotDePasse(View v) {
        if (!sessionOk()) return;
        String current = texte(etCurrent);
        String next = texte(etNew);
        String confirm = texte(etConfirm);
        boolean ok = true;
        if (current.isEmpty()) {
            tilCurrent.setError(getString(R.string.bo_profile_error_current_empty));
            ok = false;
        }
        if (!BoUi.showPasswordResult(this, ValidationUtils.validateStaffPassword(next, confirm), tilNew, tilConfirm)) {
            ok = false;
        }
        if (ok && next.equals(current)) {
            tilNew.setError(getString(R.string.bo_profile_error_same));
            ok = false;
        }
        if (!ok) {
            UiUtils.shake(findViewById(R.id.btnChangePassword));
            return;
        }
        // Le serveur vérifie le mot de passe actuel (bcrypt) et ferme les autres sessions
        Async.exec(this, () -> dao.changePassword(current, next), () -> {
            etCurrent.setText(null);
            etNew.setText(null);
            etConfirm.setText(null);
            Toast.makeText(this, R.string.bo_password_changed, Toast.LENGTH_LONG).show();
        }, e -> {
            if (e.is("wrong_current_password")) {
                UiUtils.showFieldError(tilCurrent, getString(R.string.bo_profile_error_current));
                return true;
            }
            if (e.is("same_password")) {
                UiUtils.showFieldError(tilNew, getString(R.string.bo_profile_error_same));
                return true;
            }
            if (e.is("weak_password")) {
                UiUtils.showFieldError(tilNew, getString(R.string.bo_helper_password));
                return true;
            }
            return false;
        });
    }

    /** android:onClick de « Se déconnecter » : session fermée sur le serveur, puis accueil. */
    public void seDeconnecter(View v) {
        final Runnable quitter = () -> {
            staffSession.logout();
            Intent i = new Intent(this, WelcomeActivity.class);
            i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(i);
            finish();
        };
        // Hors ligne : la session est au moins effacée du téléphone
        Async.exec(this, () -> dao.logout(), quitter, e -> {
            quitter.run();
            return true;
        });
    }

    private static String texte(TextInputEditText et) {
        return et.getText() == null ? "" : et.getText().toString();
    }
}
