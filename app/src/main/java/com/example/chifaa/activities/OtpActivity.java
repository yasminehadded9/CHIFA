package com.example.chifaa.activities;

import android.content.Intent;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.View;
import android.view.animation.AnimationUtils;
import android.view.inputmethod.EditorInfo;
import android.widget.TextView;
import android.widget.Toast;


import com.example.chifaa.R;
import com.example.chifaa.utils.ChifaaActivity;
import com.example.chifaa.database.AccountDao;
import com.example.chifaa.models.SignupData;
import com.example.chifaa.network.ApiException;
import com.example.chifaa.network.Async;
import com.example.chifaa.utils.UiUtils;
import com.example.chifaa.utils.ValidationUtils;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;


/**
 * Vérification par code SMS SIMULÉ (aucun SMS réel n'est envoyé : le serveur renvoie le code,
 * affiché dans un encadré « SMS simulé »).
 * Règles appliquées PAR LE SERVEUR : 6 chiffres, valable 5 minutes, 3 essais, un code toutes les 30 s.
 * Si le code est bon :
 *  - inscription -> le serveur crée le compte (profil, identité chiffrée, consentements) ;
 *  - connexion   -> le serveur ouvre la session.
 * L'appli reçoit des jetons à durée limitée (TokenStore).
 */
public class OtpActivity extends ChifaaActivity {

    public static final String EXTRA_PHONE = "phone";
    public static final String EXTRA_CHALLENGE_ID = "challenge_id";
    public static final String EXTRA_SIMULATED_CODE = "simulated_code";

    private static final long RESEND_DELAY_MS = 30 * 1000;

    private String mode;
    private String phone;
    private SignupData data;
    private String challengeId;

    private TextInputLayout tilOtp;
    private TextInputEditText etOtp;
    private TextView tvSmsBody;
    private MaterialButton btnResend, btnVerify;
    private CountDownTimer resendTimer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_otp);

        mode = getIntent().getStringExtra(PhoneActivity.EXTRA_MODE);
        phone = getIntent().getStringExtra(EXTRA_PHONE);
        data = (SignupData) getIntent().getSerializableExtra(SignupData.EXTRA);
        challengeId = getIntent().getStringExtra(EXTRA_CHALLENGE_ID);
        if (phone == null || challengeId == null || (isSignup() && data == null)) {
            finish();
            return;
        }

        UiUtils.setupHeader(this, isSignup() ? 5 : 0, R.string.otp_title, R.string.otp_title);
        ((TextView) findViewById(R.id.tvHeaderSubtitle)).setText(
                getString(R.string.otp_subtitle_fmt, ValidationUtils.formatPhone(phone)));

        tilOtp = findViewById(R.id.tilOtp);
        etOtp = findViewById(R.id.etOtp);
        tvSmsBody = findViewById(R.id.tvSmsBody);
        btnResend = findViewById(R.id.btnResend);
        btnVerify = findViewById(R.id.btnVerify);

        // Efface l'erreur à la saisie et vérifie automatiquement au 6e chiffre
        etOtp.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                tilOtp.setError(null);
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (s.length() == ValidationUtils.OTP_LENGTH && btnVerify.isEnabled()) {
                    verifier(etOtp);
                }
            }
        });
        etOtp.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    verifier(v);
                    return true;
                }
                return false;
            }
        });

        afficherSms(getIntent().getStringExtra(EXTRA_SIMULATED_CODE));
        etOtp.requestFocus();
    }

    private boolean isSignup() {
        return PhoneActivity.MODE_SIGNUP.equals(mode);
    }

    /** Affiche le code reçu dans l'encadré « SMS simulé ». */
    private void afficherSms(String code) {
        tvSmsBody.setText(getString(R.string.otp_sms_body_fmt, code == null ? "------" : code));
        findViewById(R.id.smsCard).startAnimation(AnimationUtils.loadAnimation(this, R.anim.fade_in_up));
        btnVerify.setEnabled(true);
        demarrerCompteARebours();
    }

    /** Bouton "Renvoyer le code" désactivé pendant 30 secondes. */
    private void demarrerCompteARebours() {
        if (resendTimer != null) resendTimer.cancel();
        btnResend.setEnabled(false);
        resendTimer = new CountDownTimer(RESEND_DELAY_MS, 1000) {
            @Override
            public void onTick(long millisUntilFinished) {
                int seconds = (int) Math.ceil(millisUntilFinished / 1000.0);
                btnResend.setText(getString(R.string.otp_resend_wait, seconds));
            }

            @Override
            public void onFinish() {
                btnResend.setText(R.string.otp_resend);
                btnResend.setEnabled(true);
            }
        }.start();
    }

    public void renvoyerCode(View v) {
        etOtp.setText("");
        tilOtp.setError(null);
        btnResend.setEnabled(false);
        Async.run(this, () -> new AccountDao(this).requestCode(phone, isSignup() ? "signup" : "login"), challenge -> {
            challengeId = challenge.id;
            afficherSms(challenge.simulatedCode);
            Toast.makeText(this, R.string.otp_resent, Toast.LENGTH_SHORT).show();
        }, e -> {
            btnResend.setEnabled(true);
            return false;
        });
    }

    /** Bouton "Vérifier" (appelé aussi automatiquement au 6e chiffre). */
    public void verifier(View v) {
        final String code = etOtp.getText() == null ? "" : etOtp.getText().toString().trim();

        // 1. Format (vérifié aussi par le serveur)
        ValidationUtils.OtpResult format = ValidationUtils.validateOtpFormat(code);
        if (format == ValidationUtils.OtpResult.EMPTY) {
            UiUtils.showFieldError(tilOtp, getString(R.string.otp_error_empty));
            return;
        }
        if (format == ValidationUtils.OtpResult.WRONG_FORMAT) {
            UiUtils.showFieldError(tilOtp, getString(R.string.otp_error_format));
            return;
        }

        // 2. Vérification par le serveur (expiration, essais, création du compte ou connexion)
        btnVerify.setEnabled(false);
        UiUtils.hideKeyboard(this);
        final AccountDao dao = new AccountDao(this);
        Async.run(this,
                () -> isSignup() ? dao.signup(data, challengeId, code) : dao.login(challengeId, code),
                pid -> terminer(),
                this::erreurCode);
    }

    /** Erreurs du code : mauvais code (essais restants), expiré, trop d'essais. */
    private boolean erreurCode(ApiException e) {
        if (e.is("code_wrong")) {
            btnVerify.setEnabled(true);
            UiUtils.showFieldError(tilOtp, getString(R.string.otp_error_wrong, e.detailInt("attempts_left", 0)));
            etOtp.selectAll();
            return true;
        }
        if (e.is("code_expired")) {
            bloquer(getString(R.string.otp_error_expired));
            return true;
        }
        if (e.is("code_too_many_attempts")) {
            bloquer(getString(R.string.otp_error_locked));
            return true;
        }
        if (e.is("phone_already_registered")) {
            bloquer(getString(R.string.phone_error_exists));
            return true;
        }
        btnVerify.setEnabled(true);
        return false;
    }

    /** Code expiré ou trop d'essais : il faut redemander un code. */
    private void bloquer(String message) {
        UiUtils.showFieldError(tilOtp, message);
        btnVerify.setEnabled(false);
        if (resendTimer != null) resendTimer.cancel();
        btnResend.setText(R.string.otp_resend);
        btnResend.setEnabled(true);
    }

    private void terminer() {
        // On vide la pile : le bouton retour ne ramène plus à l'inscription
        Intent intent = new Intent(this, HomeActivity.class);
        intent.putExtra(HomeActivity.EXTRA_NEW_ACCOUNT, isSignup());
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    @Override
    protected void onDestroy() {
        if (resendTimer != null) resendTimer.cancel();
        super.onDestroy();
    }
}
