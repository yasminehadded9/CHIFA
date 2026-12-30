package com.example.chifaa.activities;

import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.core.content.ContextCompat;
import androidx.core.widget.NestedScrollView;

import com.example.chifaa.R;
import com.example.chifaa.utils.ChifaaActivity;
import com.example.chifaa.database.GameDao;
import com.example.chifaa.network.Async;
import com.example.chifaa.game.GameContent;
import com.example.chifaa.game.GameScoring;
import com.example.chifaa.utils.LocaleUtils;
import com.example.chifaa.utils.SessionManager;
import com.example.chifaa.utils.UiUtils;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.radiobutton.MaterialRadioButton;

import java.util.ArrayList;
import java.util.List;

/**
 * Un module du jeu (M8), en 4 phases dans le même écran :
 *   PRE    : quiz avant (sans correction, mesure du niveau de départ) ;
 *   LESSON : 3 points clés à retenir ;
 *   POST   : même quiz, avec correction immédiate et explication de chaque erreur ;
 *   RESULT : scores avant / après (0 à 100), progression, erreurs expliquées.
 * Chaque tentative est enregistrée dans game_attempts.
 */
public class QuizActivity extends ChifaaActivity {

    public static final String EXTRA_MODULE_ID = "module_id";

    private enum Phase { PRE, LESSON, POST, RESULT }

    private GameContent.Module module;
    private boolean ar;
    private GameDao dao;
    private String attemptId;

    private Phase phase = Phase.PRE;
    private int index = 0;
    private int preCorrect = 0, postCorrect = 0;
    private boolean answered = false;               // quiz après : réponse validée, correction affichée
    private final List<int[]> postErrors = new ArrayList<>(); // {question, réponse choisie}

    private TextView tvPhase, tvPhaseHint, tvCounter, tvQuestion, tvChooseError, tvFeedbackTitle, tvFeedbackText;
    private RadioGroup rgOptions;
    private LinearLayout feedbackBox, questionBlock, lessonBlock, resultBlock;
    private MaterialButton btnMain;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_quiz);

        module = GameContent.byId(getIntent().getStringExtra(EXTRA_MODULE_ID));
        if (!new SessionManager(this).isLoggedIn() || module == null) {
            finish();
            return;
        }
        ar = LocaleUtils.ARABIC.equals(LocaleUtils.current());
        UiUtils.setupHeader(this, 0, R.string.game_title, R.string.game_title);
        ((TextView) findViewById(R.id.tvHeaderTitle)).setText(module.title(ar));
        findViewById(R.id.tvHeaderSubtitle).setVisibility(View.GONE);

        tvPhase = findViewById(R.id.tvPhase);
        tvPhaseHint = findViewById(R.id.tvPhaseHint);
        tvCounter = findViewById(R.id.tvCounter);
        tvQuestion = findViewById(R.id.tvQuestion);
        tvChooseError = findViewById(R.id.tvChooseError);
        tvFeedbackTitle = findViewById(R.id.tvFeedbackTitle);
        tvFeedbackText = findViewById(R.id.tvFeedbackText);
        rgOptions = findViewById(R.id.rgOptions);
        feedbackBox = findViewById(R.id.feedbackBox);
        questionBlock = findViewById(R.id.questionBlock);
        lessonBlock = findViewById(R.id.lessonBlock);
        resultBlock = findViewById(R.id.resultBlock);
        btnMain = findViewById(R.id.btnMain);

        rgOptions.setOnCheckedChangeListener((group, id) -> tvChooseError.setVisibility(View.GONE));

        // Quitter en cours de module : confirmation (la tentative reste "Started")
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (phase == Phase.RESULT) {
                    finish();
                    return;
                }
                new MaterialAlertDialogBuilder(QuizActivity.this)
                        .setTitle(R.string.quiz_quit_title)
                        .setMessage(R.string.quiz_quit_message)
                        .setNegativeButton(R.string.quiz_continue, null)
                        .setPositiveButton(R.string.quiz_quit, (d, w) -> finish())
                        .show();
            }
        });

        dao = new GameDao(this);
        // La tentative est créée sur le serveur (statut Started) avant la première question ;
        // un module désactivé par l'équipe contenu est refusé par l'API
        questionBlock.setVisibility(View.INVISIBLE);
        btnMain.setEnabled(false);
        Async.run(this, () -> dao.startAttempt(module.id), id -> {
            attemptId = id;
            questionBlock.setVisibility(View.VISIBLE);
            btnMain.setEnabled(true);
            afficherQuestion();
        }, e -> {
            Async.showError(this, e);
            if (!isFinishing()) finish();
            return true;
        });
    }

    // ================================================================ Affichage

    private void afficherQuestion() {
        boolean pre = phase == Phase.PRE;
        questionBlock.setVisibility(View.VISIBLE);
        lessonBlock.setVisibility(View.GONE);
        resultBlock.setVisibility(View.GONE);
        tvPhase.setText(pre ? R.string.quiz_phase_pre : R.string.quiz_phase_post);
        tvPhaseHint.setVisibility(pre ? View.VISIBLE : View.GONE);
        tvPhaseHint.setText(R.string.quiz_phase_pre_hint);

        GameContent.Question q = module.questions[index];
        tvCounter.setText(getString(R.string.quiz_question_fmt, index + 1, module.questions.length));
        tvQuestion.setText(q.text(ar));

        // Un bouton radio par choix (créés en Java)
        rgOptions.removeAllViews();
        String[] options = q.options(ar);
        for (int i = 0; i < options.length; i++) {
            MaterialRadioButton rb = new MaterialRadioButton(this);
            rb.setId(View.generateViewId());
            rb.setTag(i);
            rb.setText(options[i]);
            rb.setTextSize(16);
            rb.setMinHeight(Math.round(52 * getResources().getDisplayMetrics().density));
            rb.setButtonTintList(ContextCompat.getColorStateList(this, R.color.brand_raspberry));
            rgOptions.addView(rb);
        }

        answered = false;
        feedbackBox.setVisibility(View.GONE);
        tvChooseError.setVisibility(View.GONE);
        btnMain.setText(R.string.quiz_validate);
        ((NestedScrollView) findViewById(R.id.scroll)).scrollTo(0, 0);
    }

    private void afficherLecon() {
        phase = Phase.LESSON;
        questionBlock.setVisibility(View.GONE);
        lessonBlock.setVisibility(View.VISIBLE);
        tvPhase.setText(R.string.quiz_phase_lesson);
        tvPhaseHint.setVisibility(View.GONE);

        lessonBlock.removeAllViews();
        String[] points = module.lesson(ar);
        for (int i = 0; i < points.length; i++) {
            TextView tv = new TextView(this);
            tv.setText((i + 1) + ". " + points[i]);
            tv.setTextSize(17);
            tv.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
            tv.setLineSpacing(0, 1.2f);
            int pad = Math.round(14 * getResources().getDisplayMetrics().density);
            tv.setPadding(pad, pad, pad, pad);
            tv.setBackgroundResource(R.drawable.bg_info_box);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = pad;
            tv.setLayoutParams(lp);
            lessonBlock.addView(tv);
        }
        btnMain.setText(R.string.quiz_start_post);
    }

    private void afficherResultats() {
        phase = Phase.RESULT;
        int total = module.questions.length;
        int preScore = GameScoring.score(preCorrect, total);
        int postScore = GameScoring.score(postCorrect, total);
        final String id = attemptId;
        Async.exec(this, () -> dao.complete(id, postScore), null);

        questionBlock.setVisibility(View.GONE);
        lessonBlock.setVisibility(View.GONE);
        resultBlock.setVisibility(View.VISIBLE);
        tvPhase.setText(R.string.quiz_result_title);
        tvPhaseHint.setVisibility(View.GONE);

        ((TextView) findViewById(R.id.tvPreScore)).setText(String.valueOf(preScore));
        ((TextView) findViewById(R.id.tvPostScore)).setText(String.valueOf(postScore));

        int delta = GameScoring.progression(preScore, postScore);
        TextView tvProg = findViewById(R.id.tvProgression);
        if (delta > 0) tvProg.setText(getString(R.string.quiz_progress_up_fmt, delta));
        else if (delta == 0) tvProg.setText(R.string.quiz_progress_same);
        else tvProg.setText(getString(R.string.quiz_progress_down_fmt, delta));

        // Explication de chaque erreur du quiz après
        LinearLayout errors = findViewById(R.id.errorsContainer);
        errors.removeAllViews();
        if (postErrors.isEmpty()) {
            errors.addView(texte(getString(R.string.quiz_no_error), R.color.state_success, true));
        }
        for (int[] e : postErrors) {
            GameContent.Question q = module.questions[e[0]];
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            int pad = Math.round(12 * getResources().getDisplayMetrics().density);
            box.setPadding(pad, pad, pad, pad);
            box.setBackgroundResource(R.drawable.bg_pid_box);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = pad;
            box.setLayoutParams(lp);
            box.addView(texte(q.text(ar), R.color.text_primary, true));
            box.addView(texte(getString(R.string.quiz_your_answer_fmt, q.options(ar)[e[1]]), R.color.state_error, false));
            box.addView(texte(getString(R.string.quiz_wrong_fmt, q.options(ar)[q.correct]), R.color.state_success, false));
            box.addView(texte(q.explanation(ar), R.color.text_secondary, false));
            errors.addView(box);
        }
        btnMain.setText(R.string.quiz_back_modules);
        ((NestedScrollView) findViewById(R.id.scroll)).scrollTo(0, 0);
    }

    private TextView texte(String s, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextSize(14);
        tv.setTextColor(ContextCompat.getColor(this, color));
        if (bold) tv.setTypeface(tv.getTypeface(), android.graphics.Typeface.BOLD);
        tv.setPadding(0, 4, 0, 4);
        return tv;
    }

    // ================================================================= Actions

    /** Bouton principal : son rôle dépend de la phase. */
    public void actionPrincipale(View v) {
        switch (phase) {
            case PRE:
                validerPre();
                break;
            case LESSON:
                phase = Phase.POST;
                index = 0;
                afficherQuestion();
                break;
            case POST:
                if (answered) questionSuivantePost();
                else validerPost();
                break;
            default:
                finish();
        }
    }

    /** Réponse choisie (index du choix) ou -1, avec message d'erreur si rien n'est coché. */
    private int reponseChoisie() {
        int checkedId = rgOptions.getCheckedRadioButtonId();
        if (checkedId == -1) {
            tvChooseError.setVisibility(View.VISIBLE);
            UiUtils.shake(rgOptions);
            return -1;
        }
        return (int) rgOptions.findViewById(checkedId).getTag();
    }

    private void validerPre() {
        int choice = reponseChoisie();
        if (choice < 0) return;
        if (choice == module.questions[index].correct) preCorrect++;

        if (index < module.questions.length - 1) {
            index++;
            afficherQuestion();
        } else {
            final String id = attemptId;
            final int pre = GameScoring.score(preCorrect, module.questions.length);
            Async.exec(this, () -> dao.savePreScore(id, pre), null);
            afficherLecon();
        }
    }

    private void validerPost() {
        int choice = reponseChoisie();
        if (choice < 0) return;
        GameContent.Question q = module.questions[index];
        boolean ok = choice == q.correct;
        if (ok) postCorrect++;
        else postErrors.add(new int[]{index, choice});

        // Correction immédiate : on bloque les choix et on explique
        for (int i = 0; i < rgOptions.getChildCount(); i++) rgOptions.getChildAt(i).setEnabled(false);
        feedbackBox.setVisibility(View.VISIBLE);
        feedbackBox.setBackgroundResource(ok ? R.drawable.bg_sms_card : R.drawable.bg_warning_box);
        tvFeedbackTitle.setText(ok ? getString(R.string.quiz_correct)
                : getString(R.string.quiz_wrong_fmt, q.options(ar)[q.correct]));
        tvFeedbackTitle.setTextColor(ContextCompat.getColor(this, ok ? R.color.state_success : R.color.state_warning));
        tvFeedbackText.setText(q.explanation(ar));

        answered = true;
        boolean last = index == module.questions.length - 1;
        btnMain.setText(last ? R.string.quiz_see_results : R.string.quiz_next);
    }

    private void questionSuivantePost() {
        if (index < module.questions.length - 1) {
            index++;
            afficherQuestion();
        } else {
            afficherResultats();
        }
    }
}
