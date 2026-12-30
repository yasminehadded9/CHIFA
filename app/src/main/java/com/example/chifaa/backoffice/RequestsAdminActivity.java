package com.example.chifaa.backoffice;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.chifaa.R;
import com.example.chifaa.network.Async;
import com.example.chifaa.adapters.RequestAdminAdapter;
import com.example.chifaa.database.RequestAdminDao;
import com.example.chifaa.models.DataRequest;
import com.example.chifaa.utils.DateUtils;
import com.example.chifaa.utils.UiUtils;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import java.time.LocalDate;
import java.util.List;

/** B5 — Demandes des utilisatrices : à traiter (les plus anciennes d'abord), clôturées, toutes. */
public class RequestsAdminActivity extends StaffBaseActivity {

    private RequestAdminDao dao;
    private ChipGroup chips;
    private RecyclerView rv;
    private TextView tvCount, tvEmpty;

    @Override
    protected boolean isAllowed(String role) {
        return StaffRoles.canHandleRequests(role);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_bo_list);
        UiUtils.setupHeader(this, 0, R.string.bo_req_title, R.string.bo_req_subtitle);
        dao = new RequestAdminDao(this);
        chips = findViewById(R.id.chips);
        rv = findViewById(R.id.rvList);
        tvCount = findViewById(R.id.tvCount);
        tvEmpty = findViewById(R.id.tvEmpty);
        tvEmpty.setText(R.string.bo_req_empty);
        rv.setLayoutManager(new LinearLayoutManager(this));

        Chip open = puce(getString(R.string.bo_req_filter_open), RequestAdminDao.FILTER_OPEN);
        puce(getString(R.string.bo_req_filter_closed), RequestAdminDao.FILTER_CLOSED);
        puce(getString(R.string.bo_filter_all), null);
        chips.check(open.getId());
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
        final String filter = checked == null ? RequestAdminDao.FILTER_OPEN : (String) checked.getTag();
        Async.run(this, () -> dao.list(filter), this::afficher);
    }

    private void afficher(List<DataRequest> requests) {
        tvCount.setText(getString(R.string.bo_req_count_fmt, requests.size()));
        tvEmpty.setVisibility(requests.isEmpty() ? View.VISIBLE : View.GONE);
        rv.setAdapter(new RequestAdminAdapter(requests, LocalDate.parse(DateUtils.todayUtc()), r -> {
            if (!sessionOk()) return;
            Intent i = new Intent(this, RequestDetailActivity.class);
            i.putExtra(RequestDetailActivity.EXTRA_ID, r.requestId);
            startActivity(i);
        }));
    }
}
