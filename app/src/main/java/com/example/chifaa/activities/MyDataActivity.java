package com.example.chifaa.activities;

import android.content.DialogInterface;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import com.example.chifaa.R;
import com.example.chifaa.utils.ChifaaActivity;
import com.example.chifaa.database.HealthDao;
import com.example.chifaa.utils.DoctorSummaryPdf;
import com.example.chifaa.backoffice.RequestRules;
import com.example.chifaa.database.DataExporter;
import com.example.chifaa.database.MyDataDao;
import com.example.chifaa.network.Async;
import com.example.chifaa.models.ConsentRecord;
import com.example.chifaa.models.DataRequest;
import com.example.chifaa.utils.AppConstants;
import com.example.chifaa.utils.LabelUtils;
import com.example.chifaa.utils.SessionManager;
import com.example.chifaa.utils.UiUtils;
import com.example.chifaa.utils.ValidationUtils;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Mes données (module M7) :
 *  - voir ses consentements et les retirer un par un (ou redonner son accord) ;
 *  - exporter ses données en JSON ou en CSV ;
 *  - demander la suppression de son compte (traitée dans le back-office).
 */
public class MyDataActivity extends ChifaaActivity {

    /** Résumé PDF « pour mon médecin » : l'utilisatrice choisit où enregistrer le fichier. */
    private androidx.activity.result.ActivityResultLauncher<String> pdfLauncher;


    /** Les 3 finalités recueillies par l'application, dans l'ordre d'affichage. */
    private static final String[] PURPOSES = {
            AppConstants.CONSENT_SERVICE, AppConstants.CONSENT_HEALTH, AppConstants.CONSENT_SURVEY};
    private static final int[] PURPOSE_LABELS = {
            R.string.purpose_service, R.string.purpose_health, R.string.purpose_survey};
    private static final int[] PURPOSE_ICONS = {
            R.drawable.ic_shield, R.drawable.ic_health, R.drawable.ic_poll};
    private static final int[] PURPOSE_TEXTS = {
            R.string.consent_service_text, R.string.consent_health_text, R.string.consent_survey_text};

    private MyDataDao dao;

    /**
     * Export : l'utilisatrice choisit où enregistrer le fichier (Storage Access Framework).
     * Aucune permission de stockage n'est nécessaire.
     */
    private ActivityResultLauncher<String> jsonLauncher;
    private ActivityResultLauncher<String> csvLauncher;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_my_data);
        pdfLauncher = registerForActivityResult(
                new androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/pdf"),
                this::enregistrerPdf);
        UiUtils.setupHeader(this, 0, R.string.mydata_title, R.string.mydata_subtitle);

        dao = new MyDataDao(this);
        if (!new SessionManager(this).isLoggedIn()) {
            finish();
            return;
        }

        jsonLauncher = registerForActivityResult(
                new ActivityResultContracts.CreateDocument("application/json"),
                uri -> enregistrerExport(uri, "JSON"));
        csvLauncher = registerForActivityResult(
                new ActivityResultContracts.CreateDocument("text/csv"),
                uri -> enregistrerExport(uri, "CSV"));

        rafraichir();
    }

    /** Consentements et demandes lus auprès de l'API, puis affichage de toutes les rubriques. */
    private void rafraichir() {
        Async.run(this, () -> new Object[]{dao.getConsents(), dao.getRequests()}, r -> {
            @SuppressWarnings("unchecked") List<ConsentRecord> consents = (List<ConsentRecord>) r[0];
            @SuppressWarnings("unchecked") List<DataRequest> requests = (List<DataRequest>) r[1];
            // Le résumé PDF contient des données de santé : seulement avec le consentement santé
            ConsentRecord health = dernier(consents, AppConstants.CONSENT_HEALTH);
            findViewById(R.id.btnExportPdf).setVisibility(
                    health != null && AppConstants.STATUS_GIVEN.equals(health.status) ? View.VISIBLE : View.GONE);
            afficherConsentements(consents);
            afficherCorrection(enCours(requests, DataRequest.RECTIFICATION));
            afficherSuppression(enCours(requests, DataRequest.DELETION));
            afficherDemandes(requests);
            // Réponses de l'équipe vues : plus de pastille sur la tuile « Mes données »
            String pid = new com.example.chifaa.utils.SessionManager(this).getUserPid();
            if (pid != null) new com.example.chifaa.utils.NewsTracker(this, pid).markRequestsSeen(requests);
        });
    }

    /** Demande en cours d'un type donné, ou null. */
    private static DataRequest enCours(List<DataRequest> requests, String type) {
        for (DataRequest r : requests) if (type.equals(r.recordType) && r.isOpen()) return r;
        return null;
    }

    // ============================================================ Consentements

    private void afficherConsentements(List<ConsentRecord> all) {
        LinearLayout container = findViewById(R.id.consentsContainer);
        container.removeAllViews();

        for (int i = 0; i < PURPOSES.length; i++) {
            if (i > 0) container.addView(separateur());
            container.addView(ligneConsentement(i, dernier(all, PURPOSES[i])));
        }
    }

    /** Dernier enregistrement pour une finalité (la liste est triée du plus récent au plus ancien). */
    private ConsentRecord dernier(List<ConsentRecord> all, String purpose) {
        for (ConsentRecord r : all) {
            if (r.purpose.equals(purpose)) return r;
        }
        return null;
    }

    private View ligneConsentement(final int index, final ConsentRecord record) {
        LinearLayout parent = findViewById(R.id.consentsContainer);
        View row = getLayoutInflater().inflate(R.layout.item_consent_row, parent, false);
        ((ImageView) row.findViewById(R.id.ivIcon)).setImageResource(PURPOSE_ICONS[index]);
        ((TextView) row.findViewById(R.id.tvTitle)).setText(PURPOSE_LABELS[index]);
        TextView details = row.findViewById(R.id.tvDetails);
        TextView status = row.findViewById(R.id.tvStatus);
        Button action = row.findViewById(R.id.btnAction);

        if (record != null && record.isGiven()) {
            details.setText(getString(R.string.consent_given_fmt, record.version,
                    LabelUtils.mediumDateTimeUtc(record.givenAt)));
            badge(status, R.string.consent_status_active, R.drawable.bg_badge_optional, R.color.brand_teal);
            action.setText(R.string.consent_withdraw);
            action.setTextColor(ContextCompat.getColor(this, R.color.state_error));
            action.setOnClickListener(v -> confirmerRetrait(index, record));
        } else {
            if (record == null) {
                details.setText(R.string.consent_never_given);
                badge(status, R.string.consent_status_none, R.drawable.bg_pid_box, R.color.text_secondary);
            } else {
                details.setText(getString(R.string.consent_withdrawn_fmt,
                        LabelUtils.mediumDateTimeUtc(record.withdrawnAt)));
                badge(status, R.string.consent_status_withdrawn, R.drawable.bg_pid_box, R.color.text_secondary);
            }
            action.setText(R.string.consent_activate);
            action.setTextColor(ContextCompat.getColor(this, R.color.brand_raspberry));
            action.setOnClickListener(v -> confirmerAccord(index));
        }
        return row;
    }

    private void badge(TextView tv, int text, int background, int color) {
        tv.setText(text);
        tv.setBackgroundResource(background);
        tv.setTextColor(ContextCompat.getColor(this, color));
    }

    private View separateur() {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                Math.max(1, Math.round(getResources().getDisplayMetrics().density))));
        v.setBackgroundColor(ContextCompat.getColor(this, R.color.divider));
        return v;
    }

    /** Retrait : confirmation avec les conséquences, propres à chaque finalité. */
    private void confirmerRetrait(int index, final ConsentRecord record) {
        if (AppConstants.CONSENT_SERVICE.equals(record.purpose)) {
            // Le consentement "service" est indispensable : on oriente vers la suppression du compte
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.withdraw_service_title)
                    .setMessage(R.string.withdraw_service_message)
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.delete_button, (d, w) -> demanderSuppression(null))
                    .show();
            return;
        }
        int message = AppConstants.CONSENT_HEALTH.equals(record.purpose)
                ? R.string.withdraw_health_message : R.string.withdraw_survey_message;
        new MaterialAlertDialogBuilder(this)
                .setTitle(getString(R.string.withdraw_title_fmt, getString(PURPOSE_LABELS[index])))
                .setMessage(message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.withdraw_confirm, (d, w) -> {
                    Async.exec(this, () -> dao.withdrawConsent(record.consentId), () -> {
                        Toast.makeText(this, R.string.withdraw_done, Toast.LENGTH_SHORT).show();
                        rafraichir();
                    });
                })
                .show();
    }

    /** Redonner son accord : on réaffiche le texte du consentement avant d'accepter. */
    private void confirmerAccord(final int index) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(getString(R.string.activate_title_fmt, getString(PURPOSE_LABELS[index])))
                .setMessage(PURPOSE_TEXTS[index])
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.activate_accept, (d, w) -> {
                    Async.exec(this, () -> dao.giveConsent(PURPOSES[index]), () -> {
                        Toast.makeText(this, R.string.activate_done, Toast.LENGTH_SHORT).show();
                        rafraichir();
                    }, e -> {
                        if (!e.is("already_given")) return false;
                        rafraichir();   // déjà actif : rien à faire
                        return true;
                    });
                })
                .show();
    }

    // =================================================================== Export

    public void exporterJson(View v) {
        jsonLauncher.launch(DataExporter.fileName("json"));
    }

    public void exporterCsv(View v) {
        csvLauncher.launch(DataExporter.fileName("csv"));
    }

    /**
     * Écrit le fichier à l'emplacement choisi (uri null = l'utilisatrice a annulé).
     * Le serveur rassemble les données et trace l'export (demande d'accès clôturée).
     */
    private void enregistrerExport(final Uri uri, final String format) {
        if (uri == null) return;
        Async.exec(this, () -> {
            DataExporter exporter = new DataExporter(this);
            String content = "JSON".equals(format) ? exporter.exportJson() : exporter.exportCsv();
            try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                if (out == null) throw new IllegalStateException("Flux indisponible");
                out.write(content.getBytes(StandardCharsets.UTF_8));
            }
        }, () -> {
            Toast.makeText(this, R.string.export_done, Toast.LENGTH_SHORT).show();
            rafraichir();
        }, e -> {
            Log.e("CHIFAA", "Export impossible", e);
            Toast.makeText(this, e.isNetwork() ? Async.message(this, e) : getString(R.string.export_error), Toast.LENGTH_LONG).show();
            return true;
        });
    }

    // ============================================================== Correction (B5)

    private void afficherCorrection(DataRequest pending) {
        TextView tv = findViewById(R.id.tvRectifyPending);
        View button = findViewById(R.id.btnRectify);
        if (pending == null) {
            tv.setVisibility(View.GONE);
            button.setVisibility(View.VISIBLE);
        } else {
            tv.setText(getString(R.string.rectify_pending_fmt, pending.requestId,
                    LabelUtils.mediumDate(pending.receivedAt)));
            tv.setVisibility(View.VISIBLE);
            button.setVisibility(View.GONE); // une demande de correction à la fois
        }
    }

    /** Bouton "Demander une correction" : description de 10 à 300 caractères. */
    public void demanderCorrection(View v) {
        View content = getLayoutInflater().inflate(R.layout.dialog_rectify, null, false);
        final TextInputLayout til = content.findViewById(R.id.tilDetail);
        final TextInputEditText et = content.findViewById(R.id.etDetail);
        UiUtils.clearErrorOnInput(til);

        final AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.rectify_title)
                .setView(content)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.rectify_send, null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b -> {
            String detail = et.getText() == null ? "" : et.getText().toString().trim();
            switch (ValidationUtils.validateText(detail, RequestRules.DETAIL_MIN, RequestRules.DETAIL_MAX)) {
                case EMPTY:
                    UiUtils.showFieldError(til, getString(R.string.rectify_error_empty));
                    return;
                case TOO_SHORT:
                    UiUtils.showFieldError(til, getString(R.string.rectify_error_short));
                    return;
                case TOO_LONG:
                    UiUtils.showFieldError(til, getString(R.string.rectify_error_long));
                    return;
                default:
                    break;
            }
            Async.exec(this, () -> dao.requestRectification(detail), () -> {
                Toast.makeText(this, R.string.rectify_sent, Toast.LENGTH_LONG).show();
                dialog.dismiss();
                rafraichir();
            });
        }));
        dialog.show();
    }

    // ============================================================== Suppression

    private void afficherSuppression(DataRequest pending) {
        TextView tv = findViewById(R.id.tvDeletionPending);
        View button = findViewById(R.id.btnDelete);
        if (pending == null) {
            tv.setVisibility(View.GONE);
            button.setVisibility(View.VISIBLE);
        } else {
            tv.setText(getString(R.string.delete_pending_fmt, pending.requestId,
                    LabelUtils.mediumDate(pending.receivedAt)));
            tv.setVisibility(View.VISIBLE);
            button.setVisibility(View.GONE); // pas de deuxième demande
        }
    }

    /** Bouton "Demander la suppression" : il faut taper le mot de confirmation. */
    public void demanderSuppression(View v) {
        final String word = getString(R.string.delete_confirm_word);
        View content = getLayoutInflater().inflate(R.layout.dialog_delete_confirm, null, false);
        ((TextView) content.findViewById(R.id.tvDialogMessage))
                .setText(getString(R.string.delete_dialog_message_fmt, word));
        final TextInputLayout til = content.findViewById(R.id.tilConfirm);
        final TextInputEditText et = content.findViewById(R.id.etConfirm);
        UiUtils.clearErrorOnInput(til);

        final AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.delete_dialog_title)
                .setView(content)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete_send, null) // remplacé ci-dessous
                .create();

        // On garde la boîte ouverte tant que la saisie est incorrecte
        dialog.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override
            public void onShow(DialogInterface d) {
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b -> {
                    String typed = et.getText() == null ? "" : et.getText().toString();
                    switch (ValidationUtils.checkConfirmWord(typed, word)) {
                        case EMPTY:
                            UiUtils.showFieldError(til, getString(R.string.delete_error_empty));
                            break;
                        case WRONG:
                            UiUtils.showFieldError(til, getString(R.string.delete_error_wrong_fmt, word));
                            break;
                        default:
                            Async.exec(MyDataActivity.this, () -> dao.requestDeletion(), () -> {
                                Toast.makeText(MyDataActivity.this, R.string.delete_sent, Toast.LENGTH_LONG).show();
                                dialog.dismiss();
                                rafraichir();
                            });
                    }
                });
            }
        });
        dialog.show();
    }

    // ================================================================ Demandes

    private void afficherDemandes(List<DataRequest> requests) {
        LinearLayout container = findViewById(R.id.requestsContainer);
        container.removeAllViews();

        if (requests.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(R.string.requests_empty);
            int p = Math.round(16 * getResources().getDisplayMetrics().density);
            empty.setPadding(p, p, p, p);
            empty.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            container.addView(empty);
            return;
        }

        for (int i = 0; i < requests.size(); i++) {
            DataRequest r = requests.get(i);
            if (i > 0) container.addView(separateur());
            View row = getLayoutInflater().inflate(R.layout.item_request_row, container, false);
            ((TextView) row.findViewById(R.id.tvType)).setText(LabelUtils.label(this,
                    R.array.record_types, AppConstants.RECORD_TYPES, r.recordType));
            ((TextView) row.findViewById(R.id.tvMeta)).setText(r.isOpen()
                    ? getString(R.string.request_meta_fmt, r.requestId, LabelUtils.mediumDate(r.receivedAt))
                    : getString(R.string.request_closed_meta_fmt, r.requestId,
                    LabelUtils.mediumDate(r.receivedAt), LabelUtils.mediumDate(r.closedAt)));
            TextView status = row.findViewById(R.id.tvStatus);
            if (r.isOpen()) {
                badge(status, R.string.request_open, R.drawable.bg_badge_required, R.color.brand_raspberry);
            } else {
                badge(status, R.string.request_closed, R.drawable.bg_badge_optional, R.color.brand_teal);
            }
            container.addView(row);
        }
    }

    /** android:onClick « Résumé pour mon médecin (PDF) ». */
    public void exporterPdf(View v) {
        Async.run(this, () -> new HealthDao(this).hasHealthConsent(), consent -> {
            if (consent) pdfLauncher.launch(DoctorSummaryPdf.fileName());
            else Toast.makeText(this, R.string.pdf_needs_consent, Toast.LENGTH_LONG).show();
        });
    }

    private void enregistrerPdf(final android.net.Uri uri) {
        if (uri == null) return;   // annulé
        Async.exec(this, () -> {
            try (java.io.OutputStream out = getContentResolver().openOutputStream(uri)) {
                DoctorSummaryPdf.write(this, out);
            }
        }, () -> Toast.makeText(this, R.string.pdf_saved, Toast.LENGTH_LONG).show(), e -> {
            Toast.makeText(this, e.isNetwork() ? Async.message(this, e) : getString(R.string.pdf_error), Toast.LENGTH_LONG).show();
            return true;
        });
    }
}
