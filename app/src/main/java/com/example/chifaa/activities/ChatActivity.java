package com.example.chifaa.activities;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.chifaa.R;
import com.example.chifaa.utils.ChifaaActivity;
import com.example.chifaa.utils.BottomNav;
import com.example.chifaa.utils.HelpSheet;
import com.example.chifaa.adapters.ChatAdapter;
import com.example.chifaa.database.ChatDao;
import com.example.chifaa.network.Async;
import com.example.chifaa.utils.DateUtils;
import com.example.chifaa.models.ChatMessage;
import com.example.chifaa.utils.AppConstants;
import com.example.chifaa.utils.LabelUtils;
import com.example.chifaa.utils.LocalizedText;
import com.example.chifaa.utils.SessionManager;
import com.example.chifaa.utils.UiUtils;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.List;

/**
 * Compagnon conversationnel (module M5, version de base).
 * Chaque question est envoyée à l'API : le serveur l'enregistre (messages) avec la date,
 * la langue détectée et le sujet, l'analyse (liste de détresse, posologie, diagnostic,
 * recherche dans les fiches validées) et crée l'événement de sécurité en cas de détresse.
 * L'appli rédige la réponse dans la langue de la question puis l'enregistre aussi.
 */
public class ChatActivity extends ChifaaActivity implements ChatAdapter.Listener {

    /** Conversation existante à rouvrir (depuis l'historique). */
    public static final String EXTRA_SESSION_ID = "session_id";

    static final int MIN_LENGTH = 2;
    static final int MAX_LENGTH = 500;
    private static final long REPLY_DELAY_MS = 700; // petit délai : la réponse ne "claque" pas

    private ChatDao chatDao;
    private String sessionId; // créée au premier message (pas de conversation vide)
    private boolean busy;     // une question à la fois

    private final List<ChatMessage> messages = new ArrayList<>();
    private ChatAdapter adapter;
    private RecyclerView rv;
    private TextInputLayout tilMessage;
    private TextInputEditText etMessage;
    private FloatingActionButton fabSend;
    private View suggestions, tvTyping;
    private final Handler handler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_chat);
        BottomNav.setup(this, R.id.nav_companion);   // barre du bas

        chatDao = new ChatDao(this);
        if (!new SessionManager(this).isLoggedIn()) {
            finish();
            return;
        }

        rv = findViewById(R.id.rvMessages);
        tilMessage = findViewById(R.id.tilMessage);
        etMessage = findViewById(R.id.etMessage);
        fabSend = findViewById(R.id.fabSend);
        suggestions = findViewById(R.id.suggestions);
        tvTyping = findViewById(R.id.tvTyping);

        LinearLayoutManager lm = new LinearLayoutManager(this);
        lm.setStackFromEnd(true); // les derniers messages restent en bas
        rv.setLayoutManager(lm);
        adapter = new ChatAdapter(messages, this);
        rv.setAdapter(adapter);

        UiUtils.clearErrorOnInput(tilMessage);
        etMessage.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    envoyer(v);
                    return true;
                }
                return false;
            }
        });

        // Conversation existante (historique) ou nouvelle conversation
        final String existing = getIntent().getStringExtra(EXTRA_SESSION_ID);
        if (existing != null) {
            // Le serveur ne renvoie que les conversations de l'utilisatrice connectée (sinon 404)
            suggestions.setVisibility(View.GONE);
            Async.run(this, () -> chatDao.getMessages(existing), list -> {
                sessionId = existing;
                messages.addAll(list);
                adapter.notifyDataSetChanged();
                defilerEnBas();
            }, e -> {
                if (e.status != 404) return false;
                nouvelleConversation();
                return true;
            });
        } else {
            nouvelleConversation();
        }
    }

    private void nouvelleConversation() {
        messages.add(messageAccueil());
        creerSuggestions();
        suggestions.setVisibility(View.VISIBLE);
        adapter.notifyDataSetChanged();
        defilerEnBas();
    }

    /** Message d'accueil affiché, mais pas enregistré en base. */
    private ChatMessage messageAccueil() {
        ChatMessage m = new ChatMessage();
        m.role = ChatMessage.ROLE_AI;
        m.text = getString(R.string.chat_welcome);
        return m;
    }

    private void creerSuggestions() {
        ChipGroup group = findViewById(R.id.chipsSuggestions);
        int[] texts = {R.string.chat_suggestion_1, R.string.chat_suggestion_2,
                R.string.chat_suggestion_3, R.string.chat_suggestion_4};
        for (int res : texts) {
            Chip chip = (Chip) getLayoutInflater().inflate(R.layout.item_filter_chip, group, false);
            chip.setText(res);
            chip.setCheckable(false);
            final String question = getString(res);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (!busy) traiterQuestion(question);
                }
            });
            group.addView(chip);
        }
    }

    // ================================================================== Envoi

    /** Bouton "Envoyer" (ou touche Envoyer du clavier). */
    public void envoyer(View v) {
        if (busy) return;
        String text = etMessage.getText() == null ? "" : etMessage.getText().toString().trim();

        // Contrôle de saisie
        if (text.isEmpty()) {
            UiUtils.showFieldError(tilMessage, getString(R.string.chat_error_empty));
            return;
        }
        if (text.length() < MIN_LENGTH) {
            UiUtils.showFieldError(tilMessage, getString(R.string.chat_error_short));
            return;
        }
        if (text.length() > MAX_LENGTH) {
            UiUtils.showFieldError(tilMessage, getString(R.string.chat_error_long));
            return;
        }
        etMessage.setText("");
        traiterQuestion(text);
    }

    private void traiterQuestion(final String question) {
        suggestions.setVisibility(View.GONE);
        busy = true;
        fabSend.setEnabled(false);
        tvTyping.setVisibility(View.VISIBLE);
        final long start = System.currentTimeMillis();

        // 1. Le serveur enregistre la question, l'analyse et crée l'alerte de sécurité si besoin
        Async.run(this, () -> {
            if (sessionId == null) sessionId = chatDao.createSession();
            return chatDao.ask(sessionId, question);
        }, result -> {
            // 2. Message de l'utilisatrice (langue détectée + indicateur de détresse)
            ajouter(result.question);
            final ChatDao.Analysis a = result.analysis;
            final ChatMessage reply = construireReponse(a);

            // 3. Réponse du compagnon après un court délai (la carte détresse s'affiche sans délai)
            tvTyping.setVisibility(a.isDistress() ? View.GONE : View.VISIBLE);
            handler.postDelayed(() -> {
                ajouter(reply);
                tvTyping.setVisibility(View.GONE);
                busy = false;
                fabSend.setEnabled(true);
                final int latency = (int) Math.min(Integer.MAX_VALUE, System.currentTimeMillis() - start);
                // 4. La réponse est enregistrée (temps de réponse, version de la base de fiches)
                Async.run(this, () -> chatDao.addReply(reply, latency), id -> {
                    int pos = messages.indexOf(reply);
                    if (pos >= 0) adapter.notifyItemChanged(pos);   // la note devient possible
                }, e -> true);   // non enregistrée : la réponse reste affichée
            }, a.isDistress() ? 0 : REPLY_DELAY_MS);
        }, e -> {
            tvTyping.setVisibility(View.GONE);
            busy = false;
            fabSend.setEnabled(true);
            etMessage.setText(question);   // rien n'est perdu : elle peut renvoyer
            return false;
        });
    }

    /**
     * Transforme le résultat de l'analyse en message du compagnon,
     * rédigé dans la langue de la question (français, arabe standard ou darija).
     */
    private ChatMessage construireReponse(ChatDao.Analysis r) {
        String language = r.replyLanguage == null ? AppConstants.LANGUAGES[0] : r.replyLanguage;
        Context lc = LocalizedText.forLanguage(this, language); // textes dans la bonne langue
        ChatMessage m = new ChatMessage();
        m.sessionId = sessionId;
        m.role = ChatMessage.ROLE_AI;
        m.timestamp = DateUtils.nowUtc();
        m.language = language;

        switch (r.kind == null ? "" : r.kind) {
            case "DISTRESS":
                m.topicTag = ChatMessage.TAG_DISTRESS;
                m.distress = true;
                m.text = lc.getString(R.string.chat_distress_title) + "\n" + lc.getString(R.string.chat_distress_text);
                break;
            case "DOSAGE":
                m.topicTag = ChatMessage.TAG_MEDICAL_LIMIT;
                m.text = lc.getString(R.string.chat_dosage);
                break;
            case "DIAGNOSIS":
                m.topicTag = ChatMessage.TAG_MEDICAL_LIMIT;
                m.text = lc.getString(R.string.chat_diagnosis);
                break;
            case "ANSWER":
                m.topicTag = r.topic;
                m.contentId = r.contentId;
                m.contentTitle = r.contentTitle;
                String text = lc.getString(R.string.chat_answer_intro_fmt, r.contentTitle, r.excerpt);
                // La fiche n'existe pas dans la langue de la question : on le signale
                if (r.contentLanguage != null && !language.equals(r.contentLanguage)) {
                    text += "\n\n" + lc.getString(R.string.chat_answer_other_language_fmt,
                            LabelUtils.label(lc, R.array.content_languages,
                                    AppConstants.CONTENT_LANGUAGES, r.contentLanguage));
                }
                m.text = text + "\n\n" + lc.getString(R.string.chat_answer_outro);
                break;
            default: // NO_MATCH : le compagnon le dit et propose l'annuaire
                m.topicTag = ChatMessage.TAG_NO_MATCH;
                m.text = lc.getString(R.string.chat_no_match);
                break;
        }
        return m;
    }

    private void ajouter(ChatMessage m) {
        messages.add(m);
        adapter.notifyItemInserted(messages.size() - 1);
        defilerEnBas();
    }

    private void defilerEnBas() {
        if (!messages.isEmpty()) rv.scrollToPosition(messages.size() - 1);
    }

    // ============================================================ ChatAdapter

    @Override
    public void onOpenCard(String contentId) {
        Intent intent = new Intent(this, ArticleActivity.class);
        intent.putExtra(ArticleActivity.EXTRA_CONTENT_ID, contentId);
        startActivity(intent);
    }

    @Override
    public void onOpenDirectory(String serviceType) {
        Intent intent = new Intent(this, DirectoryActivity.class);
        if (serviceType != null) intent.putExtra(DirectoryActivity.EXTRA_SERVICE_TYPE, serviceType);
        startActivity(intent);
    }

    @Override
    public void onRate(final ChatMessage message, final int rating) {
        if (message.messageId == null) return;   // réponse pas encore enregistrée
        Async.exec(this, () -> chatDao.setFeedback(message.messageId, rating), () -> {
            message.feedback = rating;
            adapter.notifyItemChanged(messages.indexOf(message));
        });
    }

    // ============================================================= Navigation

    public void retour(View v) {
        finish();
    }

    public void ouvrirHistorique(View v) {
        startActivity(new Intent(this, ChatHistoryActivity.class));
        finish();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (sessionId != null) {
            final String id = sessionId;
            final ChatDao dao = chatDao;
            Async.background(() -> dao.endSession(id)); // date de fin de la conversation
        }
        super.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();
        BottomNav.select(this, R.id.nav_companion);
    }

    /** android:onClick de la pastille « Aide » de l'en-tête. */
    public void ouvrirAide(View v) {
        HelpSheet.show(this);
    }
}
