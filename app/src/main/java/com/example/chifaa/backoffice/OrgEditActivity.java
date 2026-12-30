package com.example.chifaa.backoffice;

import android.os.Bundle;
import android.view.View;
import android.widget.AutoCompleteTextView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import com.example.chifaa.R;
import com.example.chifaa.network.Async;
import com.example.chifaa.database.DirectoryAdminDao;
import com.example.chifaa.database.DirectoryDao;
import com.example.chifaa.models.Organisation;
import com.example.chifaa.utils.AppConstants;
import com.example.chifaa.utils.DateUtils;
import com.example.chifaa.utils.LabelUtils;
import com.example.chifaa.utils.UiUtils;
import com.example.chifaa.utils.ValidationUtils;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.time.LocalDate;

/**
 * B4 — Ajout (sans EXTRA_ID) ou modification (avec EXTRA_ID) d'un service.
 *
 * Contrôles : nom 3–200, type / gouvernorat / coût obligatoires, au moins une langue,
 * téléphone facultatif mais valide s'il est saisi (8 chiffres, 2/3/4/5/7/9),
 * adresse ≤ 300. À l'ajout, la vérification (date ≤ 12 mois + mode) est obligatoire.
 * En modification, la vérification est une action à part (« Marquer vérifié ») :
 * changer un numéro ne veut pas dire qu'on l'a vérifié.
 */
public class OrgEditActivity extends StaffBaseActivity {

    public static final String EXTRA_ID = "org_id";

    private DirectoryAdminDao dao;
    private String orgId;   // null = nouveau service

    private TextInputLayout tilName, tilType, tilGovernorate, tilPhone, tilAddress, tilCost;
    private TextInputEditText etName, etPhone, etAddress;
    private AutoCompleteTextView acType, acGovernorate, acCost;
    private ChipGroup chipsLanguages;
    private TextView tvLanguagesError;
    private VerificationForm verificationForm;

    @Override
    protected boolean isAllowed(String role) {
        return StaffRoles.canManageDirectory(role);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_org_edit);
        dao = new DirectoryAdminDao(this);

        tilName = findViewById(R.id.tilName);
        tilType = findViewById(R.id.tilType);
        tilGovernorate = findViewById(R.id.tilGovernorate);
        tilPhone = findViewById(R.id.tilPhone);
        tilAddress = findViewById(R.id.tilAddress);
        tilCost = findViewById(R.id.tilCost);
        etName = findViewById(R.id.etName);
        etPhone = findViewById(R.id.etPhone);
        etAddress = findViewById(R.id.etAddress);
        acType = findViewById(R.id.acType);
        acGovernorate = findViewById(R.id.acGovernorate);
        acCost = findViewById(R.id.acCost);
        chipsLanguages = findViewById(R.id.chipsLanguages);
        tvLanguagesError = findViewById(R.id.tvLanguagesError);

        UiUtils.clearErrorOnInput(tilName);
        UiUtils.clearErrorOnInput(tilPhone);
        UiUtils.clearErrorOnInput(tilAddress);
        acType.setOnItemClickListener((p, v, pos, id) -> tilType.setError(null));
        acGovernorate.setOnItemClickListener((p, v, pos, id) -> tilGovernorate.setError(null));
        acCost.setOnItemClickListener((p, v, pos, id) -> tilCost.setError(null));

        // Puces des langues (choix multiple)
        String[] labels = getResources().getStringArray(R.array.content_languages);
        for (int i = 0; i < AppConstants.CONTENT_LANGUAGES.length; i++) {
            Chip chip = (Chip) getLayoutInflater().inflate(R.layout.item_filter_chip, chipsLanguages, false);
            chip.setId(View.generateViewId());
            chip.setText(labels[i]);
            chip.setTag(AppConstants.CONTENT_LANGUAGES[i]);
            chip.setOnCheckedChangeListener((b, checked) -> tvLanguagesError.setVisibility(View.GONE));
            chipsLanguages.addView(chip);
        }

        orgId = getIntent().getStringExtra(EXTRA_ID);
        if (orgId == null) {
            UiUtils.setupHeader(this, 0, R.string.bo_org_new_title, R.string.bo_org_new_subtitle);
            verificationForm = new VerificationForm(this, findViewById(R.id.verifyFields));
        } else {
            Organisation o = new DirectoryDao(this).getById(orgId);
            if (o == null) {
                finish();
                return;
            }
            UiUtils.setupHeader(this, 0, R.string.bo_org_edit_title, R.string.bo_dir_subtitle);
            ((TextView) findViewById(R.id.tvHeaderSubtitle)).setText(o.orgId);
            findViewById(R.id.verifyForm).setVisibility(View.GONE);
            findViewById(R.id.verifyState).setVisibility(View.VISIBLE);
            if (savedInstanceState == null) remplir(o);
            afficherVerification(o);
        }
    }

    private void remplir(Organisation o) {
        etName.setText(o.name);
        etPhone.setText(o.phone);
        etAddress.setText(o.address);
        BoUi.select(this, acType, R.array.service_types, AppConstants.SERVICE_TYPES, o.serviceType);
        BoUi.select(this, acGovernorate, R.array.governorates, AppConstants.GOVERNORATE_CODES, o.governorate);
        BoUi.select(this, acCost, R.array.costs, AppConstants.COSTS, o.cost);
        for (int i = 0; i < chipsLanguages.getChildCount(); i++) {
            Chip chip = (Chip) chipsLanguages.getChildAt(i);
            chip.setChecked(o.languages.contains((String) chip.getTag()));
        }
    }

    private void afficherVerification(Organisation o) {
        TextView tv = findViewById(R.id.tvVerified);
        LocalDate today = LocalDate.parse(DateUtils.todayUtc());
        boolean outdated = ValidationUtils.isVerificationOutdated(o.verifiedDate, today);
        String date = LabelUtils.mediumDate(o.verifiedDate);
        tv.setText(outdated ? getString(R.string.bo_org_outdated_fmt, date)
                : getString(R.string.bo_org_last_verified_fmt, date,
                LabelUtils.label(this, R.array.verification_methods, AppConstants.VERIFICATION_METHODS, o.verificationMethod)));
        tv.setTextColor(ContextCompat.getColor(this, outdated ? R.color.state_warning : R.color.state_success));
    }

    /** android:onClick du bouton "Enregistrer". */
    public void enregistrer(View v) {
        if (!sessionOk()) return;
        UiUtils.hideKeyboard(this);
        View firstError = null;

        String name = texte(etName);
        switch (ValidationUtils.validateText(name, ValidationUtils.ORG_NAME_MIN, ValidationUtils.ORG_NAME_MAX)) {
            case EMPTY:     tilName.setError(getString(R.string.error_org_name_empty)); firstError = tilName; break;
            case TOO_SHORT: tilName.setError(getString(R.string.error_org_name_short)); firstError = tilName; break;
            case TOO_LONG:  tilName.setError(getString(R.string.error_org_name_long)); firstError = tilName; break;
            default: break;
        }
        String type = BoUi.selectedCode(this, acType, R.array.service_types, AppConstants.SERVICE_TYPES);
        if (type == null) {
            tilType.setError(getString(R.string.error_required_choice));
            if (firstError == null) firstError = tilType;
        }
        String governorate = BoUi.selectedCode(this, acGovernorate, R.array.governorates, AppConstants.GOVERNORATE_CODES);
        if (governorate == null) {
            tilGovernorate.setError(getString(R.string.error_required_choice));
            if (firstError == null) firstError = tilGovernorate;
        }

        String phone = ValidationUtils.normalizePhone(texte(etPhone));
        String phoneError = null;
        switch (ValidationUtils.validateOptionalPhone(phone)) {
            case INVALID_CHARS: phoneError = getString(R.string.phone_error_chars); break;
            case WRONG_LENGTH:  phoneError = getString(R.string.phone_error_length, phone.length()); break;
            case BAD_PREFIX:    phoneError = getString(R.string.phone_error_prefix); break;
            default: break;
        }
        if (phoneError != null) {
            tilPhone.setError(phoneError);
            if (firstError == null) firstError = tilPhone;
        }

        String address = texte(etAddress);
        if (address.length() > ValidationUtils.ADDRESS_MAX) {
            tilAddress.setError(getString(R.string.error_address_long));
            if (firstError == null) firstError = tilAddress;
        }
        String cost = BoUi.selectedCode(this, acCost, R.array.costs, AppConstants.COSTS);
        if (cost == null) {
            tilCost.setError(getString(R.string.error_required_choice));
            if (firstError == null) firstError = tilCost;
        }

        Organisation o = new Organisation();
        for (int i = 0; i < chipsLanguages.getChildCount(); i++) {
            Chip chip = (Chip) chipsLanguages.getChildAt(i);
            if (chip.isChecked()) o.languages.add((String) chip.getTag());
        }
        if (o.languages.isEmpty()) {
            tvLanguagesError.setVisibility(View.VISIBLE);
            if (firstError == null) firstError = chipsLanguages;
        }

        if (verificationForm != null && !verificationForm.validate() && firstError == null) {
            firstError = findViewById(R.id.verifyFields);
        }

        if (firstError != null) {
            UiUtils.shake(firstError);
            firstError.requestFocus();
            return;
        }

        o.name = name;
        o.serviceType = type;
        o.governorate = governorate;
        o.phone = phone.isEmpty() ? null : phone;
        o.address = address.isEmpty() ? null : address;
        o.cost = cost;

        if (orgId == null) {
            o.verifiedDate = verificationForm.date();
            o.verificationMethod = verificationForm.method();
            Async.run(this, () -> dao.create(o), id -> {
                Toast.makeText(this, getString(R.string.bo_org_created_fmt, id), Toast.LENGTH_LONG).show();
                finish();
            }, e -> {
                if (!e.is("org_id_exhausted")) return false;
                Toast.makeText(this, R.string.error_directory_full, Toast.LENGTH_LONG).show();
                return true;
            });
        } else {
            // Le serveur trace la modification ; la copie hors ligne de l'annuaire est mise à jour
            Async.exec(this, () -> dao.update(orgId, o), () -> {
                Toast.makeText(this, R.string.bo_org_saved, Toast.LENGTH_SHORT).show();
                finish();
            });
        }
    }

    /** android:onClick du bouton "Marquer vérifié" (modification uniquement). */
    public void verifier(View v) {
        if (!sessionOk() || orgId == null) return;
        final View form = getLayoutInflater().inflate(R.layout.dialog_verify, null);
        int pad = Math.round(24 * getResources().getDisplayMetrics().density);
        form.setPadding(pad, pad / 3, pad, 0);
        final VerificationForm vf = new VerificationForm(this, form);
        Organisation current = new DirectoryDao(this).getById(orgId);
        if (current != null) vf.setMethod(current.verificationMethod);

        final AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.bo_org_verify_title)
                .setView(form)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.bo_org_verify, null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b -> {
            if (!sessionOk()) { dialog.dismiss(); return; }
            if (!vf.validate()) {
                UiUtils.shake(form);
                return;
            }
            final String date = vf.date(), method = vf.method();
            Async.exec(this, () -> dao.verify(orgId, date, method), () -> {
                Toast.makeText(this, R.string.bo_org_verified_done, Toast.LENGTH_SHORT).show();
                dialog.dismiss();
                Organisation updated = new DirectoryDao(this).getById(orgId);
                if (updated != null) afficherVerification(updated);
            });
        }));
        dialog.show();
    }

    private static String texte(TextInputEditText et) {
        return et.getText() == null ? "" : et.getText().toString().trim();
    }
}
