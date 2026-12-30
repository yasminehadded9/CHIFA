package com.example.chifaa.backoffice;

import android.graphics.Typeface;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import androidx.core.content.ContextCompat;

import com.example.chifaa.R;
import com.example.chifaa.network.Async;
import com.example.chifaa.database.AccessLogDao;
import com.example.chifaa.database.BackofficeDataDao;
import com.example.chifaa.models.ConsentRecord;
import com.example.chifaa.utils.AppConstants;
import com.example.chifaa.utils.LabelUtils;
import com.example.chifaa.utils.UiUtils;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

/**
 * Responsable des données — IDENTITÉS (section 2 : « consentements, identités »).
 *  - réservé au responsable des données (moindre privilège : même pas l'administrateur) ;
 *  - on part d'un pseudonyme (au moins 8 caractères, comme affiché dans les demandes) ;
 *  - un MOTIF est obligatoire, et chaque consultation est inscrite dans access_log ;
 *  - le téléphone n'est déchiffré qu'à ce moment-là, et n'est jamais enregistré ailleurs.
 */
public class IdentityLookupActivity extends StaffBaseActivity {

    private BackofficeDataDao dao;
    private TextInputLayout til;
    private TextInputEditText et;
    private LinearLayout result;

    @Override
    protected boolean isAllowed(String role) {
        return StaffRoles.canSeeIdentities(role);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Pas de capture d'écran ni d'aperçu dans les applications récentes
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE);
        setContentView(R.layout.activity_bo_identity);
        UiUtils.setupHeader(this, 0, R.string.identity_title, R.string.identity_subtitle);
        dao = new BackofficeDataDao(this);
        til = findViewById(R.id.tilPseudonym);
        et = findViewById(R.id.etPseudonym);
        result = findViewById(R.id.result);
    }

    @Override
    protected void onPause() {
        super.onPause();
        // L'identité affichée ne reste pas à l'écran quand on quitte
        if (result != null) result.removeAllViews();
    }

    /** android:onClick du bouton « Consulter ». */
    public void consulter(View v) {
        if (!sessionOk()) return;
        til.setError(null);
        result.removeAllViews();
        String prefix = et.getText() == null ? "" : et.getText().toString().trim();
        if (prefix.length() < 8) {
            til.setError(getString(R.string.error_pseudonym_short));
            return;
        }
        demanderMotif(prefix.toLowerCase(java.util.Locale.ROOT));
    }

    /** Le motif est obligatoire : le serveur l'inscrit dans le journal AVANT de déchiffrer. */
    private void demanderMotif(final String prefix) {
        final View form = getLayoutInflater().inflate(R.layout.dialog_identity_purpose, null);
        final RadioGroup rg = form.findViewById(R.id.rgPurpose);
        final AlertDialog d = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.identity_purpose_title)
                .setView(form)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.identity_lookup, null)
                .create();
        d.setOnShowListener(x -> d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b -> {
            int id = rg.getCheckedRadioButtonId();
            String purpose = id == R.id.rbSupport ? AccessLogDao.SUPPORT
                    : id == R.id.rbSafety ? AccessLogDao.SAFETY
                    : id == R.id.rbAudit ? AccessLogDao.AUDIT : null;
            if (purpose == null) {
                form.findViewById(R.id.tvPurposeError).setVisibility(View.VISIBLE);
                return;
            }
            d.dismiss();
            afficher(prefix, purpose);
        }));
        d.show();
    }

    private void afficher(final String prefix, final String purpose) {
        if (!sessionOk()) return;
        // Le serveur journalise la consultation (Read + motif) AVANT de déchiffrer le téléphone
        Async.run(this, () -> dao.lookup(prefix, purpose), this::afficher, e -> {
            if (e.is("pseudonym_not_unique")) {
                til.setError(getString(R.string.error_pseudonym_unknown));
                return true;
            }
            if (e.is("pseudonym_too_short")) {
                til.setError(getString(R.string.error_pseudonym_short));
                return true;
            }
            return false;
        });
    }

    private void afficher(BackofficeDataDao.Identity identity) {
        result.removeAllViews();
        ajouter(getString(R.string.identity_pid_fmt, identity.userPid), true);
        if (identity.phone == null) {
            ajouter(getString(R.string.identity_none), false);
        } else {
            ajouter(getString(R.string.identity_phone_fmt, identity.phone), true);
            if (identity.displayName != null) ajouter(getString(R.string.identity_name_fmt, identity.displayName), false);
        }
        ajouter(getString(R.string.identity_consents), true);
        for (ConsentRecord c : identity.consents) {
            String status = LabelUtils.label(this, R.array.consent_statuses, AppConstants.CONSENT_STATUSES, c.status);
            String purposeLabel = LabelUtils.label(this, R.array.consent_purposes, AppConstants.CONSENT_PURPOSES, c.purpose);
            ajouter("• " + purposeLabel + " (" + c.version + ") : " + status + " — "
                    + LabelUtils.mediumDateTimeUtc(c.givenAt), false);
        }
    }

    private void ajouter(String text, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(ContextCompat.getColor(this, bold ? R.color.text_primary : R.color.text_secondary));
        if (bold) tv.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        tv.setPadding(0, bold ? 20 : 4, 0, 0);
        result.addView(tv);
    }
}
