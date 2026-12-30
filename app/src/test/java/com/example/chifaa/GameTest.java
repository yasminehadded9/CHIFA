package com.example.chifaa;

import static org.junit.Assert.assertEquals;

import com.example.chifaa.game.GameContent;
import com.example.chifaa.game.GameScoring;

import org.junit.Test;

/** Tests du jeu éducatif : scores et cohérence du contenu FR/AR. */
public class GameTest {

    @Test
    public void scoreDe0a100() {
        assertEquals(0, GameScoring.score(0, 5));
        assertEquals(60, GameScoring.score(3, 5));
        assertEquals(100, GameScoring.score(5, 5));
        assertEquals(100, GameScoring.score(7, 5)); // borné
        assertEquals(0, GameScoring.score(1, 0));   // pas de division par zéro
    }

    @Test
    public void progression() {
        assertEquals(40, GameScoring.progression(40, 80));
        assertEquals(-20, GameScoring.progression(60, 40));
    }

    /** Chaque question a autant de choix en français et en arabe, et une bonne réponse valide. */
    @Test
    public void contenuCoherent() {
        for (GameContent.Module m : GameContent.MODULES) {
            assertEquals(m.id + " leçon", m.lessonFr.length, m.lessonAr.length);
            assertEquals(m.id + " : 5 questions", 5, m.questions.length);
            for (GameContent.Question q : m.questions) {
                assertEquals(m.id + " choix FR/AR", q.optionsFr.length, q.optionsAr.length);
                assertEquals(m.id + " bonne réponse valide", true, q.correct >= 0 && q.correct < q.optionsFr.length);
                assertEquals(m.id + " explication", true, !q.explanationFr.isEmpty() && !q.explanationAr.isEmpty());
            }
        }
        assertEquals(true, GameContent.byId("GM-02") != null);
        assertEquals(null, GameContent.byId("GM-99"));
    }
}
