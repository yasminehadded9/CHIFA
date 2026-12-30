package com.example.chifaa.backoffice;

import android.os.Bundle;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.example.chifaa.R;
import com.example.chifaa.network.ApiException;
import com.example.chifaa.network.Async;
import com.example.chifaa.database.DirectoryDao;
import com.example.chifaa.database.SafetyDao;
import com.example.chifaa.models.Organisation;
import com.example.chifaa.models.SafetyEvent;
import com.example.chifaa.models.StaffMember;
import com.example.chifaa.utils.AppConstants;
import com.example.chifaa.utils.DateUtils;
import com.example.chifaa.utils.LabelUtils;
import com.example.chifaa.utils.UiUtils;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputLayout;

import java.util.List;

/**
 * B3 — Traitement d'une alerte par le référent sécurité.
 *
 *   Ouverte      : [Attribuer…]          [Me l'attribuer]
 *   En cours     : [Réattribuer…]        [Marquer résolue]   (action menée, orientation)
 *   Résolue      : [Rouvrir]             [Clore]             (+ mise à jour de la suite si orientation)
 *   Close        : consultation seule
 *
 * Le message déclencheur est un contenu sensible : le serveur inscrit chaque consultation
 * dans access_log (Read, "Safety follow-up") et chaque modification (Edit).
 */
public class SafetyEventActivity extends StaffBaseActivity {

    public static final String EXTRA_ID = "event_id";

    private SafetyDao dao;
    private String eventId;
    private SafetyEvent event;

    @Override
    protected boolean isAllowed(String role) {
        return StaffRoles.canHandleSafety(role);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_safety_event);
        UiUtils.setupHeader(this, 0, R.string.bo_event_title, R.string.bo_safety_subtitle);
        dao = new SafetyDao(this);
        eventId = getIntent().getStringExtra(EXTRA_ID);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!staffSession.isValid()) return;
        if (eventId == null) {
            finish();
            return;
        }
        recharger();
    }

    private void afficher() {
        ((TextView) findViewById(R.id.tvHeaderTitle)).setText(event.shortId());

        LinearLayout rows = findViewById(R.id.infoRows);
        rows.removeAllViews();
        ligne(rows, R.drawable.ic_warning, R.string.bo_event_severity,
                LabelUtils.label(this, R.array.severities, AppConstants.SEVERITIES, event.severity));
        ligne(rows, R.drawable.ic_info, R.string.bo_event_trigger,
                LabelUtils.label(this, R.array.trigger_types, AppConstants.TRIGGER_TYPES, event.triggerType));
        ligne(rows, R.drawable.ic_calendar, R.string.bo_event_flagged,
                LabelUtils.mediumDateTimeUtc(event.flaggedAt) + " " + LabelUtils.timeOfDay(event.flaggedAt));
        // Pseudonyme seulement : jamais de nom ni de téléphone dans la file de sécurité
        ligne(rows, R.drawable.ic_person, R.string.bo_event_user, event.userPid == null
                ? getString(R.string.bo_event_user_deleted) : event.userPid.substring(0, 8) + "…");
        ligne(rows, R.drawable.ic_check_circle, R.string.bo_event_status,
                LabelUtils.label(this, R.array.event_statuses, AppConstants.EVENT_STATUSES, event.status));
        ligne(rows, R.drawable.ic_shield, R.string.bo_event_referent,
                event.reviewerId == null ? getString(R.string.bo_unassigned) : event.reviewerId);
        if (event.actionTaken != null) {
            ligne(rows, R.drawable.ic_chat, R.string.bo_event_action,
                    LabelUtils.label(this, R.array.actions_taken, AppConstants.ACTIONS_TAKEN, event.actionTaken));
        }
        if (event.orgId != null) {
            ligne(rows, R.drawable.ic_place, R.string.bo_event_org,
                    event.orgId + (event.orgName == null ? "" : " · " + event.orgName));
        }
        if (event.referralOutcome != null && SafetyRules.REFERRAL.equals(event.actionTaken)) {
            ligne(rows, R.drawable.ic_info, R.string.bo_event_outcome,
                    LabelUtils.label(this, R.array.referral_outcomes, AppConstants.REFERRAL_OUTCOMES, event.referralOutcome));
        }
        // Délai : calculé, jamais stocké
        if (event.resolvedAt != null) {
            ligne(rows, R.drawable.ic_calendar, R.string.bo_event_delay,
                    BoUi.duration(this, SafetyRules.minutesBetween(event.flaggedAt, event.resolvedAt)));
        } else {
            ligne(rows, R.drawable.ic_calendar, R.string.bo_event_delay_running,
                    BoUi.duration(this, SafetyRules.minutesBetween(event.flaggedAt, DateUtils.nowUtc())));
        }

        TextView tvMessage = findViewById(R.id.tvMessage);
        tvMessage.setText(event.triggerText == null ? getString(R.string.bo_event_message_none) : event.triggerText);
        // Message en arabe ou en darija : affichage de droite à gauche
        tvMessage.setTextDirection(event.triggerText != null && !"French".equals(event.triggerLanguage)
                ? View.TEXT_DIRECTION_ANY_RTL : View.TEXT_DIRECTION_LOCALE);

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

        if (SafetyRules.OPEN.equals(event.status) || SafetyRules.IN_PROGRESS.equals(event.status)) {
            secondary.setVisibility(View.VISIBLE);
            secondary.setText(R.string.bo_assign);
            secondary.setOnClickListener(v -> choisirReferent());
            primary.setVisibility(View.VISIBLE);
            if (SafetyRules.OPEN.equals(event.status)) {
                primary.setText(R.string.bo_assign_me);
                primary.setOnClickListener(v -> attribuer(staffId()));
            } else {
                primary.setText(R.string.bo_resolve);
                primary.setOnClickListener(v -> resoudre());
            }
        } else if (SafetyRules.RESOLVED.equals(event.status)) {
            secondary.setVisibility(View.VISIBLE);
            if (SafetyRules.REFERRAL.equals(event.actionTaken)) {
                secondary.setText(R.string.bo_update_outcome);
                secondary.setOnClickListener(v -> majSuite());   // la boîte propose aussi « Rouvrir »
            } else {
                secondary.setText(R.string.bo_reopen);
                secondary.setOnClickListener(v -> rouvrir());
            }
            primary.setVisibility(View.VISIBLE);
            primary.setText(R.string.bo_close);
            primary.setOnClickListener(v -> clore());
        }
        // Close : consultation seule
    }

    // ============================================================ Attribution

    private void choisirReferent() {
        if (!sessionOk()) return;
        Async.run(this, dao::referents, this::choisirReferent);
    }

    private void choisirReferent(List<StaffMember> all) {
        // Liste sans doublon : on retire la personne connectée quand le bouton « Me l'attribuer »
        // est affiché (alerte ouverte), et le référent déjà attribué (rien à changer)
        final List<StaffMember> referents = new java.util.ArrayList<>();
        boolean meButtonShown = SafetyRules.OPEN.equals(event.status);
        for (StaffMember m : all) {
            if (meButtonShown && m.staffId.equals(staffId())) continue;
            if (m.staffId.equals(event.reviewerId)) continue;
            referents.add(m);
        }
        if (referents.isEmpty()) {
            Toast.makeText(this, R.string.bo_no_referent, Toast.LENGTH_LONG).show();
            return;
        }
        String[] items = new String[referents.size()];
        for (int i = 0; i < items.length; i++) {
            StaffMember m = referents.get(i);
            items[i] = m.staffId + " · " + m.login + " ("
                    + LabelUtils.label(this, R.array.staff_roles, AppConstants.STAFF_ROLES, m.role) + ")";
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.bo_assign_title)
                .setSingleChoiceItems(items, -1, (d, which) -> {
                    d.dismiss();
                    attribuer(referents.get(which).staffId);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void attribuer(String reviewerId) {
        if (!sessionOk()) return;
        final String id = event.eventId;
        Async.exec(this, () -> dao.assign(id, reviewerId), () -> {
            Toast.makeText(this, getString(R.string.bo_assigned_done_fmt, reviewerId), Toast.LENGTH_SHORT).show();
            recharger();
        }, this::refusEtRecharger);
    }

    // ============================================================= Résolution

    private void resoudre() {
        if (!sessionOk()) return;
        if (event.reviewerId == null) {
            Toast.makeText(this, R.string.error_reviewer_needed, Toast.LENGTH_LONG).show();
            return;
        }
        final View form = getLayoutInflater().inflate(R.layout.dialog_resolve, null);
        final TextInputLayout tilAction = form.findViewById(R.id.tilAction);
        final TextInputLayout tilOrg = form.findViewById(R.id.tilOrg);
        final TextInputLayout tilOutcome = form.findViewById(R.id.tilOutcome);
        final AutoCompleteTextView acAction = form.findViewById(R.id.acAction);
        final AutoCompleteTextView acOrg = form.findViewById(R.id.acOrg);
        final AutoCompleteTextView acOutcome = form.findViewById(R.id.acOutcome);

        // Services de l'annuaire proposés pour l'orientation (copie locale synchronisée)
        final List<Organisation> orgs = new DirectoryDao(this).search(null, null);
        String[] orgLabels = new String[orgs.size()];
        for (int i = 0; i < orgLabels.length; i++) orgLabels[i] = orgs.get(i).orgId + " · " + orgs.get(i).name;
        acOrg.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, orgLabels));

        BoUi.select(this, acAction, R.array.actions_taken, AppConstants.ACTIONS_TAKEN, event.actionTaken);
        final Runnable toggleReferral = () -> {
            boolean referral = SafetyRules.REFERRAL.equals(
                    BoUi.selectedCode(this, acAction, R.array.actions_taken, AppConstants.ACTIONS_TAKEN));
            tilOrg.setVisibility(referral ? View.VISIBLE : View.GONE);
            tilOutcome.setVisibility(referral ? View.VISIBLE : View.GONE);
        };
        toggleReferral.run();
        acAction.setOnItemClickListener((p, v, pos, id) -> { tilAction.setError(null); toggleReferral.run(); });
        acOrg.setOnItemClickListener((p, v, pos, id) -> tilOrg.setError(null));
        acOutcome.setOnItemClickListener((p, v, pos, id) -> tilOutcome.setError(null));

        final AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.bo_resolve_title)
                .setView(form)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.bo_resolve, null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b -> {
            if (!sessionOk()) { dialog.dismiss(); return; }
            String action = BoUi.selectedCode(this, acAction, R.array.actions_taken, AppConstants.ACTIONS_TAKEN);
            String orgId = null;
            String text = acOrg.getText() == null ? "" : acOrg.getText().toString();
            for (Organisation o : orgs) {
                if (text.equals(o.orgId + " · " + o.name)) orgId = o.orgId;
            }
            String outcome = BoUi.selectedCode(this, acOutcome, R.array.referral_outcomes, AppConstants.REFERRAL_OUTCOMES);

            switch (SafetyRules.validateResolution(event.reviewerId, action, orgId, outcome)) {
                case NO_ACTION:  tilAction.setError(getString(R.string.error_action)); UiUtils.shake(form); return;
                case NO_ORG:     tilOrg.setError(getString(R.string.error_org)); UiUtils.shake(form); return;
                case NO_OUTCOME: tilOutcome.setError(getString(R.string.error_outcome)); UiUtils.shake(form); return;
                case NO_REVIEWER:
                    Toast.makeText(this, R.string.error_reviewer_needed, Toast.LENGTH_LONG).show();
                    dialog.dismiss();
                    return;
                default: break;
            }
            final String id = event.eventId, fOrg = orgId;
            Async.exec(this, () -> dao.resolve(id, action, fOrg, outcome), () -> {
                Toast.makeText(this, R.string.bo_resolved_done, Toast.LENGTH_LONG).show();
                dialog.dismiss();
                recharger();
            }, e -> {
                if (e.is("no_org")) { tilOrg.setError(getString(R.string.error_org)); return true; }
                if (e.is("no_outcome")) { tilOutcome.setError(getString(R.string.error_outcome)); return true; }
                dialog.dismiss();
                return refusEtRecharger(e);
            });
        }));
        dialog.show();
    }

    /** Orientation : la suite peut évoluer (contactée → s'est rendue au service) avant la clôture. */
    private void majSuite() {
        if (!sessionOk()) return;
        String[] labels = getResources().getStringArray(R.array.referral_outcomes);
        // "Sans objet" n'a pas de sens pour une orientation : on le retire de la liste
        final String[] codes = new String[AppConstants.REFERRAL_OUTCOMES.length - 1];
        String[] items = new String[codes.length];
        int checked = -1, n = 0;
        for (int i = 0; i < AppConstants.REFERRAL_OUTCOMES.length; i++) {
            if (SafetyRules.OUTCOME_NA.equals(AppConstants.REFERRAL_OUTCOMES[i])) continue;
            codes[n] = AppConstants.REFERRAL_OUTCOMES[i];
            items[n] = labels[i];
            if (codes[n].equals(event.referralOutcome)) checked = n;
            n++;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.bo_field_outcome)
                .setSingleChoiceItems(items, -1, (d, which) -> {
                    d.dismiss();
                    if (!sessionOk()) return;
                    final String id = event.eventId, code = codes[which];
                    Async.exec(this, () -> dao.updateOutcome(id, code), () -> {
                        Toast.makeText(this, R.string.bo_outcome_updated, Toast.LENGTH_SHORT).show();
                        recharger();
                    }, this::refusEtRecharger);
                })
                .setNeutralButton(R.string.bo_reopen, (d, w) -> rouvrir())
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void rouvrir() {
        if (!sessionOk()) return;
        final String id = event.eventId;
        Async.exec(this, () -> dao.changeStatus(id, SafetyRules.IN_PROGRESS), () -> {
            Toast.makeText(this, R.string.bo_reopened_done, Toast.LENGTH_SHORT).show();
            recharger();
        }, this::refusEtRecharger);
    }

    private void clore() {
        if (!sessionOk()) return;
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.bo_close_title)
                .setMessage(R.string.bo_close_message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.bo_close, (d, w) -> {
                    if (!sessionOk()) return;
                    final String id = event.eventId;
                    Async.exec(this, () -> dao.changeStatus(id, SafetyRules.CLOSED), () -> {
                        Toast.makeText(this, R.string.bo_closed_done, Toast.LENGTH_SHORT).show();
                        recharger();
                    }, this::refusEtRecharger);
                })
                .show();
    }

    /** Relit l'événement auprès de l'API (la lecture est tracée par le serveur). */
    private void recharger() {
        Async.run(this, () -> dao.get(eventId), e -> {
            event = e;
            afficher();
        }, err -> {
            if (err.status != 404) return false;
            finish();
            return true;
        });
    }

    /** Transition refusée par le serveur (changée entre-temps par un autre référent) : on affiche l'état réel. */
    private boolean refusEtRecharger(ApiException e) {
        if (e.status != 409 && e.status != 400) return false;
        Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
        recharger();
        return true;
    }
}
