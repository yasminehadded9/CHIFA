package com.example.chifaa.activities;

import android.os.Bundle;
import android.view.View;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.ContextCompat;

import com.example.chifaa.R;
import com.example.chifaa.utils.ChifaaActivity;
import com.example.chifaa.database.SurveyDao;
import com.example.chifaa.network.Async;
import com.example.chifaa.utils.AppConstants;
import com.example.chifaa.utils.LabelUtils;
import com.example.chifaa.utils.SessionManager;
import com.example.chifaa.utils.UiUtils;
import com.example.chifaa.utils.ValidationUtils;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.List;

/**
 * Enquête de satisfaction (module M9).
 * Affichée UNIQUEMENT si le consentement "Survey" est actif (tuile masquée + garde-fou ici).
 * Une seule réponse par vague (W1).
 */
public class SurveyActivity extends ChifaaActivity {

    private SurveyDao dao;

    private int satisfaction = 0; // 0 = pas encore noté
    private int diagnosisIndex = -1;

    private LinearLayout stars;
    private TextView tvSatisfaction, tvSatisfactionError;
    private ChipGroup chipsNeeds, chipsSources;
    private TextInputLayout tilComment;
    private TextInputEditText etComment;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_survey);
        UiUtils.setupHeader(this, 0, R.string.survey_title, R.string.survey_subtitle);

        dao = new SurveyDao(this);
        if (!new SessionManager(this).isLoggedIn()) {
            finish();
            return;
        }
        stars = findViewById(R.id.stars);
        tvSatisfaction = findViewById(R.id.tvSatisfaction);
        tvSatisfactionError = findViewById(R.id.tvSatisfactionError);
        chipsNeeds = findViewById(R.id.chipsNeeds);
        chipsSources = findViewById(R.id.chipsSources);
        tilComment = findViewById(R.id.tilComment);
        etComment = findViewById(R.id.etComment);
        UiUtils.clearErrorOnInput(tilComment);

        dessinerEtoiles();
        creerPuces(chipsNeeds, R.array.unmet_needs, AppConstants.UNMET_NEEDS);
        creerPuces(chipsSources, R.array.support_sources, AppConstants.SUPPORT_SOURCES);
        ((MaterialAutoCompleteTextView) findViewById(R.id.acDiagnosis))
                .setOnItemClickListener((parent, view, position, id) -> diagnosisIndex = position);

        // Le formulaire n'apparaît qu'une fois le consentement vérifié par le serveur
        findViewById(R.id.form).setVisibility(View.GONE);
        findViewById(R.id.btnSend).setVisibility(View.GONE);
        Async.run(this, () -> dao.getAnswerDate(), this::afficherEtat, e -> {
            if (!e.is(SurveyDao.CONSENT_REQUIRED)) return false;
            pasDeConsentement();
            return true;
        });
    }

    /** Garde-fou : pas de consentement enquête -> pas d'enquête. */
    private void pasDeConsentement() {
        new MaterialAlertDialogBuilder(this)
                .setIcon(R.drawable.ic_lock)
                .setTitle(R.string.survey_no_consent_title)
                .setMessage(R.string.survey_no_consent_message)
                .setCancelable(false)
                .setPositiveButton(R.string.ok, (d, w) -> finish())
                .show();
    }

    /** answeredOn null : formulaire ; sinon message de remerciement (une réponse par vague). */
    private void afficherEtat(String answeredOn) {
        if (answeredOn != null) {
            findViewById(R.id.alreadyBlock).setVisibility(View.VISIBLE);
            ((TextView) findViewById(R.id.tvAlready)).setText(
                    getString(R.string.survey_already_fmt, LabelUtils.longDate(answeredOn)));
            return;
        }
        findViewById(R.id.form).setVisibility(View.VISIBLE);
        findViewById(R.id.btnSend).setVisibility(View.VISIBLE);
    }

    /** 5 étoiles cliquables pour la note de satisfaction. */
    private void dessinerEtoiles() {
        stars.removeAllViews();
        int size = Math.round(44 * getResources().getDisplayMetrics().density);
        for (int i = 1; i <= 5; i++) {
            final int rating = i;
            ImageButton star = new ImageButton(this);
            star.setLayoutParams(new LinearLayout.LayoutParams(size, size));
            star.setBackground(null);
            boolean filled = i <= satisfaction;
            star.setImageResource(filled ? R.drawable.ic_star : R.drawable.ic_star_border);
            star.setColorFilter(ContextCompat.getColor(this, filled ? R.color.brand_amber : R.color.text_hint));
            star.setContentDescription(getString(R.string.survey_rate_fmt, i));
            star.setOnClickListener(v -> {
                satisfaction = rating;
                tvSatisfactionError.setVisibility(View.GONE);
                dessinerEtoiles();
            });
            stars.addView(star);
        }
        tvSatisfaction.setText(satisfaction == 0 ? "" : getString(R.string.survey_satisfaction_fmt, satisfaction));
    }

    private void creerPuces(ChipGroup group, int labelsArray, String[] codes) {
        String[] labels = getResources().getStringArray(labelsArray);
        for (int i = 0; i < codes.length; i++) {
            Chip chip = (Chip) getLayoutInflater().inflate(R.layout.item_filter_chip, group, false);
            chip.setId(View.generateViewId());
            chip.setText(labels[i]);
            chip.setTag(codes[i]);
            chip.setOnCheckedChangeListener((b, checked) -> tilComment.setError(null));
            group.addView(chip);
        }
    }

    private List<String> codesCoches(ChipGroup group) {
        List<String> codes = new ArrayList<>();
        for (int i = 0; i < group.getChildCount(); i++) {
            Chip chip = (Chip) group.getChildAt(i);
            if (chip.isChecked()) codes.add((String) chip.getTag());
        }
        return codes;
    }

    /** Bouton "Envoyer mes réponses". */
    public void envoyer(View v) {
        boolean valid = true;

        // 1. Satisfaction obligatoire
        if (!ValidationUtils.isValidSatisfaction(satisfaction)) {
            tvSatisfactionError.setVisibility(View.VISIBLE);
            UiUtils.shake(stars);
            valid = false;
        }

        // 2. Commentaire : longueur, et obligatoire si "Autre" est coché
        List<String> needs = codesCoches(chipsNeeds);
        String comment = etComment.getText() == null ? "" : etComment.getText().toString().trim();
        switch (ValidationUtils.validateSurveyComment(comment, needs.contains("Other"))) {
            case TOO_LONG:
                UiUtils.showFieldError(tilComment, getString(R.string.survey_error_comment_long));
                valid = false;
                break;
            case OTHER_NEEDS_DETAIL:
                UiUtils.showFieldError(tilComment, getString(R.string.survey_error_other));
                valid = false;
                break;
            default:
                break;
        }
        if (!valid) return;

        // 3. Ancienneté : dernière position = "je préfère ne pas répondre" -> null
        String band = (diagnosisIndex >= 0 && diagnosisIndex < AppConstants.DIAGNOSIS_BANDS.length)
                ? AppConstants.DIAGNOSIS_BANDS[diagnosisIndex] : null;

        final List<String> sources = codesCoches(chipsSources);
        final String note = comment.isEmpty() ? null : comment;
        final View send = findViewById(R.id.btnSend);
        send.setEnabled(false);
        Async.exec(this, () -> dao.save(band, satisfaction, needs, sources, note), () -> {
            Toast.makeText(this, R.string.survey_sent, Toast.LENGTH_LONG).show();
            finish();
        }, e -> {
            send.setEnabled(true);
            if (e.is(SurveyDao.CONSENT_REQUIRED)) {
                pasDeConsentement();
                return true;
            }
            if (e.is("already_answered")) {
                findViewById(R.id.form).setVisibility(View.GONE);
                send.setVisibility(View.GONE);
                afficherEtat(java.time.LocalDate.now().toString());
                return true;
            }
            return false;
        });
    }
}
