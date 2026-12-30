package com.example.chifaa.backoffice;

import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.example.chifaa.R;
import com.example.chifaa.network.ApiException;
import com.example.chifaa.network.Async;
import com.example.chifaa.database.RequestAdminDao;
import com.example.chifaa.models.DataRequest;
import com.example.chifaa.utils.AppConstants;
import com.example.chifaa.utils.DateUtils;
import com.example.chifaa.utils.LabelUtils;
import com.example.chifaa.utils.UiUtils;
import com.example.chifaa.utils.ValidationUtils;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.time.LocalDate;

/**
 * B5 — Traitement d'une demande :
 *   1. « Prendre en charge » (handled_by = moi) ;
 *   2. accès / correction / retrait / incident : « Clôturer » avec la suite donnée
 *      (case INPDP pour un incident) ;
 *      suppression : « Exécuter la suppression » (mot de confirmation), qui efface le compte
 *      en cascade et clôt la demande dans la même transaction.
 * Consultation et actions inscrites dans access_log (motif « Support »).
 */
public class RequestDetailActivity extends StaffBaseActivity {

    public static final String EXTRA_ID = "request_id";

    private RequestAdminDao dao;
    private String requestId;
    private DataRequest request;

    @Override
    protected boolean isAllowed(String role) {
        return StaffRoles.canHandleRequests(role);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_request_detail);
        UiUtils.setupHeader(this, 0, R.string.bo_req_title, R.string.bo_req_subtitle);
        dao = new RequestAdminDao(this);
        requestId = getIntent().getStringExtra(EXTRA_ID);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!staffSession.isValid()) return;
        if (requestId == null) {
            finish();
            return;
        }
        recharger();   // la consultation est tracée par le serveur (Read, Support)
    }

    private void afficher() {
        ((TextView) findViewById(R.id.tvHeaderTitle)).setText(request.requestId);
        ((TextView) findViewById(R.id.tvHeaderSubtitle)).setText(
                LabelUtils.label(this, R.array.record_types, AppConstants.RECORD_TYPES, request.recordType));

        LocalDate today = LocalDate.parse(DateUtils.todayUtc());
        LinearLayout rows = findViewById(R.id.infoRows);
        rows.removeAllViews();
        ligne(rows, R.drawable.ic_info, R.string.bo_event_status,
                getString(request.isOpen() ? R.string.request_open : R.string.request_closed));
        ligne(rows, R.drawable.ic_calendar, R.string.bo_req_received, LabelUtils.mediumDate(request.receivedAt));
        if (!request.isOpen()) {
            ligne(rows, R.drawable.ic_calendar, R.string.bo_req_closed, LabelUtils.mediumDate(request.closedAt));
        }
        ligne(rows, R.drawable.ic_check_circle, request.isOpen() ? R.string.bo_req_delay_running : R.string.bo_req_delay,
                getString(R.string.bo_req_days_fmt, (int) RequestRules.delayDays(request.receivedAt, request.closedAt, today)));
        ligne(rows, R.drawable.ic_person, R.string.bo_req_user, request.userPid == null
                ? getString(R.string.bo_req_user_deleted) : request.userPid.substring(0, 8) + "…");
        ligne(rows, R.drawable.ic_shield, R.string.bo_req_handled_by,
                request.handledBy == null ? getString(R.string.bo_unassigned) : request.handledBy);
        if (RequestRules.concernsInpdp(request.recordType)) {
            ligne(rows, R.drawable.ic_warning, R.string.bo_req_inpdp,
                    getString(request.inpdpNotified ? R.string.bo_yes : R.string.bo_no));
        }

        boolean hasDetail = request.outcome != null && !request.outcome.trim().isEmpty();
        findViewById(R.id.tvDetailTitle).setVisibility(hasDetail ? View.VISIBLE : View.GONE);
        TextView tvDetail = findViewById(R.id.tvDetail);
        tvDetail.setVisibility(hasDetail ? View.VISIBLE : View.GONE);
        tvDetail.setText(request.outcome);

        configurerBoutons();
    }

    private void ligne(LinearLayout parent, int iconRes, int labelRes, String value) {
        View row = getLayoutInflater().inflate(R.layout.item_info_row, parent, false);
        ((ImageView) row.findViewById(R.id.ivIcon)).setImageResource(iconRes);
        ((TextView) row.findViewById(R.id.tvLabel)).setText(labelRes);
        ((TextView) row.findViewById(R.id.tvValue)).setText(value);
        parent.addView(row);
    }

    private void configurerBoutons() {
        MaterialButton primary = findViewById(R.id.btnPrimary);
        MaterialButton secondary = findViewById(R.id.btnSecondary);
        primary.setVisibility(View.GONE);
        secondary.setVisibility(View.GONE);
        if (!request.isOpen()) return;   // clôturée : consultation seule

        if (!staffId().equals(request.handledBy)) {
            secondary.setVisibility(View.VISIBLE);
            secondary.setText(R.string.bo_req_take);
            secondary.setOnClickListener(v -> prendreEnCharge());
        }
        primary.setVisibility(View.VISIBLE);
        if (RequestRules.DELETION.equals(request.recordType)) {
            primary.setText(R.string.bo_req_execute);
            primary.setOnClickListener(v -> executerSuppression());
        } else {
            primary.setText(R.string.bo_req_close);
            primary.setOnClickListener(v -> cloturer());
        }
    }

    private void prendreEnCharge() {
        if (!sessionOk()) return;
        final String id = request.requestId;
        Async.exec(this, () -> dao.takeCharge(id), () -> {
            Toast.makeText(this, getString(R.string.bo_req_taken_fmt, staffId()), Toast.LENGTH_SHORT).show();
            recharger();
        }, this::refusEtRecharger);
    }

    /** La demande doit être prise en charge par la personne qui agit (traçabilité). */
    private boolean priseEnChargeOk() {
        if (staffId().equals(request.handledBy)) return true;
        Toast.makeText(this, R.string.bo_req_take_first, Toast.LENGTH_LONG).show();
        return false;
    }

    // ================================================================ Clôture

    private void cloturer() {
        if (!sessionOk() || !priseEnChargeOk()) return;
        final View form = getLayoutInflater().inflate(R.layout.dialog_close_request, null);
        final TextInputLayout til = form.findViewById(R.id.tilAnswer);
        final TextInputEditText et = form.findViewById(R.id.etAnswer);
        final MaterialCheckBox cb = form.findViewById(R.id.cbInpdp);
        cb.setVisibility(RequestRules.concernsInpdp(request.recordType) ? View.VISIBLE : View.GONE);
        UiUtils.clearErrorOnInput(til);

        final AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.bo_req_close_title)
                .setView(form)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.bo_req_close, null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b -> {
            if (!sessionOk()) { dialog.dismiss(); return; }
            String answer = et.getText() == null ? "" : et.getText().toString().trim();
            String error = reponseErreur(answer);
            if (error != null) {
                UiUtils.showFieldError(til, error);
                return;
            }
            final String id = request.requestId;
            final boolean inpdp = cb.isChecked();
            Async.exec(this, () -> dao.close(id, answer, inpdp), () -> {
                Toast.makeText(this, R.string.bo_req_closed_done, Toast.LENGTH_SHORT).show();
                dialog.dismiss();
                recharger();
            }, e -> {
                dialog.dismiss();
                return refusEtRecharger(e);
            });
        }));
        dialog.show();
    }

    private String reponseErreur(String answer) {
        switch (ValidationUtils.validateText(answer, RequestRules.OUTCOME_MIN, RequestRules.OUTCOME_MAX)) {
            case EMPTY:     return getString(R.string.error_answer_empty);
            case TOO_SHORT: return getString(R.string.error_answer_short);
            case TOO_LONG:  return getString(R.string.error_answer_long);
            default:        return null;
        }
    }

    // ============================================================ Suppression

    private void executerSuppression() {
        if (!sessionOk() || !priseEnChargeOk()) return;
        if (!RequestRules.canExecuteDeletion(request.recordType, request.isOpen(), request.userPid)) return;
        final String word = getString(R.string.delete_confirm_word);
        View content = getLayoutInflater().inflate(R.layout.dialog_delete_confirm, null, false);
        ((TextView) content.findViewById(R.id.tvDialogMessage))
                .setText(getString(R.string.bo_req_execute_message_fmt, word));
        final TextInputLayout til = content.findViewById(R.id.tilConfirm);
        final TextInputEditText et = content.findViewById(R.id.etConfirm);
        UiUtils.clearErrorOnInput(til);

        final AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.bo_req_execute_title)
                .setView(content)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.bo_req_execute, null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b -> {
            if (!sessionOk()) { dialog.dismiss(); return; }
            String typed = et.getText() == null ? "" : et.getText().toString();
            switch (ValidationUtils.checkConfirmWord(typed, word)) {
                case EMPTY:
                    UiUtils.showFieldError(til, getString(R.string.delete_error_empty));
                    return;
                case WRONG:
                    UiUtils.showFieldError(til, getString(R.string.delete_error_wrong_fmt, word));
                    return;
                default:
                    break;
            }
            // Le serveur supprime en cascade (consentements et demandes gardés sans lien)
            // et trace la suppression par le pseudonyme seulement.
            // Réponse enregistrée en français : c'est la langue de travail de l'équipe
            final String id = request.requestId;
            Async.exec(this, () -> dao.executeDeletion(id,
                    "Compte et données personnelles supprimés ; consentements et demandes conservés sans lien."), () -> {
                Toast.makeText(this, R.string.bo_req_executed, Toast.LENGTH_LONG).show();
                dialog.dismiss();
                recharger();
            }, e -> {
                dialog.dismiss();
                return refusEtRecharger(e);
            });
        }));
        dialog.show();
    }

    private void recharger() {
        Async.run(this, () -> dao.get(requestId), r -> {
            request = r;
            afficher();
        }, e -> {
            if (e.status != 404) return false;
            finish();
            return true;
        });
    }

    /** Action refusée (demande close entre-temps…) : message du serveur puis état réel. */
    private boolean refusEtRecharger(ApiException e) {
        if (e.status != 409 && e.status != 400) return false;
        Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
        recharger();
        return true;
    }
}
