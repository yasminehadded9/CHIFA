package com.example.chifaa.utils;

import android.text.format.DateFormat;
import android.view.View;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.example.chifaa.R;
import com.example.chifaa.database.AppointmentDao;
import com.example.chifaa.network.Async;
import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointForward;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;

import java.text.SimpleDateFormat;
import java.time.LocalDateTime;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Boîte « Ajouter un rendez-vous » : date (calendrier, à partir d'aujourd'hui), heure
 * (horloge), intitulé facultatif. Contrôles : ValidationUtils.validateAppointment
 * (dans le futur, à moins de 2 ans, intitulé ≤ 60 caractères).
 */
public final class AppointmentDialog {

    private AppointmentDialog() { }

    public static void show(final AppCompatActivity a, final Runnable onSaved) {
        final View form = a.getLayoutInflater().inflate(R.layout.dialog_appointment, null);
        final TextInputLayout tilDate = form.findViewById(R.id.tilAppDate);
        final TextInputLayout tilTime = form.findViewById(R.id.tilAppTime);
        final TextInputLayout tilLabel = form.findViewById(R.id.tilAppLabel);
        final TextInputEditText etDate = form.findViewById(R.id.etAppDate);
        final TextInputEditText etTime = form.findViewById(R.id.etAppTime);
        final TextInputEditText etLabel = form.findViewById(R.id.etAppLabel);
        final String[] chosen = new String[2];   // {"yyyy-MM-dd", "HH:mm"}
        UiUtils.clearErrorOnInput(tilLabel);

        etDate.setOnClickListener(v -> {
            CalendarConstraints c = new CalendarConstraints.Builder()
                    .setValidator(DateValidatorPointForward.now()).build();
            MaterialDatePicker<Long> picker = MaterialDatePicker.Builder.datePicker()
                    .setTitleText(R.string.appointment_date)
                    .setCalendarConstraints(c)
                    .setSelection(MaterialDatePicker.todayInUtcMilliseconds())
                    .build();
            picker.addOnPositiveButtonClickListener(sel -> {
                SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
                iso.setTimeZone(TimeZone.getTimeZone("UTC"));
                chosen[0] = iso.format(new Date(sel));
                etDate.setText(LabelUtils.longDate(chosen[0]));
                tilDate.setError(null);
            });
            picker.show(a.getSupportFragmentManager(), "app_date");
        });
        etTime.setOnClickListener(v -> {
            MaterialTimePicker picker = new MaterialTimePicker.Builder()
                    .setTimeFormat(DateFormat.is24HourFormat(a) ? TimeFormat.CLOCK_24H : TimeFormat.CLOCK_12H)
                    .setHour(9).setMinute(0)
                    .setTitleText(R.string.appointment_time)
                    .build();
            picker.addOnPositiveButtonClickListener(x -> {
                chosen[1] = String.format(Locale.US, "%02d:%02d", picker.getHour(), picker.getMinute());
                etTime.setText(chosen[1]);
                tilTime.setError(null);
            });
            picker.show(a.getSupportFragmentManager(), "app_time");
        });

        final AlertDialog dialog = new MaterialAlertDialogBuilder(a)
                .setTitle(R.string.appointment_add_title)
                .setView(form)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.bo_save, null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b -> {
            if (chosen[0] == null) { tilDate.setError(a.getString(R.string.appointment_error_date)); return; }
            if (chosen[1] == null) { tilTime.setError(a.getString(R.string.appointment_error_time)); return; }
            String when = chosen[0] + "T" + chosen[1];
            String label = etLabel.getText() == null ? "" : etLabel.getText().toString().trim();
            switch (ValidationUtils.validateAppointment(when, label, LocalDateTime.now())) {
                case PAST:
                    tilTime.setError(a.getString(R.string.appointment_error_past));
                    return;
                case TOO_FAR:
                    tilDate.setError(a.getString(R.string.appointment_error_far));
                    return;
                case LABEL_TOO_LONG:
                    tilLabel.setError(a.getString(R.string.appointment_error_label));
                    return;
                case EMPTY:
                    tilDate.setError(a.getString(R.string.appointment_error_date));
                    return;
                default:
                    break;
            }
            final String l = label;
            Async.exec(a, () -> new AppointmentDao(a).add(when, l), () -> {
                dialog.dismiss();
                if (onSaved != null) onSaved.run();
            });
        }));
        dialog.show();
    }
}
