package com.example.chifaa.backoffice;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.chifaa.R;
import com.example.chifaa.network.Async;
import com.example.chifaa.adapters.AccessLogAdapter;
import com.example.chifaa.database.AccessLogDao;
import com.example.chifaa.models.AccessLogEntry;
import com.example.chifaa.utils.AppConstants;
import com.example.chifaa.utils.UiUtils;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.textfield.TextInputEditText;

import java.util.List;

/**
 * B6 — Journal d'accès, en lecture seule : qui (code), quoi (table + référence pseudonyme),
 * quand (UTC, affiché à l'heure locale), pourquoi (motif). Filtre par action + recherche.
 * Consulter le journal est lui-même inscrit dans le journal (motif « Audit »).
 */
public class AccessLogActivity extends StaffBaseActivity {

    private AccessLogDao dao;
    private ChipGroup chips;
    private TextInputEditText etSearch;
    private RecyclerView rv;
    private TextView tvCount, tvEmpty;

    @Override
    protected boolean isAllowed(String role) {
        return StaffRoles.canSeeAccessLog(role);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_bo_list);
        UiUtils.setupHeader(this, 0, R.string.bo_log_title, R.string.bo_log_subtitle);
        dao = new AccessLogDao(this);
        chips = findViewById(R.id.chips);
        rv = findViewById(R.id.rvList);
        tvCount = findViewById(R.id.tvCount);
        tvEmpty = findViewById(R.id.tvEmpty);
        tvEmpty.setText(R.string.bo_log_empty);
        etSearch = findViewById(R.id.etSearch);
        etSearch.setHint(R.string.bo_log_search_hint);
        findViewById(R.id.tilSearch).setVisibility(View.VISIBLE);
        rv.setLayoutManager(new LinearLayoutManager(this));

        Chip all = puce(getString(R.string.bo_filter_all), null);
        String[] labels = getResources().getStringArray(R.array.log_actions);
        for (int i = 0; i < AppConstants.LOG_ACTIONS.length; i++) puce(labels[i], AppConstants.LOG_ACTIONS[i]);
        chips.check(all.getId());
        chips.setOnCheckedStateChangeListener((g, ids) -> rafraichir());
        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { rafraichirBientot(); }
            @Override public void afterTextChanged(Editable s) { }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!staffSession.isValid()) return;
        rafraichir();   // la consultation du journal est elle-même tracée par le serveur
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
        String action = checked == null ? null : (String) checked.getTag();
        String keyword = etSearch.getText() == null ? null : etSearch.getText().toString();
        Async.run(this, () -> dao.list(action, keyword), this::afficher);
    }

    private void afficher(List<AccessLogEntry> entries) {
        tvCount.setText(getString(R.string.bo_log_count_fmt, entries.size(), AccessLogDao.LIST_LIMIT));
        tvEmpty.setVisibility(entries.isEmpty() ? View.VISIBLE : View.GONE);
        rv.setAdapter(new AccessLogAdapter(entries));
    }

    /** Recherche : une seule requête à l'API quand la saisie s'arrête (0,4 s). */
    private final Runnable refresh = this::rafraichir;

    private void rafraichirBientot() {
        rv.removeCallbacks(refresh);
        rv.postDelayed(refresh, 400);
    }
}
