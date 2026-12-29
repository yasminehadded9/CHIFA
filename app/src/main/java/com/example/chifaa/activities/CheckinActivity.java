package com.example.chifaa.activities;

import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;


import com.example.chifaa.R;
import com.example.chifaa.utils.ChifaaActivity;
import com.example.chifaa.database.HealthDao;
import com.example.chifaa.network.Async;
import com.example.chifaa.utils.AppConstants;
import com.example.chifaa.utils.DateUtils;
import com.example.chifaa.utils.LabelUtils;
import com.example.chifaa.utils.UiUtils;
import com.example.chifaa.utils.ValidationUtils;
import com.example.chifaa.utils.MoodPicker;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointBackward;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.datepicker.MaterialPickerOnPositiveButtonClickListener;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Nouveau bilan (M3, enrichi en v5) : date, humeur du jour, intensité de chaque effet.
 * Contrôles : date obligatoire, ni future ni de plus d'un an, un seul bilan par date ;
 * humeur obligatoire (1 à 5) ; chaque effet a une intensité de 0 (aucun, par défaut) à 3 (fort).
 * Tous les effets à « Aucun » = « aucun effet ressenti ».
 */
public class CheckinActivity extends ChifaaActivity {

    private HealthDao dao;

    private TextInputLayout tilDate;
    private TextInputEditText etDate;
    private LinearLayout effectsContainer;
    private TextView tvMoodError;
    private MoodPicker moodPicker;
    /** Groupe de boutons 0–3 de chaque effet, dans l'ordre de AppConstants.SIDE_EFFECTS. */
    private final List<MaterialButtonToggleGroup> intensityGroups = new ArrayList<>();
    private static final int[] INTENSITY_BUTTONS = {R.id.btnI0, R.id.btnI1, R.id.btnI2, R.id.btnI3};

    /** Date choisie au format ISO "YYYY-MM-DD" (null = pas encore choisie). */
    private String selectedDate;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_checkin);
        UiUtils.setupHeader(this, 0, R.string.checkin_title, R.string.checkin_subtitle);

        dao = new HealthDao(this);

        tilDate = findViewById(R.id.tilDate);
        etDate = findViewById(R.id.etDate);
        effectsContainer = findViewById(R.id.effectsContainer);
        tvMoodError = findViewById(R.id.tvMoodError);

        // Date du jour proposée par défaut
        definirDate(DateUtils.todayUtc());

        moodPicker = new MoodPicker(findViewById(R.id.moodRow));
        moodPicker.setListener(mood -> tvMoodError.setVisibility(View.GONE));
        creerLignesEffets();
    }

    /** Une ligne par effet : libellé + 4 boutons (Aucun, Léger, Modéré, Fort). */
    private void creerLignesEffets() {
        String[] labels = getResources().getStringArray(R.array.side_effects);
        for (int i = 0; i < labels.length; i++) {
            View row = getLayoutInflater().inflate(R.layout.item_effect_intensity, effectsContainer, false);
            ((TextView) row.findViewById(R.id.tvEffect)).setText(labels[i]);
            MaterialButtonToggleGroup group = row.findViewById(R.id.toggleIntensity);
            // Les boutons de chaque ligne doivent avoir des identifiants uniques
            for (int level = 0; level < 4; level++) {
                View b = row.findViewById(INTENSITY_BUTTONS[level]);
                b.setId(View.generateViewId());
                b.setTag(level);
                b.setContentDescription(labels[i] + " : " + ((TextView) b).getText());
            }
            group.check(group.getChildAt(0).getId());   // « Aucun » par défaut
            intensityGroups.add(group);
            effectsContainer.addView(row);
        }
    }

    /** Intensité choisie pour la ligne i (0 à 3). */
    private int intensite(int i) {
        MaterialButtonToggleGroup group = intensityGroups.get(i);
        View checked = group.findViewById(group.getCheckedButtonId());
        return checked == null ? 0 : (Integer) checked.getTag();
    }

    // ===================================================================== Date

    /** Ouvre le calendrier : les dates futures sont désactivées. */
    public void choisirDate(View v) {
        CalendarConstraints constraints = new CalendarConstraints.Builder()
                .setValidator(DateValidatorPointBackward.now())
                .build();
        MaterialDatePicker<Long> picker = MaterialDatePicker.Builder.datePicker()
                .setTitleText(R.string.checkin_date_picker_title)
                .setCalendarConstraints(constraints)
                .setSelection(MaterialDatePicker.todayInUtcMilliseconds())
                .build();
        picker.addOnPositiveButtonClickListener(new MaterialPickerOnPositiveButtonClickListener<Long>() {
            @Override
            public void onPositiveButtonClick(Long selection) {
                // Le calendrier renvoie minuit UTC : on formate en UTC
                SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
                iso.setTimeZone(TimeZone.getTimeZone("UTC"));
                definirDate(iso.format(new Date(selection)));
            }
        });
        picker.show(getSupportFragmentManager(), "checkin_date");
    }

    private void definirDate(String isoDate) {
        selectedDate = isoDate;
        etDate.setText(LabelUtils.longDate(isoDate));
        tilDate.setError(null);
    }

    // ============================================================ Enregistrement

    public void enregistrer(View v) {
        boolean valid = true;

        // 1. Date
        String dateError = null;
        switch (ValidationUtils.validateCheckinDate(selectedDate, LocalDate.now(ZoneOffset.UTC))) {
            case EMPTY:
            case INVALID:
                dateError = getString(R.string.error_checkin_date_empty);
                break;
            case FUTURE:
                dateError = getString(R.string.error_checkin_date_future);
                break;
            case TOO_OLD:
                dateError = getString(R.string.error_checkin_date_old);
                break;
            default:
                break;   // un bilan existe déjà ce jour-là : vérifié par le serveur (409)
        }
        if (dateError != null) {
            UiUtils.showFieldError(tilDate, dateError);
            valid = false;
        }

        // 2. Humeur (obligatoire)
        int mood = moodPicker.get();
        if (!ValidationUtils.isValidMood(mood)) {
            tvMoodError.setVisibility(View.VISIBLE);
            if (valid) UiUtils.shake(findViewById(R.id.moodRow));
            valid = false;
        }

        if (!valid) return;

        // 3. Effets : seules les intensités 1 à 3 sont enregistrées (carte vide = aucun effet)
        Map<String, Integer> intensities = new LinkedHashMap<>();
        for (int i = 0; i < intensityGroups.size(); i++) {
            int level = intensite(i);
            if (level > 0) intensities.put(AppConstants.SIDE_EFFECTS[i], level);
        }
        final View save = findViewById(R.id.btnSaveCheckin);
        if (save != null) save.setEnabled(false);
        Async.exec(this, () -> dao.addCheckin(selectedDate, intensities, mood), () -> {
            Toast.makeText(this, R.string.checkin_saved, Toast.LENGTH_SHORT).show();
            finish();
        }, e -> {
            if (save != null) save.setEnabled(true);
            if (e.is("checkin_exists")) {
                UiUtils.showFieldError(tilDate, getString(R.string.error_checkin_exists));
                return true;
            }
            if (e.is(HealthDao.CONSENT_REQUIRED)) {
                Toast.makeText(this, R.string.api_health_consent_required, Toast.LENGTH_LONG).show();
                finish();
                return true;
            }
            return false;
        });
    }
}
