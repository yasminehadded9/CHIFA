package com.example.chifaa.backoffice;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.View;
import android.widget.AutoCompleteTextView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import com.example.chifaa.R;
import java.util.List;
import com.example.chifaa.database.StaffDao;
import com.example.chifaa.network.Async;
import com.example.chifaa.models.StaffMember;
import com.example.chifaa.utils.AppConstants;
import com.example.chifaa.utils.LabelUtils;
import com.example.chifaa.utils.UiUtils;
import com.example.chifaa.utils.ValidationUtils;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

/**
 * B1 — Comptes du personnel (administrateur uniquement).
 * Créer un compte (identifiant, rôle, mot de passe provisoire), désactiver / réactiver,
 * définir un nouveau mot de passe. Un compte n'est JAMAIS supprimé (déclencheur SQLite).
 */
public class StaffAccountsActivity extends StaffBaseActivity {

    private StaffDao dao;
    private LinearLayout container;

    @Override
    protected boolean isAllowed(String role) {
        return StaffRoles.canManageAccounts(role);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_staff_accounts);
        UiUtils.setupHeader(this, 0, R.string.bo_accounts_title, R.string.bo_accounts_subtitle);
        dao = new StaffDao(this);
        container = findViewById(R.id.accountsContainer);
        // Depuis l'accueil (« rôle sans membre actif ») : formulaire de création ouvert directement
        if (savedInstanceState == null && getIntent().getBooleanExtra(EXTRA_NEW, false)) formulaire();
    }

    /** Ouvre directement le formulaire « Nouveau compte ». */
    public static final String EXTRA_NEW = "open_new_account";

    @Override
    protected void onResume() {
        super.onResume();
        afficherComptes();
    }

    private void afficherComptes() {
        Async.run(this, dao::list, this::afficherComptes);
    }

    private void afficherComptes(List<StaffMember> list) {
        container.removeAllViews();
        String me = new StaffSession(this).getStaffId();
        for (final StaffMember m : list) {
            View card = getLayoutInflater().inflate(R.layout.item_staff, container, false);
            ((TextView) card.findViewById(R.id.tvCode)).setText(m.staffId);
            boolean isMe = m.staffId.equals(me);
            ((TextView) card.findViewById(R.id.tvLogin)).setText(isMe
                    ? m.login + " (" + getString(R.string.bo_you) + ")" : m.login);
            ((TextView) card.findViewById(R.id.tvRole)).setText(getString(R.string.bo_account_meta_fmt,
                    LabelUtils.label(this, R.array.staff_roles, AppConstants.STAFF_ROLES, m.role),
                    LabelUtils.mediumDateTimeUtc(m.createdAt)));

            TextView status = card.findViewById(R.id.tvStatus);
            status.setText(m.active ? R.string.bo_active : R.string.bo_inactive);
            int fg = m.active ? R.color.state_success : R.color.text_secondary;
            int bg = m.active ? R.color.state_success_soft : R.color.surface_variant;
            status.setTextColor(ContextCompat.getColor(this, fg));
            status.setBackgroundResource(R.drawable.bg_badge_optional);
            status.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(this, bg)));
            card.setAlpha(m.active ? 1f : 0.6f);

            MaterialButton toggle = card.findViewById(R.id.btnToggle);
            toggle.setText(m.active ? R.string.bo_deactivate : R.string.bo_reactivate);
            toggle.setOnClickListener(v -> basculer(m, isMe));

            container.addView(card);
        }
    }

    private void basculer(StaffMember m, boolean isMe) {
        if (!sessionOk()) return;
        if (isMe && m.active) {
            // Garde-fou : l'administrateur ne peut pas se bloquer lui-même
            Toast.makeText(this, R.string.bo_cannot_deactivate_self, Toast.LENGTH_LONG).show();
            return;
        }
        // Le serveur trace la modification (journal d'accès) ; un compte n'est jamais supprimé
        Async.exec(this, () -> dao.setActive(m.staffId, !m.active), this::afficherComptes, e -> {
            if (!e.is("cannot_disable_self")) return false;
            Toast.makeText(this, R.string.bo_cannot_deactivate_self, Toast.LENGTH_LONG).show();
            return true;
        });
    }

    /** android:onClick du bouton "Nouveau compte". */
    public void nouveauCompte(View v) {
        formulaire();
    }

    /**
     * Nouveau compte (identifiant, rôle, mot de passe initial). Le bouton "Créer" ne ferme la
     * boîte que si tout est valide. Ensuite, chaque membre change LUI-MÊME son mot de passe
     * depuis son profil : l'administrateur ne peut ni le voir ni le remplacer.
     */
    private void formulaire() {
        if (!sessionOk()) return;
        final View form = getLayoutInflater().inflate(R.layout.dialog_staff_form, null);
        final TextInputLayout tilLogin = form.findViewById(R.id.tilLogin);
        final TextInputLayout tilRole = form.findViewById(R.id.tilRole);
        final TextInputLayout tilPassword = form.findViewById(R.id.tilPassword);
        final TextInputLayout tilConfirm = form.findViewById(R.id.tilConfirm);
        final TextInputEditText etLogin = form.findViewById(R.id.etLogin);
        final TextInputEditText etPassword = form.findViewById(R.id.etPassword);
        final TextInputEditText etConfirm = form.findViewById(R.id.etConfirm);
        final AutoCompleteTextView acRole = form.findViewById(R.id.acRole);
        UiUtils.clearErrorOnInput(tilLogin);
        UiUtils.clearErrorOnInput(tilPassword);
        UiUtils.clearErrorOnInput(tilConfirm);
        acRole.setOnItemClickListener((p, view, pos, id) -> tilRole.setError(null));

        final AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.bo_new_account)
                .setView(form)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.bo_create, null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b -> {
            if (!sessionOk()) { dialog.dismiss(); return; }
            String password = etPassword.getText() == null ? "" : etPassword.getText().toString();
            String confirm = etConfirm.getText() == null ? "" : etConfirm.getText().toString();
            boolean ok = true;
            final TextInputLayout tilLoginF = tilLogin;
            String login = etLogin.getText() == null ? "" : etLogin.getText().toString().trim();
            String err = BoUi.loginError(this, ValidationUtils.validateStaffLogin(login));
            // identifiant déjà pris : vérifié par le serveur (409 login_taken)
            if (err != null) { tilLogin.setError(err); ok = false; }

            String role = BoUi.selectedCode(this, acRole, R.array.staff_roles, AppConstants.STAFF_ROLES);
            if (role == null) { tilRole.setError(getString(R.string.error_role)); ok = false; }
            if (!BoUi.showPasswordResult(this, ValidationUtils.validateStaffPassword(password, confirm),
                    tilPassword, tilConfirm)) {
                ok = false;
            }
            if (!ok) {
                UiUtils.shake(form);
                return;
            }

            final String fLogin = login, fRole = role;
            Async.run(this, () -> dao.create(fRole, fLogin, password), created -> {
                Toast.makeText(this, getString(R.string.bo_account_created_fmt, created.staffId), Toast.LENGTH_LONG).show();
                dialog.dismiss();
                afficherComptes();
            }, e -> {
                if (!e.is("login_taken")) return false;
                UiUtils.showFieldError(tilLoginF, getString(R.string.error_login_taken));
                return true;
            });
        }));
        dialog.show();
    }
}
