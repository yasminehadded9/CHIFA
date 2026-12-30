package com.example.chifaa.backoffice;

import android.view.View;
import android.widget.AutoCompleteTextView;

import androidx.appcompat.app.AppCompatActivity;

import com.example.chifaa.R;
import com.example.chifaa.utils.AppConstants;
import com.example.chifaa.utils.DateUtils;
import com.example.chifaa.utils.LabelUtils;
import com.example.chifaa.utils.ValidationUtils;
import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointBackward;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * B4 — Champs "date + mode de vérification" (layout dialog_verify), utilisés à l'ajout
 * d'un service et dans la boîte « Marquer vérifié ».
 * Calendrier limité aux 12 derniers mois ; la date est re-vérifiée par ValidationUtils.
 */
public class VerificationForm {

    private final AppCompatActivity activity;
    private final TextInputLayout tilDate, tilMethod;
    private final TextInputEditText etDate;
    private final AutoCompleteTextView acMethod;
    private final LocalDate today = LocalDate.parse(DateUtils.todayUtc());
    private String dateIso;

    public VerificationForm(AppCompatActivity activity, View root) {
        this.activity = activity;
        tilDate = root.findViewById(R.id.tilVerifiedDate);
        tilMethod = root.findViewById(R.id.tilMethod);
        etDate = root.findViewById(R.id.etVerifiedDate);
        acMethod = root.findViewById(R.id.acMethod);

        setDate(today.toString());   // proposition par défaut : aujourd'hui
        View.OnClickListener pick = v -> choisirDate();
        etDate.setOnClickListener(pick);
        tilDate.setEndIconOnClickListener(pick);
        acMethod.setOnItemClickListener((p, v, pos, id) -> tilMethod.setError(null));
    }

    public void setMethod(String code) {
        BoUi.select(activity, acMethod, R.array.verification_methods, AppConstants.VERIFICATION_METHODS, code);
    }

    private void setDate(String iso) {
        dateIso = iso;
        etDate.setText(LabelUtils.longDate(iso));
        tilDate.setError(null);
    }

    public String date() { return dateIso; }

    public String method() {
        return BoUi.selectedCode(activity, acMethod, R.array.verification_methods, AppConstants.VERIFICATION_METHODS);
    }

    /** Affiche les erreurs ; renvoie vrai si date et mode sont valides. */
    public boolean validate() {
        boolean ok = true;
        switch (ValidationUtils.validateVerificationDate(dateIso, today)) {
            case EMPTY:
            case INVALID: tilDate.setError(activity.getString(R.string.error_verified_empty)); ok = false; break;
            case FUTURE:  tilDate.setError(activity.getString(R.string.error_verified_future)); ok = false; break;
            case TOO_OLD: tilDate.setError(activity.getString(R.string.error_verified_old)); ok = false; break;
            default: break;
        }
        if (method() == null) {
            tilMethod.setError(activity.getString(R.string.error_method));
            ok = false;
        }
        return ok;
    }

    private void choisirDate() {
        long min = today.minusMonths(ValidationUtils.VERIFICATION_MAX_MONTHS)
                .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
        long max = today.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
        long current = LocalDate.parse(dateIso).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
        CalendarConstraints constraints = new CalendarConstraints.Builder()
                .setStart(min).setEnd(max).setOpenAt(current)
                .setValidator(DateValidatorPointBackward.before(max + 1))
                .build();
        MaterialDatePicker<Long> picker = MaterialDatePicker.Builder.datePicker()
                .setTitleText(R.string.bo_field_verified_date)
                .setCalendarConstraints(constraints)
                .setSelection(current)
                .build();
        picker.addOnPositiveButtonClickListener(selection -> {
            SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            iso.setTimeZone(TimeZone.getTimeZone("UTC"));
            setDate(iso.format(new Date(selection)));
        });
        picker.show(activity.getSupportFragmentManager(), "verified");
    }
}
