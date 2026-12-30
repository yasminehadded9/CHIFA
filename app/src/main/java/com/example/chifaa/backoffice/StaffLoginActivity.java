package com.example.chifaa.backoffice;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;

import com.example.chifaa.R;
import com.example.chifaa.utils.ChifaaActivity;
import com.example.chifaa.database.AccountDao;
import com.example.chifaa.database.StaffDao;
import com.example.chifaa.network.Async;
import com.example.chifaa.network.TokenStore;
import com.example.chifaa.models.StaffMember;
import com.example.chifaa.utils.UiUtils;
import com.example.chifaa.utils.ValidationUtils;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;


/**
 * B1 — Connexion du personnel. Trois états sur un seul écran ; tout est vérifié par l'API.
 *
 *  1. INITIALISATION (aucun administrateur actif) : la première personne crée le compte
 *     Admin avec SON mot de passe. Aucun mot de passe n'est écrit dans le code ou le dépôt.
 *  2. CONNEXION : identifiant + mot de passe, vérifié par le serveur (bcrypt).
 *     5 échecs -> compte bloqué 5 min (HTTP 423). Le message est le même que
 *     l'identifiant existe ou non (pas d'indice).
 *  3. DOUBLE AUTHENTIFICATION : code à 6 chiffres simulé, vérifié par le serveur
 *     (3 essais, 5 minutes) ; il délivre alors des jetons à durée limitée.
 */
public class StaffLoginActivity extends ChifaaActivity {

    private static final int MODE_SETUP = 0, MODE_LOGIN = 1, MODE_MFA = 2;

    private StaffDao dao;
    private StaffSession session;
    private int mode = -1;

    private TextInputLayout tilLogin, tilPassword, tilConfirm, tilMfa;
    private TextInputEditText etLogin, etPassword, etConfirm, etMfa;
    private LinearLayout credentialsBlock, mfaBlock;
    private MaterialButton btnMain;

    /** Défi de double authentification en cours (pas encore connecté). */
    private AccountDao.Challenge pending;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_staff_login);

        dao = new StaffDao(this);
        session = new StaffSession(this);

        tilLogin = findViewById(R.id.tilLogin);
        tilPassword = findViewById(R.id.tilPassword);
        tilConfirm = findViewById(R.id.tilConfirm);
        tilMfa = findViewById(R.id.tilMfa);
        etLogin = findViewById(R.id.etLogin);
        etPassword = findViewById(R.id.etPassword);
        etConfirm = findViewById(R.id.etConfirm);
        etMfa = findViewById(R.id.etMfa);
        credentialsBlock = findViewById(R.id.credentialsBlock);
        mfaBlock = findViewById(R.id.mfaBlock);
        btnMain = findViewById(R.id.btnMain);

        UiUtils.clearErrorOnInput(tilLogin);
        UiUtils.clearErrorOnInput(tilPassword);
        UiUtils.clearErrorOnInput(tilConfirm);
        UiUtils.clearErrorOnInput(tilMfa);

        // Déjà connecté (session encore valide) -> directement à l'accueil
        if (session.isValid() && TokenStore.hasSession(this, TokenStore.Account.STAFF)) {
            ouvrirAccueil();
            return;
        }
        afficherMode(MODE_LOGIN);
        verifierInitialisation();

        // Retour pendant le code -> on revient au mot de passe, sans connexion
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (mode == MODE_MFA) {
                    pending = null;
                    etPassword.setText("");
                    afficherMode(MODE_LOGIN);
                } else {
                    finish();
                }
            }
        });
    }

    /** Le serveur indique s'il faut créer le premier administrateur. */
    private void verifierInitialisation() {
        btnMain.setEnabled(false);
        Async.run(this, () -> dao.setupNeeded(), needed -> {
            btnMain.setEnabled(true);
            afficherMode(needed ? MODE_SETUP : MODE_LOGIN);
        }, e -> {
            btnMain.setEnabled(true);   // hors ligne : on reste sur la connexion, le message s'affiche
            return false;
        });
    }

    private void afficherMode(int newMode) {
        mode = newMode;
        credentialsBlock.setVisibility(mode == MODE_MFA ? View.GONE : View.VISIBLE);
        mfaBlock.setVisibility(mode == MODE_MFA ? View.VISIBLE : View.GONE);
        tilConfirm.setVisibility(mode == MODE_SETUP ? View.VISIBLE : View.GONE);
        // Les règles du mot de passe ne sont affichées qu'à la création
        tilPassword.setHelperText(mode == MODE_SETUP ? getString(R.string.bo_helper_password) : null);
        tilLogin.setHelperText(mode == MODE_SETUP ? getString(R.string.bo_helper_login) : null);

        if (mode == MODE_SETUP) {
            UiUtils.setupHeader(this, 0, R.string.bo_setup_title, R.string.bo_setup_subtitle);
            btnMain.setText(R.string.bo_create_admin);
        } else if (mode == MODE_LOGIN) {
            UiUtils.setupHeader(this, 0, R.string.bo_login_title, R.string.bo_login_subtitle);
            btnMain.setText(R.string.bo_sign_in);
        } else {
            UiUtils.setupHeader(this, 0, R.string.bo_login_title, R.string.bo_login_subtitle);
            btnMain.setText(R.string.bo_verify);
        }
    }

    /** android:onClick du bouton principal : l'action dépend de l'état. */
    public void actionPrincipale(View v) {
        UiUtils.hideKeyboard(this);
        if (mode == MODE_SETUP) creerAdmin();
        else if (mode == MODE_LOGIN) seConnecter();
        else verifierCode();
    }

    // ============================================================ 1. Initialisation

    private void creerAdmin() {
        final String login = texte(etLogin);
        final String password = etPassword.getText() == null ? "" : etPassword.getText().toString();
        String confirm = etConfirm.getText() == null ? "" : etConfirm.getText().toString();

        boolean ok = true;
        String loginError = BoUi.loginError(this, ValidationUtils.validateStaffLogin(login));
        if (loginError != null) {
            tilLogin.setError(loginError);
            ok = false;
        }
        if (!BoUi.showPasswordResult(this, ValidationUtils.validateStaffPassword(password, confirm),
                tilPassword, tilConfirm)) {
            ok = false;
        }
        if (!ok) {
            UiUtils.shake(btnMain);
            return;
        }
        btnMain.setEnabled(false);
        Async.run(this, () -> dao.setupAdmin(login, password), admin -> {
            btnMain.setEnabled(true);
            Toast.makeText(this, getString(R.string.bo_admin_created_fmt, admin.staffId), Toast.LENGTH_LONG).show();
            etPassword.setText("");
            etConfirm.setText("");
            afficherMode(MODE_LOGIN);
        }, e -> {
            btnMain.setEnabled(true);
            if (e.is("setup_done")) {   // quelqu'un a initialisé entre-temps
                afficherMode(MODE_LOGIN);
                return true;
            }
            if (e.is("login_taken")) {
                UiUtils.showFieldError(tilLogin, getString(R.string.error_login_taken));
                return true;
            }
            return false;
        });
    }

    // ================================================================= 2. Connexion

    private void seConnecter() {
        final String login = texte(etLogin);
        final String password = etPassword.getText() == null ? "" : etPassword.getText().toString();

        if (login.isEmpty()) {
            UiUtils.showFieldError(tilLogin, getString(R.string.error_login_empty));
            return;
        }
        if (password.isEmpty()) {
            UiUtils.showFieldError(tilPassword, getString(R.string.error_password_empty));
            return;
        }
        btnMain.setEnabled(false);
        Async.run(this, () -> dao.login(login, password), challenge -> {
            btnMain.setEnabled(true);
            // Mot de passe correct -> double authentification
            pending = challenge;
            afficherCode(challenge);
            afficherMode(MODE_MFA);
        }, e -> {
            btnMain.setEnabled(true);
            etPassword.setText("");
            if (e.status == 423) {
                UiUtils.showFieldError(tilPassword, getString(R.string.error_locked_fmt, e.detailInt("retry_after", 300)));
                return true;
            }
            if (e.is("bad_credentials")) {
                UiUtils.showFieldError(tilPassword, getString(R.string.error_bad_credentials_fmt, e.detailInt("attempts_left", 0)));
                return true;
            }
            if (e.is("account_disabled")) {
                UiUtils.showFieldError(tilLogin, getString(R.string.error_inactive));
                return true;
            }
            return false;
        });
    }

    // ===================================================== 3. Double authentification

    /** Code simulé affiché à l'écran (pas d'envoi de SMS réel dans le projet). */
    private void afficherCode(AccountDao.Challenge c) {
        ((TextView) findViewById(R.id.tvMfaSms)).setText(getString(R.string.bo_mfa_sms_fmt,
                c.simulatedCode == null ? "······" : c.simulatedCode));
        etMfa.setText("");
    }

    private void verifierCode() {
        final String code = texte(etMfa);
        ValidationUtils.OtpResult format = ValidationUtils.validateOtpFormat(code);
        if (format == ValidationUtils.OtpResult.EMPTY) {
            UiUtils.showFieldError(tilMfa, getString(R.string.otp_error_empty));
            return;
        }
        if (format == ValidationUtils.OtpResult.WRONG_FORMAT) {
            UiUtils.showFieldError(tilMfa, getString(R.string.otp_error_format));
            return;
        }
        if (pending == null) {
            afficherMode(MODE_LOGIN);
            return;
        }
        final String challengeId = pending.id;
        btnMain.setEnabled(false);
        Async.run(this, () -> dao.verifyMfa(challengeId, code), member -> {
            session.login(member.staffId, member.role);   // connexion tracée par le serveur
            ouvrirAccueil();
        }, e -> {
            btnMain.setEnabled(true);
            if (e.is("code_wrong")) {
                UiUtils.showFieldError(tilMfa, getString(R.string.bo_mfa_wrong_fmt, e.detailInt("attempts_left", 0)));
                return true;
            }
            if (e.is("code_too_many_attempts") || e.is("code_expired")) {
                // Trop d'essais ou code expiré : on recommence depuis le mot de passe
                pending = null;
                etPassword.setText("");
                afficherMode(MODE_LOGIN);
                UiUtils.showFieldError(tilPassword, getString(R.string.bo_mfa_too_many));
                return true;
            }
            return false;
        });
    }

    private void ouvrirAccueil() {
        Intent i = new Intent(this, BackofficeHomeActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(i);
        finish();
    }

    private static String texte(TextInputEditText et) {
        return et.getText() == null ? "" : et.getText().toString().trim();
    }
}
