package com.example.chifaa.activities;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import com.example.chifaa.R;
import com.example.chifaa.utils.ChifaaActivity;
import com.example.chifaa.database.JournalDao;
import com.example.chifaa.network.Async;
import com.example.chifaa.models.JournalEntry;
import com.example.chifaa.utils.LabelUtils;
import com.example.chifaa.utils.MoodPicker;
import com.example.chifaa.utils.SessionManager;
import com.example.chifaa.utils.UiUtils;
import com.example.chifaa.utils.ValidationUtils;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.time.LocalDate;
import java.util.List;

/**
 * Bien-être : respiration et relaxation guidées, journal personnel.
 * Le journal est chiffré en base et n'est visible que par l'utilisatrice
 * (ni l'équipe, ni le tableau de bord n'y ont accès).
 */
public class WellbeingActivity extends ChifaaActivity {

    /** Extra : ouvrir directement la boîte « nouvelle note » (fin d'un exercice). */
    public static final String EXTRA_WRITE = "write";

    private JournalDao dao;
    private boolean loggedIn;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_wellbeing);
        UiUtils.setupHeader(this, 0, R.string.wb_title, R.string.wb_subtitle);
        dao = new JournalDao(this);
        loggedIn = new SessionManager(this).isLoggedIn();
        if (!loggedIn) {
            finish();
            return;
        }
        if (savedInstanceState == null && getIntent().getBooleanExtra(EXTRA_WRITE, false)) ecrire(null);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (loggedIn) afficherJournal();
    }

    public void ouvrirRespiration(View v) {
        startActivity(new Intent(this, BreathingActivity.class));
    }

    public void ouvrirRelaxation(View v) {
        startActivity(new Intent(this, RelaxationActivity.class));
    }

    private void afficherJournal() {
        Async.run(this, () -> dao.list(), this::afficherJournal);
    }

    private void afficherJournal(List<JournalEntry> entries) {
        LinearLayout container = findViewById(R.id.journalContainer);
        container.removeAllViews();
        findViewById(R.id.tvJournalEmpty).setVisibility(entries.isEmpty() ? View.VISIBLE : View.GONE);
        findViewById(R.id.tvJournalHint).setVisibility(entries.isEmpty() ? View.GONE : View.VISIBLE);
        String[] moods = getResources().getStringArray(R.array.moods);
        for (final JournalEntry e : entries) {
            View card = getLayoutInflater().inflate(R.layout.item_journal, container, false);
            ((TextView) card.findViewById(R.id.tvDate)).setText(LabelUtils.longDate(e.date));
            ((TextView) card.findViewById(R.id.tvText)).setText(e.text == null ? getString(R.string.wb_journal_unreadable) : e.text);
            ImageView iv = card.findViewById(R.id.ivMood);
            if (e.mood != null && ValidationUtils.isValidMood(e.mood)) {
                iv.setImageResource(MoodPicker.ICONS[e.mood - 1]);
                iv.setImageTintList(ContextCompat.getColorStateList(this, MoodPicker.COLORS[e.mood - 1]));
                iv.setContentDescription(moods[e.mood - 1]);
            } else {
                iv.setImageResource(R.drawable.ic_journal);
                iv.setImageTintList(ContextCompat.getColorStateList(this, R.color.text_secondary));
            }
            card.setOnLongClickListener(v -> {
                new MaterialAlertDialogBuilder(this)
                        .setTitle(R.string.wb_journal_delete_title)
                        .setNegativeButton(R.string.cancel, null)
                        .setPositiveButton(R.string.appointment_delete, (d, w) ->
                                Async.exec(this, () -> dao.delete(e.entryId), this::afficherJournal))
                        .show();
                return true;
            });
            container.addView(card);
        }
    }

    /** android:onClick « Écrire dans mon journal ». Humeur facultative, texte 3 à 1000 caractères. */
    public void ecrire(View v) {
        final View form = getLayoutInflater().inflate(R.layout.dialog_journal, null);
        final MoodPicker picker = new MoodPicker(form.findViewById(R.id.moodRow));
        final TextInputLayout til = form.findViewById(R.id.tilJournal);
        final TextInputEditText et = form.findViewById(R.id.etJournal);
        UiUtils.clearErrorOnInput(til);

        final AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.wb_journal_write)
                .setView(form)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.bo_save, null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b -> {
            String text = et.getText() == null ? "" : et.getText().toString().trim();
            switch (ValidationUtils.validateText(text, ValidationUtils.JOURNAL_MIN, ValidationUtils.JOURNAL_MAX)) {
                case EMPTY:     UiUtils.showFieldError(til, getString(R.string.wb_journal_error_empty)); return;
                case TOO_SHORT: UiUtils.showFieldError(til, getString(R.string.wb_journal_error_short)); return;
                case TOO_LONG:  UiUtils.showFieldError(til, getString(R.string.wb_journal_error_long)); return;
                default: break;
            }
            final int mood = picker.get();
            // Le texte est chiffré par le serveur (AES-256-GCM) et n'est lisible que par elle
            Async.exec(this, () -> dao.add(LocalDate.now().toString(), mood, text), () -> {
                Toast.makeText(this, R.string.wb_journal_saved, Toast.LENGTH_SHORT).show();
                dialog.dismiss();
                afficherJournal();
            });
        }));
        dialog.show();
    }
}
