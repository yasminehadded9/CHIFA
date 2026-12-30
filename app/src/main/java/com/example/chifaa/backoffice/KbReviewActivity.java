package com.example.chifaa.backoffice;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.AutoCompleteTextView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.example.chifaa.R;
import com.example.chifaa.network.Async;
import com.example.chifaa.network.CatalogSync;
import com.example.chifaa.database.KbAdminDao;
import com.example.chifaa.models.KbItem;
import com.example.chifaa.utils.AppConstants;
import com.example.chifaa.utils.DateUtils;
import com.example.chifaa.utils.LabelUtils;
import com.example.chifaa.utils.UiUtils;
import com.example.chifaa.utils.ValidationUtils;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointForward;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * B2 — Détail d'une fiche et cycle de validation :
 *
 *   Brouillon ──(relecteur clinique : Approuver)──► Approuvée ──(Retirer)──► Retirée
 *       ▲                                              │
 *       └──────────(équipe contenu : nouvelle version)─┘
 *
 * Les boutons affichés dépendent du STATUT et du RÔLE connecté.
 * Approbation : date de revue = aujourd'hui, date de nouvelle revue (≤ 3 ans) et niveau
 * de preuve obligatoires, code du relecteur enregistré. Si la fiche remplace une ancienne
 * version, l'ancienne est retirée dans la même transaction.
 */
public class KbReviewActivity extends StaffBaseActivity {

    public static final String EXTRA_ID = "content_id";

    private KbAdminDao dao;
    private String contentId;
    private KbItem item;

    /** Date de nouvelle revue choisie dans la boîte d'approbation (ISO). */
    private String selectedExpiry;

    @Override
    protected boolean isAllowed(String role) {
        return StaffRoles.canSeeContent(role);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_kb_review);
        UiUtils.setupHeader(this, 0, R.string.bo_kb_review_title, R.string.bo_kb_subtitle);
        dao = new KbAdminDao(this);
        contentId = getIntent().getStringExtra(EXTRA_ID);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!staffSession.isValid()) return;
        if (contentId == null) {
            finish();
            return;
        }
        charger(contentId);
    }

    /** Fiche + version qu'elle remplace, lues auprès de l'API. */
    private void charger(final String id) {
        Async.run(this, () -> dao.getWithPrevious(id), pair -> {
            item = pair[0];
            afficher(pair[1]);
        }, e -> {
            if (e.status != 404) return false;
            finish();
            return true;
        });
    }

    private void afficher(KbItem previous) {
        ((TextView) findViewById(R.id.tvHeaderTitle)).setText(item.contentId + " · " + item.contentVersion);
        ((TextView) findViewById(R.id.tvTitle)).setText(item.title);
        ((TextView) findViewById(R.id.tvContent)).setText(item.contentText);

        // Ancienne version remplacée par ce brouillon
        TextView tvPrevious = findViewById(R.id.tvPrevious);
        if (previous != null && AppConstants.APPROVED.equals(previous.approvalStatus)) {
            tvPrevious.setVisibility(View.VISIBLE);
            tvPrevious.setText(getString(R.string.bo_kb_previous_fmt, previous.contentId, previous.contentVersion));
        } else {
            tvPrevious.setVisibility(View.GONE);
        }

        LinearLayout rows = findViewById(R.id.infoRows);
        rows.removeAllViews();
        String notSet = getString(R.string.bo_not_set);
        ligne(rows, R.drawable.ic_check_circle, R.string.bo_kb_status,
                LabelUtils.label(this, R.array.approval_statuses, AppConstants.APPROVAL_STATUSES, item.approvalStatus));
        ligne(rows, R.drawable.ic_book, R.string.bo_info_topic,
                LabelUtils.label(this, R.array.kb_topics, AppConstants.KB_TOPICS, item.topic) + " · "
                        + LabelUtils.label(this, R.array.content_languages, AppConstants.CONTENT_LANGUAGES, item.language));
        ligne(rows, R.drawable.ic_info, R.string.bo_info_source,
                LabelUtils.label(this, R.array.source_types, AppConstants.SOURCE_TYPES, item.sourceType)
                        + "\n" + item.sourceReference);
        ligne(rows, R.drawable.ic_star, R.string.bo_info_evidence,
                (item.evidenceLevel == null ? notSet
                        : LabelUtils.label(this, R.array.evidence_levels, AppConstants.EVIDENCE_LEVELS, item.evidenceLevel))
                        + " · " + (item.localApplicability == null ? notSet
                        : LabelUtils.label(this, R.array.local_applicability, AppConstants.LOCAL_APPLICABILITY, item.localApplicability)));
        if (item.clinicalReviewer != null) {
            ligne(rows, R.drawable.ic_shield, R.string.bo_kb_reviewer, item.clinicalReviewer);
        }
        if (item.reviewDate != null) {
            ligne(rows, R.drawable.ic_calendar, R.string.bo_kb_review_dates,
                    LabelUtils.mediumDate(item.reviewDate) + " → "
                            + (item.expiryDate == null ? notSet : LabelUtils.mediumDate(item.expiryDate)));
        }

        configurerBoutons();
    }

    private void ligne(LinearLayout parent, int iconRes, int labelRes, String value) {
        View row = getLayoutInflater().inflate(R.layout.item_info_row, parent, false);
        ((ImageView) row.findViewById(R.id.ivIcon)).setImageResource(iconRes);
        ((TextView) row.findViewById(R.id.tvLabel)).setText(labelRes);
        ((TextView) row.findViewById(R.id.tvValue)).setText(value);
        parent.addView(row);
    }

    /** Boutons selon le statut de la fiche ET le rôle connecté. */
    private void configurerBoutons() {
        MaterialButton primary = findViewById(R.id.btnPrimary);
        MaterialButton secondary = findViewById(R.id.btnSecondary);
        primary.setVisibility(View.GONE);
        secondary.setVisibility(View.GONE);
        String role = role();

        if (KbAdminDao.DRAFT.equals(item.approvalStatus)) {
            if (StaffRoles.canEditContent(role)) {
                secondary.setVisibility(View.VISIBLE);
                secondary.setText(R.string.bo_kb_edit);
                secondary.setOnClickListener(v -> modifier(item.contentId));
            }
            if (StaffRoles.canReviewContent(role)) {
                primary.setVisibility(View.VISIBLE);
                primary.setText(R.string.bo_kb_approve);
                primary.setOnClickListener(v -> approuver());
            }
        } else if (AppConstants.APPROVED.equals(item.approvalStatus)) {
            if (StaffRoles.canEditContent(role)) {
                secondary.setVisibility(View.VISIBLE);
                secondary.setText(R.string.bo_kb_new_version);
                secondary.setOnClickListener(v -> nouvelleVersion());
            }
            if (StaffRoles.canReviewContent(role)) {
                primary.setVisibility(View.VISIBLE);
                primary.setText(R.string.bo_kb_retire);
                primary.setOnClickListener(v -> retirer());
            }
        }
        // Retirée : consultation seule
    }

    private void modifier(String id) {
        if (!sessionOk()) return;
        Intent i = new Intent(this, KbEditActivity.class);
        i.putExtra(KbEditActivity.EXTRA_ID, id);
        startActivity(i);
    }

    /** "Une fiche modifiée crée une nouvelle version" : l'ancienne reste visible jusqu'à l'approbation. */
    private void nouvelleVersion() {
        if (!sessionOk()) return;
        final String id = item.contentId;
        Async.run(this, () -> dao.get(dao.createNewVersion(id)), draft -> {
            Toast.makeText(this, getString(R.string.bo_new_version_created_fmt,
                    draft.contentId + " " + draft.contentVersion), Toast.LENGTH_LONG).show();
            modifier(draft.contentId);
        });
    }

    // ============================================================== Approbation

    private void approuver() {
        if (!sessionOk()) return;
        final View form = getLayoutInflater().inflate(R.layout.dialog_approve, null);
        final TextInputLayout tilExpiry = form.findViewById(R.id.tilExpiry);
        final TextInputLayout tilEvidence = form.findViewById(R.id.tilEvidence);
        final TextInputEditText etExpiry = form.findViewById(R.id.etExpiry);
        final AutoCompleteTextView acEvidence = form.findViewById(R.id.acEvidence);
        ((TextView) form.findViewById(R.id.tvApproveText)).setText(getString(R.string.bo_approve_text_fmt, staffId()));

        final LocalDate today = LocalDate.parse(DateUtils.todayUtc());
        // Proposition par défaut : nouvelle revue dans 1 an
        selectedExpiry = today.plusYears(1).toString();
        etExpiry.setText(LabelUtils.longDate(selectedExpiry));
        BoUi.select(this, acEvidence, R.array.evidence_levels, AppConstants.EVIDENCE_LEVELS, item.evidenceLevel);
        acEvidence.setOnItemClickListener((p, v, pos, id) -> tilEvidence.setError(null));

        View.OnClickListener pick = v -> choisirDate(today, tilExpiry, etExpiry);
        etExpiry.setOnClickListener(pick);
        tilExpiry.setEndIconOnClickListener(pick);

        final AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.bo_approve_title)
                .setView(form)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.bo_kb_approve, null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b -> {
            if (!sessionOk()) { dialog.dismiss(); return; }
            boolean ok = true;
            switch (ValidationUtils.validateExpiry(selectedExpiry, today)) {
                case EMPTY:            tilExpiry.setError(getString(R.string.error_expiry_empty)); ok = false; break;
                case NOT_AFTER_REVIEW: tilExpiry.setError(getString(R.string.error_expiry_before)); ok = false; break;
                case TOO_FAR:          tilExpiry.setError(getString(R.string.error_expiry_far)); ok = false; break;
                default: break;
            }
            String evidence = BoUi.selectedCode(this, acEvidence, R.array.evidence_levels, AppConstants.EVIDENCE_LEVELS);
            if (evidence == null) {
                tilEvidence.setError(getString(R.string.error_evidence));
                ok = false;
            }
            if (!ok) {
                UiUtils.shake(form);
                return;
            }
            // Date de revue (aujourd'hui) et relecteur (membre connecté) : fixés par le serveur
            final String id = item.contentId, expiry = selectedExpiry;
            Async.exec(this, () -> dao.approve(id, expiry, evidence), () -> {
                Toast.makeText(this, R.string.bo_approved, Toast.LENGTH_LONG).show();
                dialog.dismiss();
                CatalogSync.syncInBackground(this);   // la fiche validée rejoint la copie hors ligne
                charger(id);
            }, e -> {
                if (e.is("expiry_too_far")) { tilExpiry.setError(getString(R.string.error_expiry_far)); return true; }
                if (e.is("expiry_not_after_review")) { tilExpiry.setError(getString(R.string.error_expiry_before)); return true; }
                return false;
            });
        }));
        dialog.show();
    }

    /** Calendrier limité à [demain ; aujourd'hui + 3 ans] (re-vérifié par validateExpiry). */
    private void choisirDate(LocalDate today, final TextInputLayout til, final TextInputEditText et) {
        long min = today.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
        long max = today.plusYears(ValidationUtils.EXPIRY_MAX_YEARS).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
        long current = LocalDate.parse(selectedExpiry).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
        CalendarConstraints constraints = new CalendarConstraints.Builder()
                .setStart(min).setEnd(max).setOpenAt(current)
                .setValidator(DateValidatorPointForward.from(min))
                .build();
        MaterialDatePicker<Long> picker = MaterialDatePicker.Builder.datePicker()
                .setTitleText(R.string.bo_field_expiry)
                .setCalendarConstraints(constraints)
                .setSelection(current)
                .build();
        picker.addOnPositiveButtonClickListener(selection -> {
            SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            iso.setTimeZone(TimeZone.getTimeZone("UTC"));
            selectedExpiry = iso.format(new Date(selection));
            et.setText(LabelUtils.longDate(selectedExpiry));
            til.setError(null);
        });
        picker.show(getSupportFragmentManager(), "expiry");
    }

    // ================================================================== Retrait

    private void retirer() {
        if (!sessionOk()) return;
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.bo_retire_title)
                .setMessage(R.string.bo_retire_message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.bo_kb_retire, (d, w) -> {
                    if (!sessionOk()) return;
                    final String id = item.contentId;
                    Async.exec(this, () -> dao.retire(id), () -> {
                        Toast.makeText(this, R.string.bo_retired, Toast.LENGTH_SHORT).show();
                        CatalogSync.syncInBackground(this);   // retirée aussi de la copie hors ligne
                        charger(id);
                    });
                })
                .show();
    }
}
