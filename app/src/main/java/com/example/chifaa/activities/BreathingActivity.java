package com.example.chifaa.activities;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;


import com.example.chifaa.R;
import com.example.chifaa.utils.ChifaaActivity;
import com.example.chifaa.utils.UiUtils;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.Locale;

/**
 * Respiration guidée (bien-être) : cycle doux de 12 secondes, soit 5 respirations par minute :
 * inspirer 4 s (le cercle grandit), retenir 2 s, expirer 6 s (le cercle rétrécit).
 * Durée au choix : 1, 3 ou 5 minutes. L'écran reste allumé pendant la séance.
 * Ce n'est pas un soin : l'écran rappelle de s'arrêter en cas de vertige.
 */
public class BreathingActivity extends ChifaaActivity {

    static final int INHALE = 4, HOLD = 2, EXHALE = 6;
    private static final float SMALL = 0.55f, BIG = 1f;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private View circle;
    private TextView tvPhase, tvCount, tvRemaining;
    private MaterialButton btnStart;
    private MaterialButtonToggleGroup toggle;

    private boolean running;
    private int remainingSeconds;
    private int phase;          // 0 inspirer, 1 retenir, 2 expirer
    private int phaseLeft;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            remainingSeconds--;
            phaseLeft--;
            if (remainingSeconds <= 0) {
                terminer();
                return;
            }
            if (phaseLeft <= 0) {
                phase = (phase + 1) % 3;
                demarrerPhase();
            }
            afficher();
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_breathing);
        UiUtils.setupHeader(this, 0, R.string.wb_breathing, R.string.wb_breathing_intro);
        circle = findViewById(R.id.breathCircle);
        tvPhase = findViewById(R.id.tvPhase);
        tvCount = findViewById(R.id.tvCount);
        tvRemaining = findViewById(R.id.tvRemaining);
        btnStart = findViewById(R.id.btnStart);
        toggle = findViewById(R.id.toggleDuration);
        toggle.check(R.id.btnDur3);
        toggle.addOnButtonCheckedListener((g, id, checked) -> { if (checked && !running) reinitialiser(); });
        reinitialiser();
    }

    private int dureeChoisie() {
        int id = toggle.getCheckedButtonId();
        return id == R.id.btnDur1 ? 60 : id == R.id.btnDur5 ? 300 : 180;
    }

    private void reinitialiser() {
        remainingSeconds = dureeChoisie();
        phase = 0;
        phaseLeft = INHALE;
        tvPhase.setText(R.string.wb_ready);
        tvCount.setText("");
        circle.setScaleX(SMALL);
        circle.setScaleY(SMALL);
        afficher();
    }

    /** android:onClick Démarrer / Pause. */
    public void demarrer(View v) {
        if (running) {
            pause();
            return;
        }
        running = true;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        btnStart.setText(R.string.wb_pause);
        setDureeActive(false);
        demarrerPhase();
        afficher();
        handler.postDelayed(tick, 1000);
    }

    private void pause() {
        running = false;
        handler.removeCallbacks(tick);
        circle.animate().cancel();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        btnStart.setText(R.string.wb_resume);
        tvPhase.setText(R.string.wb_paused);
        setDureeActive(true);
    }

    private void setDureeActive(boolean enabled) {
        for (int i = 0; i < toggle.getChildCount(); i++) toggle.getChildAt(i).setEnabled(enabled);
    }

    private void demarrerPhase() {
        if (phase == 0) {
            phaseLeft = INHALE;
            tvPhase.setText(R.string.wb_inhale);
            circle.animate().scaleX(BIG).scaleY(BIG).setDuration(INHALE * 1000L).start();
        } else if (phase == 1) {
            phaseLeft = HOLD;
            tvPhase.setText(R.string.wb_hold);
        } else {
            phaseLeft = EXHALE;
            tvPhase.setText(R.string.wb_exhale);
            circle.animate().scaleX(SMALL).scaleY(SMALL).setDuration(EXHALE * 1000L).start();
        }
    }

    private void afficher() {
        tvCount.setText(running ? String.valueOf(phaseLeft) : "");
        tvRemaining.setText(String.format(Locale.getDefault(), "%d:%02d", remainingSeconds / 60, remainingSeconds % 60));
    }

    private void terminer() {
        running = false;
        handler.removeCallbacks(tick);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        btnStart.setText(R.string.wb_start);
        setDureeActive(true);
        reinitialiser();
        tvPhase.setText(R.string.wb_done);
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.wb_done_title)
                .setMessage(R.string.wb_done_message)
                .setNegativeButton(R.string.wb_close, null)
                .setPositiveButton(R.string.wb_journal_write, (d, w) -> {
                    Intent i = new Intent(this, WellbeingActivity.class);
                    i.putExtra(WellbeingActivity.EXTRA_WRITE, true);
                    startActivity(i);
                    finish();
                })
                .show();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (running) pause();   // on ne compte pas le temps passé hors de l'écran
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(tick);
        super.onDestroy();
    }
}
