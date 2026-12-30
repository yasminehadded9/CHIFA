package com.example.chifaa.backoffice;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.chifaa.R;
import com.example.chifaa.network.Async;
import com.example.chifaa.adapters.SafetyAdapter;
import com.example.chifaa.database.SafetyDao;
import com.example.chifaa.models.SafetyEvent;
import com.example.chifaa.utils.AppConstants;
import com.example.chifaa.utils.UiUtils;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import java.util.List;

/**
 * B3 — File de sécurité : alertes créées par le compagnon (détresse détectée).
 * Filtres : à traiter (par défaut), mes alertes, chaque statut, toutes.
 * Tri : à traiter d'abord, puis gravité (Critique → Faible), puis la plus ancienne.
 */
public class SafetyQueueActivity extends StaffBaseActivity {

    private static final String FILTER_MINE = "__mine__";

    private SafetyDao dao;
    private ChipGroup chips;
    private RecyclerView rv;
    private TextView tvCount, tvEmpty;

    @Override
    protected boolean isAllowed(String role) {
        return StaffRoles.canHandleSafety(role);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_safety_queue);
        UiUtils.setupHeader(this, 0, R.string.bo_safety_title, R.string.bo_safety_subtitle);
        dao = new SafetyDao(this);
        chips = findViewById(R.id.chipsStatus);
        rv = findViewById(R.id.rvEvents);
        tvCount = findViewById(R.id.tvCount);
        tvEmpty = findViewById(R.id.tvEmpty);
        rv.setLayoutManager(new LinearLayoutManager(this));

        Chip active = puce(getString(R.string.bo_filter_active), SafetyDao.FILTER_ACTIVE);
        puce(getString(R.string.bo_filter_mine), FILTER_MINE);
        String[] labels = getResources().getStringArray(R.array.event_statuses);
        for (int i = 0; i < AppConstants.EVENT_STATUSES.length; i++) {
            puce(labels[i], AppConstants.EVENT_STATUSES[i]);
        }
        puce(getString(R.string.bo_filter_all), null);
        chips.check(active.getId());
        chips.setOnCheckedStateChangeListener((g, ids) -> rafraichir());
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (staffSession.isValid()) rafraichir();
    }

    private Chip puce(String text, String code) {
        Chip chip = (Chip) getLayoutInflater().inflate(R.layout.item_filter_chip, chips, false);
        chip.setId(View.generateViewId());
        chip.setText(text);
        chip.setTag(code);
        chip.setCheckedIconVisible(false);
        chips.addView(chip);
        return chip;
    }

    private void rafraichir() {
        Chip checked = chips.findViewById(chips.getCheckedChipId());
        String filter = checked == null ? SafetyDao.FILTER_ACTIVE : (String) checked.getTag();
        final String me = staffId();
        Async.run(this, () -> FILTER_MINE.equals(filter)
                ? dao.list(SafetyDao.FILTER_ACTIVE, me)
                : dao.list(filter, null), this::afficher);
    }

    private void afficher(List<SafetyEvent> events) {
        tvCount.setText(getString(R.string.bo_safety_count_fmt, events.size()));
        tvEmpty.setVisibility(events.isEmpty() ? View.VISIBLE : View.GONE);
        rv.setAdapter(new SafetyAdapter(events, e -> {
            if (!sessionOk()) return;
            Intent i = new Intent(this, SafetyEventActivity.class);
            i.putExtra(SafetyEventActivity.EXTRA_ID, e.eventId);
            startActivity(i);
        }));
    }
}
