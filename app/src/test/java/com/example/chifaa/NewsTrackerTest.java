package com.example.chifaa;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.example.chifaa.models.DataRequest;
import com.example.chifaa.utils.NewsTracker;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Pastilles « nouveau » côté utilisatrice : logique pure, sans téléphone. */
public class NewsTrackerTest {

    @Test
    public void nouvellesFichesSeulement() {
        Set<String> visible = new HashSet<>(Arrays.asList("KB-0001", "KB-0002", "KB-0009"));
        Set<String> known = new HashSet<>(Arrays.asList("KB-0001", "KB-0002"));
        assertEquals(new HashSet<>(Arrays.asList("KB-0009")), NewsTracker.newIds(visible, known));
        // Une fiche retirée (plus visible) ne compte pas comme nouvelle
        known.remove("KB-0002");
        visible.remove("KB-0002");
        assertEquals(1, NewsTracker.newIds(visible, known).size());
    }

    @Test
    public void seulesLesReponsesDeLEquipeComptent() {
        List<DataRequest> list = new ArrayList<>();
        list.add(req("1", DataRequest.RECTIFICATION, "2026-12-20"));   // traitée par l'équipe
        list.add(req("2", DataRequest.RECTIFICATION, null));           // en cours
        list.add(req("3", DataRequest.ACCESS, "2026-12-20"));          // export en libre-service
        list.add(req("4", DataRequest.CONSENT_WITHDRAWAL, "2026-12-20"));
        Set<String> answered = NewsTracker.answeredRequestIds(list);
        assertEquals(1, answered.size());
        assertTrue(answered.contains("1"));
    }

    @Test
    public void texteDeLaPastille() {
        assertEquals("", NewsTracker.badgeText(0));
        assertEquals("", NewsTracker.badgeText(-2));
        assertEquals("3", NewsTracker.badgeText(3));
        assertEquals("9+", NewsTracker.badgeText(12));
    }

    private static DataRequest req(String id, String type, String closed) {
        DataRequest r = new DataRequest();
        r.requestId = id;
        r.recordType = type;
        r.closedAt = closed;
        return r;
    }
}
