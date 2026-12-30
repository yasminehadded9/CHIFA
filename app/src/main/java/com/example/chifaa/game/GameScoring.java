package com.example.chifaa.game;

/** Calcul des scores du jeu (Java pur, testé par GameTest). */
public final class GameScoring {

    private GameScoring() { }

    /** Score de 0 à 100 : 3 bonnes réponses sur 5 -> 60. */
    public static int score(int correct, int total) {
        if (total <= 0) return 0;
        int c = Math.max(0, Math.min(correct, total));
        return Math.round(c * 100f / total);
    }

    /** Progression entre le quiz avant et le quiz après (en points, peut être négative). */
    public static int progression(int preScore, int postScore) {
        return postScore - preScore;
    }
}
