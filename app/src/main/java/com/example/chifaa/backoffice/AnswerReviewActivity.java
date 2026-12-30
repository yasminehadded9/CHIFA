package com.example.chifaa.backoffice;

import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import androidx.core.content.ContextCompat;

import com.example.chifaa.R;
import com.example.chifaa.utils.AppConstants;
import com.example.chifaa.network.Async;
import com.example.chifaa.database.BackofficeDataDao;
import com.example.chifaa.database.DbSchema;
import com.example.chifaa.utils.LabelUtils;
import com.example.chifaa.utils.UiUtils;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.textfield.TextInputEditText;

import java.util.List;
import java.util.Map;

/**
 * Relecteur clinique — ÉVALUATION DES RÉPONSES du compagnon (section 2 du cahier des charges).
 * On voit la question et la réponse, JAMAIS l'identité ni le pseudonyme de l'utilisatrice.
 * Verdict : adaptée / à améliorer / inadaptée, + commentaire facultatif (300 caractères).
 * L'ouverture de l'écran est inscrite dans le journal d'accès (Lecture, motif Analyse).
 */
public class AnswerReviewActivity extends StaffBaseActivity {

    private BackofficeDataDao dao;
    private ChipGroup chips;
    private LinearLayout container;
    private int chipTodo, chipDone;

    @Override
    protected boolean isAllowed(String role) {
        return StaffRoles.canReviewAnswers(role);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_bo_scroll);
        UiUtils.setupHeader(this, 0, R.string.review_title, R.string.review_subtitle);
        dao = new BackofficeDataDao(this);
        container = findViewById(R.id.container);
        chips = findViewById(R.id.chips);
        findViewById(R.id.chipsScroll).setVisibility(View.VISIBLE);
        chipTodo = puce(getString(R.string.review_filter_todo));
        chipDone = puce(getString(R.string.review_filter_done));
        chips.check(chipTodo);
        chips.setOnCheckedStateChangeListener((g, ids) -> rafraichir());
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!staffSession.isValid()) return;
        rafraichir();   // lecture des réponses tracée par le serveur (Read, Analysis)
    }

    private int puce(String text) {
        Chip chip = (Chip) getLayoutInflater().inflate(R.layout.item_filter_chip, chips, false);
        chip.setId(View.generateViewId());
        chip.setText(text);
        chip.setCheckedIconVisible(false);
        chips.addView(chip);
        return chip.getId();
    }

    private void rafraichir() {
        final boolean done = chips.getCheckedChipId() == chipDone;
        Async.run(this, () -> dao.answers(done), r -> afficher(r, done));
    }

    private void afficher(BackofficeDataDao.Answers r, boolean done) {
        container.removeAllViews();
        Map<String, Integer> counts = r.verdictCounts;
        TextView summary = new TextView(this);
        summary.setText(getString(R.string.review_summary_fmt,
                counts.get(DbSchema.ANSWER_VERDICTS[0]), counts.get(DbSchema.ANSWER_VERDICTS[1]),
                counts.get(DbSchema.ANSWER_VERDICTS[2])));
        summary.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        summary.setPadding(0, 0, 0, 24);
        container.addView(summary);

        List<BackofficeDataDao.Answer> answers = r.list;
        if (answers.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(done ? R.string.review_empty_done : R.string.review_empty_todo);
            container.addView(empty);
            return;
        }
        for (BackofficeDataDao.Answer a : answers) container.addView(carte(a));
    }

    private View carte(final BackofficeDataDao.Answer a) {
        View card = getLayoutInflater().inflate(R.layout.item_answer_review, container, false);
        StringBuilder meta = new StringBuilder(LabelUtils.mediumDateTimeUtc(a.at));
        if (a.language != null) {
            meta.append(" · ").append(LabelUtils.label(this, R.array.languages, AppConstants.LANGUAGES, a.language));
        }
        if (a.contentId != null) meta.append(" · ").append(a.contentId);
        if (a.userFeedback != null) meta.append(" · ").append(getString(R.string.review_user_note_fmt, a.userFeedback));
        ((TextView) card.findViewById(R.id.tvMeta)).setText(meta);
        ((TextView) card.findViewById(R.id.tvQuestion)).setText(
                a.question == null ? getString(R.string.review_no_question) : a.question);
        ((TextView) card.findViewById(R.id.tvAnswer)).setText(a.answer);

        if (a.verdict != null) {
            TextView v = card.findViewById(R.id.tvVerdict);
            v.setVisibility(View.VISIBLE);
            v.setText(verdictLabel(a.verdict));
            int color = DbSchema.ANSWER_VERDICTS[0].equals(a.verdict) ? R.color.state_success
                    : DbSchema.ANSWER_VERDICTS[1].equals(a.verdict) ? R.color.brand_amber : R.color.state_error;
            v.setTextColor(ContextCompat.getColor(this, color));
            if (a.comment != null) {
                TextView c = card.findViewById(R.id.tvComment);
                c.setVisibility(View.VISIBLE);
                c.setText(a.reviewer + " : " + a.comment);
            }
        }
        card.setOnClickListener(x -> evaluer(a));
        return card;
    }

    private int verdictLabel(String verdict) {
        if (DbSchema.ANSWER_VERDICTS[0].equals(verdict)) return R.string.verdict_appropriate;
        if (DbSchema.ANSWER_VERDICTS[1].equals(verdict)) return R.string.verdict_improve;
        return R.string.verdict_inappropriate;
    }

    private void evaluer(final BackofficeDataDao.Answer a) {
        if (!sessionOk()) return;
        final View form = getLayoutInflater().inflate(R.layout.dialog_answer_review, null);
        final RadioGroup rg = form.findViewById(R.id.rgVerdict);
        final TextInputEditText et = form.findViewById(R.id.etComment);
        if (a.verdict != null) {
            int[] ids = {R.id.rbAppropriate, R.id.rbImprove, R.id.rbInappropriate};
            for (int i = 0; i < 3; i++) if (DbSchema.ANSWER_VERDICTS[i].equals(a.verdict)) rg.check(ids[i]);
            if (a.comment != null) et.setText(a.comment);
        }
        final AlertDialog d = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.review_dialog_title)
                .setView(form)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.profile_save, null)
                .create();
        d.setOnShowListener(x -> d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b -> {
            int checked = rg.getCheckedRadioButtonId();
            String verdict = checked == R.id.rbAppropriate ? DbSchema.ANSWER_VERDICTS[0]
                    : checked == R.id.rbImprove ? DbSchema.ANSWER_VERDICTS[1]
                    : checked == R.id.rbInappropriate ? DbSchema.ANSWER_VERDICTS[2] : null;
            String comment = et.getText() == null ? "" : et.getText().toString().trim();
            if (verdict == null) {
                form.findViewById(R.id.tvVerdictError).setVisibility(View.VISIBLE);
                return;
            }
            if (comment.length() > 300) {
                ((com.google.android.material.textfield.TextInputLayout) form.findViewById(R.id.tilComment))
                        .setError(getString(R.string.error_review_comment_long));
                return;
            }
            // « À améliorer » ou « inadaptée » : le commentaire est obligatoire (il dit quoi corriger)
            if (!DbSchema.ANSWER_VERDICTS[0].equals(verdict) && comment.isEmpty()) {
                ((com.google.android.material.textfield.TextInputLayout) form.findViewById(R.id.tilComment))
                        .setError(getString(R.string.error_review_comment_required));
                return;
            }
            if (!sessionOk()) return;
            Async.exec(this, () -> dao.review(a.messageId, verdict, comment), () -> {
                d.dismiss();
                rafraichir();
            });
        }));
        d.show();
    }
}
