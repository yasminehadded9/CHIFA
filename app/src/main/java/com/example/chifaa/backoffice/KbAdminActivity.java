package com.example.chifaa.backoffice;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.chifaa.R;
import com.example.chifaa.network.Async;
import com.example.chifaa.adapters.KbAdminAdapter;
import com.example.chifaa.database.KbAdminDao;
import com.example.chifaa.models.KbItem;
import com.example.chifaa.utils.AppConstants;
import com.example.chifaa.utils.UiUtils;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.textfield.TextInputEditText;

import java.util.List;

/**
 * B2 — Toutes les fiches, quel que soit leur statut (les utilisatrices, elles,
 * ne voient que les fiches approuvées et non expirées).
 * Filtre par statut + recherche par titre ou identifiant.
 */
public class KbAdminActivity extends StaffBaseActivity {

    private KbAdminDao dao;
    private ChipGroup chipsStatus;
    private TextInputEditText etSearch;
    private RecyclerView rv;
    private TextView tvCount;

    @Override
    protected boolean isAllowed(String role) {
        return StaffRoles.canSeeContent(role);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_kb_admin);
        UiUtils.setupHeader(this, 0, R.string.bo_kb_title, R.string.bo_kb_subtitle);
        // Titre adapté au rôle (rédaction / validation)
        StaffSession current = new StaffSession(this);
        if (current.isValid()) {
            ((android.widget.TextView) findViewById(R.id.tvHeaderTitle)).setText(StaffRoles.contentTitle(current.getRole()));
        }
        dao = new KbAdminDao(this);

        chipsStatus = findViewById(R.id.chipsStatus);
        etSearch = findViewById(R.id.etSearch);
        tvCount = findViewById(R.id.tvCount);
        rv = findViewById(R.id.rvItems);
        rv.setLayoutManager(new LinearLayoutManager(this));

        // Puces : Toutes, Brouillon, Approuvée, Retirée
        Chip all = creerPuce(getString(R.string.bo_filter_all), null);
        String[] labels = getResources().getStringArray(R.array.approval_statuses);
        for (int i = 0; i < AppConstants.APPROVAL_STATUSES.length; i++) {
            creerPuce(labels[i], AppConstants.APPROVAL_STATUSES[i]);
        }
        chipsStatus.check(all.getId());
        chipsStatus.setOnCheckedStateChangeListener((group, ids) -> rafraichir());

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { rafraichirBientot(); }
            @Override public void afterTextChanged(Editable s) { }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Le bouton "Nouvelle fiche" n'apparaît que pour les rôles qui rédigent
        findViewById(R.id.btnNew).setVisibility(
                staffSession.isValid() && StaffRoles.canEditContent(role()) ? View.VISIBLE : View.GONE);
        rafraichir();
    }

    private Chip creerPuce(String text, String code) {
        Chip chip = (Chip) getLayoutInflater().inflate(R.layout.item_filter_chip, chipsStatus, false);
        chip.setId(View.generateViewId());
        chip.setText(text);
        chip.setTag(code);
        chip.setCheckedIconVisible(false);
        chipsStatus.addView(chip);
        return chip;
    }

    private void rafraichir() {
        Chip checked = chipsStatus.findViewById(chipsStatus.getCheckedChipId());
        String status = checked == null ? null : (String) checked.getTag();
        String keyword = etSearch.getText() == null ? null : etSearch.getText().toString();
        Async.run(this, () -> dao.list(status, keyword), this::afficher);
    }

    private void afficher(List<KbItem> items) {
        tvCount.setText(getString(R.string.bo_kb_count_fmt, items.size()));
        rv.setAdapter(new KbAdminAdapter(items, item -> {
            if (!sessionOk()) return;
            Intent i = new Intent(this, KbReviewActivity.class);
            i.putExtra(KbReviewActivity.EXTRA_ID, item.contentId);
            startActivity(i);
        }));
    }

    /** android:onClick du bouton "Nouvelle fiche". */
    public void nouvelleFiche(View v) {
        if (!sessionOk()) return;
        startActivity(new Intent(this, KbEditActivity.class));
    }

    /** Recherche : une seule requête à l'API quand la saisie s'arrête (0,4 s). */
    private final Runnable refresh = this::rafraichir;

    private void rafraichirBientot() {
        rv.removeCallbacks(refresh);
        rv.postDelayed(refresh, 400);
    }
}
