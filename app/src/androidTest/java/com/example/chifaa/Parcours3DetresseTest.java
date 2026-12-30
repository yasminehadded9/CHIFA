package com.example.chifaa;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.withEffectiveVisibility;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static com.example.chifaa.TestHelpers.forceClick;
import static com.example.chifaa.TestHelpers.setText;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import androidx.test.core.app.ActivityScenario;
import androidx.test.espresso.matcher.ViewMatchers;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.example.chifaa.activities.ChatActivity;
import com.example.chifaa.database.ChatDao;
import com.example.chifaa.models.ChatMessage;
import com.example.chifaa.models.ChatSessionSummary;

import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * Parcours 3 — CONVERSATION AVEC DÉTRESSE (cahier des charges, section 6).
 * Un message de la liste de détresse doit :
 *  1. afficher IMMÉDIATEMENT la carte d'aide (bouton vers les services de soutien) ;
 *  2. créer un événement de sécurité « Ouvert » (fait par le SERVEUR à la réception du message,
 *     vérifié aussi dans server/test/features.test.js) ;
 *  3. enregistrer le message avec l'indicateur de détresse.
 * La phrase utilisée est dans la liste de détresse (CompanionKeywords, reprise par le serveur).
 */
@RunWith(AndroidJUnit4.class)
public class Parcours3DetresseTest {

    @Before
    public void connecter() {
        TestHelpers.demoUserWithHealthConsent();
        TestHelpers.attendreLApi();
    }

    @After
    public void liberer() {
        TestHelpers.libererLApi();
    }

    @Test
    public void messageDeDetresse() {
        ChatDao chat = new ChatDao(TestHelpers.context());
        int before = chat.getSessions().size();

        try (ActivityScenario<ChatActivity> s = ActivityScenario.launch(ChatActivity.class)) {
            onView(withId(R.id.etMessage)).perform(setText("Je n'en peux plus, je suis épuisée"));
            onView(withId(R.id.fabSend)).perform(forceClick());

            // Carte d'aide affichée tout de suite
            onView(withId(R.id.btnSupport)).check(matches(withEffectiveVisibility(ViewMatchers.Visibility.VISIBLE)));
        }

        // La conversation est enregistrée sur le serveur et marquée « détresse »
        List<ChatSessionSummary> sessions = chat.getSessions();
        assertEquals("une conversation de plus", before + 1, sessions.size());
        ChatSessionSummary last = sessions.get(0);   // la plus récente d'abord
        assertTrue("conversation marquée détresse", last.hadDistress);
        boolean flagged = false;
        for (ChatMessage m : chat.getMessages(last.sessionId)) {
            if (ChatMessage.ROLE_USER.equals(m.role) && m.distress) flagged = true;
        }
        assertTrue("message de l'utilisatrice marqué détresse", flagged);
    }
}
