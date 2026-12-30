package com.example.chifaa.backoffice;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.AutoCompleteTextView;
import android.widget.TextView;
import android.widget.Toast;

import com.example.chifaa.R;
import com.example.chifaa.network.Async;
import com.example.chifaa.database.KbAdminDao;
import com.example.chifaa.models.KbItem;
import com.example.chifaa.utils.AppConstants;
import com.example.chifaa.utils.UiUtils;
import com.example.chifaa.utils.ValidationUtils;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

/**
 * B2 — Rédaction d'un BROUILLON (équipe contenu, administrateur).
 *  - sans EXTRA_ID : nouvelle fiche (KB-00xx, v1.0) ;
 *  - avec EXTRA_ID : modification d'un brouillon existant.
 * Une fiche approuvée ne se modifie jamais ici : on crée d'abord une nouvelle version.
 *
 * Contrôles : titre 5–200, texte 50–5000, sujet / langue / type de source obligatoires,
 * référence de source obligatoire (5 caractères min). Niveau de preuve et contexte facultatifs
 * au brouillon (le niveau de preuve devient obligatoire à l'approbation).
 */
public class KbEditActivity extends StaffBaseActivity {

    public static final String EXTRA_ID = "content_id";

    private static final int TITLE_MIN = 5, TITLE_MAX = 200, TEXT_MIN = 50, TEXT_MAX = 5000, SOURCE_MIN = 5, SOURCE_MAX = 300;

    private KbAdminDao dao;
    private String contentId;   // null = nouvelle fiche

    private TextInputLayout tilTitle, tilTopic, tilLanguage, tilText, tilSourceType, tilSourceRef;
    private TextInputEditText etTitle, etText, etSourceRef;
    private AutoCompleteTextView acTopic, acLanguage, acSourceType, acEvidence, acApplicability;

    @Override
    protected boolean isAllowed(String role) {
        return StaffRoles.canEditContent(role);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_kb_edit);
        dao = new KbAdminDao(this);

        tilTitle = findViewById(R.id.tilTitle);
        tilTopic = findViewById(R.id.tilTopic);
        tilLanguage = findViewById(R.id.tilLanguage);
        tilText = findViewById(R.id.tilText);
        tilSourceType = findViewById(R.id.tilSourceType);
        tilSourceRef = findViewById(R.id.tilSourceRef);
        etTitle = findViewById(R.id.etTitle);
        etText = findViewById(R.id.etText);
        etSourceRef = findViewById(R.id.etSourceRef);
        acTopic = findViewById(R.id.acTopic);
        acLanguage = findViewById(R.id.acLanguage);
        acSourceType = findViewById(R.id.acSourceType);
        acEvidence = findViewById(R.id.acEvidence);
        acApplicability = findViewById(R.id.acApplicability);

        UiUtils.clearErrorOnInput(tilTitle);
        UiUtils.clearErrorOnInput(tilText);
        UiUtils.clearErrorOnInput(tilSourceRef);
        acTopic.setOnItemClickListener((p, v, pos, id) -> tilTopic.setError(null));
        acLanguage.setOnItemClickListener((p, v, pos, id) -> tilLanguage.setError(null));
        acSourceType.setOnItemClickListener((p, v, pos, id) -> tilSourceType.setError(null));

        contentId = getIntent().getStringExtra(EXTRA_ID);
        if (contentId == null) {
            UiUtils.setupHeader(this, 0, R.string.bo_kb_edit_title, R.string.bo_kb_new_subtitle);
        } else {
            UiUtils.setupHeader(this, 0, R.string.bo_kb_edit_title, R.string.bo_kb_new_subtitle);
            final boolean restored = savedInstanceState != null;
            Async.run(this, () -> dao.get(contentId), k -> {
                if (!KbAdminDao.DRAFT.equals(k.approvalStatus)) {
                    finish();   // seule une fiche en brouillon est modifiable
                    return;
                }
                ((TextView) findViewById(R.id.tvHeaderSubtitle)).setText(
                        getString(R.string.bo_kb_edit_subtitle_fmt, k.contentId, k.contentVersion));
                if (!restored) remplir(k);
            }, e -> {
                if (e.status != 404) return false;
                finish();
                return true;
            });
        }
    }

    private void remplir(KbItem k) {
        etTitle.setText(k.title);
        etText.setText(k.contentText);
        etSourceRef.setText(k.sourceReference);
        BoUi.select(this, acTopic, R.array.kb_topics, AppConstants.KB_TOPICS, k.topic);
        BoUi.select(this, acLanguage, R.array.content_languages, AppConstants.CONTENT_LANGUAGES, k.language);
        BoUi.select(this, acSourceType, R.array.source_types, AppConstants.SOURCE_TYPES, k.sourceType);
        BoUi.select(this, acEvidence, R.array.evidence_levels, AppConstants.EVIDENCE_LEVELS, k.evidenceLevel);
        BoUi.select(this, acApplicability, R.array.local_applicability, AppConstants.LOCAL_APPLICABILITY, k.localApplicability);
    }

    /** android:onClick du bouton "Enregistrer le brouillon". */
    public void enregistrer(View v) {
        if (!sessionOk()) return;
        UiUtils.hideKeyboard(this);
        TextInputLayout firstError = null;

        String title = texte(etTitle);
        String titleError = texteErreur(ValidationUtils.validateText(title, TITLE_MIN, TITLE_MAX),
                R.string.error_title_empty, R.string.error_title_short, R.string.error_title_long);
        if (titleError != null) { tilTitle.setError(titleError); firstError = tilTitle; }

        String topic = BoUi.selectedCode(this, acTopic, R.array.kb_topics, AppConstants.KB_TOPICS);
        if (topic == null) {
            tilTopic.setError(getString(R.string.error_required_choice));
            if (firstError == null) firstError = tilTopic;
        }
        String language = BoUi.selectedCode(this, acLanguage, R.array.content_languages, AppConstants.CONTENT_LANGUAGES);
        if (language == null) {
            tilLanguage.setError(getString(R.string.error_required_choice));
            if (firstError == null) firstError = tilLanguage;
        }

        String text = texte(etText);
        String textError = texteErreur(ValidationUtils.validateText(text, TEXT_MIN, TEXT_MAX),
                R.string.error_text_empty, R.string.error_text_short, R.string.error_text_long);
        if (textError != null) {
            tilText.setError(textError);
            if (firstError == null) firstError = tilText;
        }

        String sourceType = BoUi.selectedCode(this, acSourceType, R.array.source_types, AppConstants.SOURCE_TYPES);
        if (sourceType == null) {
            tilSourceType.setError(getString(R.string.error_required_choice));
            if (firstError == null) firstError = tilSourceType;
        }
        String sourceRef = texte(etSourceRef);
        if (ValidationUtils.validateText(sourceRef, SOURCE_MIN, SOURCE_MAX) != ValidationUtils.TextResult.OK) {
            tilSourceRef.setError(getString(R.string.error_source_ref));
            if (firstError == null) firstError = tilSourceRef;
        }

        if (firstError != null) {
            UiUtils.shake(firstError);
            firstError.requestFocus();
            return;
        }

        KbItem k = new KbItem();
        k.title = title;
        k.topic = topic;
        k.language = language;
        k.contentText = text;
        k.sourceType = sourceType;
        k.sourceReference = sourceRef;
        k.evidenceLevel = BoUi.selectedCode(this, acEvidence, R.array.evidence_levels, AppConstants.EVIDENCE_LEVELS);
        k.localApplicability = BoUi.selectedCode(this, acApplicability, R.array.local_applicability, AppConstants.LOCAL_APPLICABILITY);

        // Le serveur contrôle à nouveau chaque champ et trace la modification
        Async.run(this, () -> {
            if (contentId == null) return dao.createDraft(k);
            dao.updateDraft(contentId, k);
            return contentId;
        }, id -> {
            Toast.makeText(this, R.string.bo_draft_saved, Toast.LENGTH_SHORT).show();
            // Nouvelle fiche -> on ouvre sa page (relecture possible) ; modification -> retour
            if (contentId == null) {
                Intent i = new Intent(this, KbReviewActivity.class);
                i.putExtra(KbReviewActivity.EXTRA_ID, id);
                startActivity(i);
            }
            finish();
        }, e -> {
            if (!e.is("not_a_draft")) return false;
            Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
            finish();   // la fiche n'est plus un brouillon (approuvée entre-temps)
            return true;
        });
    }

    private String texteErreur(ValidationUtils.TextResult r, int empty, int tooShort, int tooLong) {
        switch (r) {
            case EMPTY:     return getString(empty);
            case TOO_SHORT: return getString(tooShort);
            case TOO_LONG:  return getString(tooLong);
            default:        return null;
        }
    }

    private static String texte(TextInputEditText et) {
        return et.getText() == null ? "" : et.getText().toString().trim();
    }
}
