package com.example.chifaa.activities;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;


import com.example.chifaa.R;
import com.example.chifaa.utils.ChifaaActivity;
import com.example.chifaa.database.GameDao;
import com.example.chifaa.network.Async;
import com.example.chifaa.game.GameContent;
import com.example.chifaa.utils.LocaleUtils;
import com.example.chifaa.utils.SessionManager;
import com.example.chifaa.utils.UiUtils;
import com.google.android.material.progressindicator.LinearProgressIndicator;

/** Jeu éducatif (M8) : liste des modules avec le suivi de la progression. */
public class GameActivity extends ChifaaActivity {

    private static final int[] ICONS = {R.drawable.ic_health, R.drawable.ic_favorite, R.drawable.ic_shield};

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_game);
        UiUtils.setupHeader(this, 0, R.string.game_title, R.string.game_subtitle);
    }

    /** Rafraîchi au retour d'un quiz (nouveaux scores). */
    @Override
    protected void onResume() {
        super.onResume();
        if (!new SessionManager(this).isLoggedIn()) {
            finish();
            return;
        }
        final GameDao dao = new GameDao(this);
        Async.run(this, dao::getAllProgress, progress -> afficher(dao, progress));
    }

    private void afficher(GameDao dao, java.util.Map<String, GameDao.Progress> progress) {
        boolean ar = LocaleUtils.ARABIC.equals(LocaleUtils.current());
        LinearLayout container = findViewById(R.id.modulesContainer);
        container.removeAllViews();

        for (int i = 0; i < GameContent.MODULES.length; i++) {
            final GameContent.Module m = GameContent.MODULES[i];
            if (!dao.isActive(m.id)) continue;   // module désactivé par l'équipe contenu
            GameDao.Progress p = progress.containsKey(m.id) ? progress.get(m.id) : new GameDao.Progress();
            View card = getLayoutInflater().inflate(R.layout.item_game_module, container, false);

            ((ImageView) card.findViewById(R.id.ivIcon)).setImageResource(ICONS[i % ICONS.length]);
            ((TextView) card.findViewById(R.id.tvTitle)).setText(m.title(ar));
            ((TextView) card.findViewById(R.id.tvCount)).setText(
                    getString(R.string.game_questions_fmt, m.questions.length));

            LinearProgressIndicator bar = card.findViewById(R.id.progress);
            TextView best = card.findViewById(R.id.tvBest);
            TextView last = card.findViewById(R.id.tvLast);
            Button play = card.findViewById(R.id.btnPlay);

            if (p.bestScore == null) {
                bar.setProgressCompat(0, false);
                best.setText(R.string.game_never_played);
                last.setVisibility(View.GONE);
                play.setText(R.string.game_play);
            } else {
                bar.setProgressCompat(p.bestScore, false);
                best.setText(getString(R.string.game_best_fmt, p.bestScore, p.attempts));
                if (p.lastPreScore != null && p.lastPostScore != null) {
                    last.setText(getString(R.string.game_last_fmt, p.lastPreScore, p.lastPostScore));
                    last.setVisibility(View.VISIBLE);
                }
                play.setText(R.string.game_replay);
            }

            play.setOnClickListener(v -> {
                Intent intent = new Intent(this, QuizActivity.class);
                intent.putExtra(QuizActivity.EXTRA_MODULE_ID, m.id);
                startActivity(intent);
            });
            container.addView(card);
        }
    }
}
