package com.example.chifaa.backoffice;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.chifaa.R;
import com.example.chifaa.network.Async;
import com.example.chifaa.adapters.OrgAdminAdapter;
import com.example.chifaa.database.DirectoryAdminDao;
import com.example.chifaa.models.Organisation;
import com.example.chifaa.utils.DateUtils;
import com.example.chifaa.utils.UiUtils;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.textfield.TextInputEditText;

import java.time.LocalDate;
import java.util.List;

/**
 * B4 — Gestion de l'annuaire : tous les services, les plus anciennement vérifiés en tête,
 * bandeau d'alerte pour ceux qui n'ont pas été vérifiés depuis plus de 12 mois.
 */
public class DirectoryAdminActivity extends StaffBaseActivity {

    private DirectoryAdminDao dao;
    private ChipGroup chips;
    private Chip chipOutdated;
    private TextInputEditText etSearch;
    private RecyclerView rv;
    private TextView tvCount, tvAlert;

    @Override
    protected boolean isAllowed(String role) {
        return StaffRoles.canManageDirectory(role);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_directory_admin);
        UiUtils.setupHeader(this, 0, R.string.bo_dir_title, R.string.bo_dir_subtitle);
        dao = new DirectoryAdminDao(this);
        chips = findViewById(R.id.chipsFilter);
        etSearch = findViewById(R.id.etSearch);
        rv = findViewById(R.id.rvOrgs);
        tvCount = findViewById(R.id.tvCount);
        tvAlert = findViewById(R.id.tvAlert);
        rv.setLayoutManager(new LinearLayoutManager(this));

        Chip all = puce(getString(R.string.bo_filter_all));
        chipOutdated = puce(getString(R.string.bo_dir_filter_outdated));
        chips.check(all.getId());
        chips.setOnCheckedStateChangeListener((g, ids) -> rafraichir());
        // Toucher le bandeau d'alerte = filtrer les services à vérifier
        tvAlert.setOnClickListener(v -> chips.check(chipOutdated.getId()));

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { rafraichirBientot(); }
            @Override public void afterTextChanged(Editable s) { }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (staffSession.isValid()) rafraichir();
    }

    /** android:onClick « Numéros d'aide » : numéros fournis par l'équipe CHIFAA, jamais inventés. */
    public void numerosAide(View v) {
        if (!sessionOk()) return;
        Async.run(this, dao::helpResources, current -> {
            View form = getLayoutInflater().inflate(R.layout.dialog_help_numbers, null);
            final com.google.android.material.textfield.TextInputLayout tilE = form.findViewById(R.id.tilEmergency);
            final com.google.android.material.textfield.TextInputLayout tilL = form.findViewById(R.id.tilListening);
            final android.widget.EditText etE = form.findViewById(R.id.etEmergency);
            final android.widget.EditText etL = form.findViewById(R.id.etListening);
            etE.setText(current[0]);
            etL.setText(current[1]);
            final androidx.appcompat.app.AlertDialog dialog = new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.bo_help_title)
                    .setView(form)
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.bo_save, null)
                    .create();
            dialog.setOnShowListener(d -> dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(b -> {
                final String e = etE.getText() == null ? "" : etE.getText().toString().trim();
                final String l = etL.getText() == null ? "" : etL.getText().toString().trim();
                boolean ok = true;
                if (!e.isEmpty() && !e.matches("^[0-9+][0-9 ]{1,19}$")) { tilE.setError(getString(R.string.bo_help_invalid)); ok = false; }
                if (!l.isEmpty() && !l.matches("^[0-9+][0-9 ]{1,19}$")) { tilL.setError(getString(R.string.bo_help_invalid)); ok = false; }
                if (!ok) return;
                Async.exec(this, () -> dao.saveHelpResources(e, l), () -> {
                    Toast.makeText(this, R.string.bo_help_saved, Toast.LENGTH_SHORT).show();
                    dialog.dismiss();
                });
            }));
            dialog.show();
        });
    }

    private Chip puce(String text) {
        Chip chip = (Chip) getLayoutInflater().inflate(R.layout.item_filter_chip, chips, false);
        chip.setId(View.generateViewId());
        chip.setText(text);
        chip.setCheckedIconVisible(false);
        chips.addView(chip);
        return chip;
    }

    private void rafraichir() {
        final LocalDate today = LocalDate.parse(DateUtils.todayUtc());
        final boolean onlyOutdated = chips.getCheckedChipId() == chipOutdated.getId();
        final String keyword = etSearch.getText() == null ? null : etSearch.getText().toString();
        Async.run(this, () -> new Object[]{dao.countOutdated(), dao.list(onlyOutdated, keyword)}, r -> {
            int outdated = (Integer) r[0];
            @SuppressWarnings("unchecked") List<Organisation> orgs = (List<Organisation>) r[1];
            tvAlert.setText(outdated > 0 ? getString(R.string.bo_dir_alert_fmt, outdated) : getString(R.string.bo_dir_alert_none));
            tvAlert.setVisibility(View.VISIBLE);
            tvAlert.setBackgroundResource(outdated > 0 ? R.drawable.bg_warning_box : R.drawable.bg_sms_card);
            tvCount.setText(getString(R.string.bo_dir_count_fmt, orgs.size()));
            rv.setAdapter(new OrgAdminAdapter(orgs, today, o -> {
                if (!sessionOk()) return;
                Intent i = new Intent(this, OrgEditActivity.class);
                i.putExtra(OrgEditActivity.EXTRA_ID, o.orgId);
                startActivity(i);
            }));
        });
    }

    /** android:onClick du bouton "Nouveau service". */
    public void nouveauService(View v) {
        if (!sessionOk()) return;
        startActivity(new Intent(this, OrgEditActivity.class));
    }

    /** Recherche : une seule requête à l'API quand la saisie s'arrête (0,4 s). */
    private final Runnable refresh = this::rafraichir;

    private void rafraichirBientot() {
        rv.removeCallbacks(refresh);
        rv.postDelayed(refresh, 400);
    }
}
