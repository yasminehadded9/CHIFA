package com.example.chifaa.models;

/** Une note du journal de bien-être (table journal_entries, texte chiffré en base). */
public class JournalEntry {
    public String entryId;
    public String date;    // "YYYY-MM-DD" (local)
    public Integer mood;   // 1–5 ou null
    public String text;    // déchiffré pour l'affichage uniquement
}
