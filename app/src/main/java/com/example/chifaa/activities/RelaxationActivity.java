package com.example.chifaa.activities;

import android.os.Bundle;
import android.os.CountDownTimer;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;


import com.example.chifaa.R;
import com.example.chifaa.utils.ChifaaActivity;
import com.example.chifaa.utils.UiUtils;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.util.Locale;

/**
 * Relaxation guidée (bien-être) : 8 étapes de 30 secondes (balayage du corps).
 * L'utilisatrice démarre, met en pause ou passe à l'étape suivante quand elle veut.
 */
public class RelaxationActivity extends ChifaaActivity {

    private static final long STEP_MS = 30_000;

    private String[] steps;
    private int index;
    private long leftMs = STEP_MS;
    private boolean running;
    private CountDownTimer timer;

    private TextView tvStep, tvStepCount, tvTimer;
    private MaterialButton btnPause, btnNext;
    private LinearProgressIndicator progress;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_relaxation);
        UiUtils.setupHeader(this, 0, R.string.wb_relax, R.string.wb_relax_intro);
        steps = getResources().getStringArray(R.array.relax_steps);
        tvStep = findViewById(R.id.tvStep);
        tvStepCount = findViewById(R.id.tvStepCount);
        tvTimer = findViewById(R.id.tvStepTimer);
        btnPause = findViewById(R.id.btnPause);
        btnNext = findViewById(R.id.btnNext);
        progress = findViewById(R.id.progressRelax);
        progress.setMax(steps.length);
        afficher();
    }

    private void afficher() {
        tvStep.setText(steps[index]);
        tvStepCount.setText(getString(R.string.wb_step_fmt, index + 1, steps.length));
        progress.setProgressCompat(index + 1, true);
        long s = (leftMs + 999) / 1000;
        tvTimer.setText(String.format(Locale.getDefault(), "%d:%02d", s / 60, s % 60));
        btnNext.setText(index == steps.length - 1 ? R.string.wb_finish : R.string.wb_next);
    }

    /** android:onClick Démarrer / Pause / Reprendre. */
    public void pause(View v) {
        if (running) {
            arreter();
            btnPause.setText(R.string.wb_resume);
        } else {
            lancer();
            btnPause.setText(R.string.wb_pause);
        }
    }

    /** android:onClick Étape suivante / Terminer. */
    public void suivant(View v) {
        if (index == steps.length - 1) {
            arreter();
            finish();
            return;
        }
        index++;
        leftMs = STEP_MS;
        boolean wasRunning = running;
        arreter();
        afficher();
        if (wasRunning) lancer();
    }

    private void lancer() {
        running = true;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        timer = new CountDownTimer(leftMs, 250) {
            @Override
            public void onTick(long ms) {
                leftMs = ms;
                afficher();
            }

            @Override
            public void onFinish() {
                running = false;
                if (index < steps.length - 1) {
                    index++;
                    leftMs = STEP_MS;
                    afficher();
                    lancer();
                } else {
                    leftMs = 0;
                    afficher();
                    tvStep.setText(R.string.wb_relax_done);
                    btnPause.setText(R.string.wb_start);
                    getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                }
            }
        }.start();
    }

    private void arreter() {
        running = false;
        if (timer != null) timer.cancel();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (running) {
            arreter();
            btnPause.setText(R.string.wb_resume);
        }
    }
}
