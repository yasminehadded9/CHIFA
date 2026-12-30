package com.example.chifaa.backoffice;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.chifaa.R;
import com.example.chifaa.adapters.DashboardAdapter;
import com.example.chifaa.database.StaffDao;
import com.example.chifaa.models.DashboardTile;
import com.example.chifaa.models.StaffHome;
import com.example.chifaa.network.Async;
import com.example.chifaa.utils.AppConstants;
import com.example.chifaa.utils.LabelUtils;
import com.example.chifaa.utils.NewsTracker;
import com.example.chifaa.views.SparklineView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Accueil du back-office, ADAPTÉ AU RÔLE connecté (GET /admin/home), volontairement simple :
 *  1. le bandeau : bonjour, rôle, cloche (notifications), avatar (Mon profil) ;
 *  2. une carte statistique sur le travail du rôle : un chiffre, la courbe des 7 derniers
 *     jours (aujourd'hui surligné) et 2 ou 3 étiquettes ;
 *  3. une seule chose « à faire », la plus importante, avec son bouton ;
 *  4. les espaces du rôle, avec une pastille du nombre d'éléments à traiter.
 * Le serveur calcule tout selon le rôle relu en base : chaque rôle ne reçoit que ses chiffres.
 */
public class BackofficeHomeActivity extends StaffBaseActivity implements DashboardAdapter.OnTileClickListener {

    private static final int T_CONTENT = 101, T_ACCOUNTS = 102, T_SAFETY = 103,
            T_DIRECTORY = 104, T_REQUESTS = 105,
            T_LOG = 106, T_DATASET = 108,
            T_REVIEW = 109, T_GAME = 110, T_CONSENTS = 111, T_IDENTITY = 112;

    @Override
    protected boolean isAllowed(String role) {
        return role != null;   // tout membre connecté
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_backoffice_home);
        staffSession = new StaffSession(this);
        // Coins arrondis de la carte aussi pour son décor
        findViewById(R.id.cardStat).setClipToOutline(true);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!staffSession.isValid()) return;   // déjà renvoyé à la connexion
        afficherEntete(role());
        afficherJours();
        afficherTuiles(role(), null);
        charger();
    }

    /** Accueil du rôle ; le rôle est relu par le serveur (un changement s'applique tout de suite). */
    private void charger() {
        Async.run(this, () -> new StaffDao(this).home(), h -> {
            if (h.role != null && !h.role.equals(role())) {
                staffSession.setRole(h.role);
                afficherEntete(h.role);
            }
            afficherStatistique(h.chart);
            afficherAFaire(h.todo);
            afficherCloche(h.unread);
            afficherTuiles(role(), h);
        }, e -> {
            if (e.isSessionExpired()) return false;   // retour à la connexion (comportement par défaut)
            // Hors ligne : les espaces restent accessibles, les chiffres reviendront avec le réseau
            ((TextView) findViewById(R.id.tvStatTitle)).setText(R.string.bo_home_offline);
            return true;
        });
    }

    // ------------------------------------------------------------------ bandeau

    private void afficherEntete(String role) {
        String roleLabel = LabelUtils.label(this, R.array.staff_roles, AppConstants.STAFF_ROLES, role);
        ((TextView) findViewById(R.id.tvHello)).setText(getString(R.string.bo_home_hello_short_fmt, staffId()));
        ((TextView) findViewById(R.id.tvRoleLine)).setText(roleLabel + " · " + getString(mission(role)));
        ((TextView) findViewById(R.id.tvAvatar)).setText(StaffRoles.prefix(role));
    }

    /** Quelques mots sur ce que fait ce rôle (et seulement lui). */
    static int mission(String role) {
        if (StaffRoles.SAFETY_REVIEWER.equals(role)) return R.string.bo_mission_short_safety;
        if (StaffRoles.CLINICAL_REVIEWER.equals(role)) return R.string.bo_mission_short_clinical;
        if (StaffRoles.CONTENT_TEAM.equals(role)) return R.string.bo_mission_short_content;
        if (StaffRoles.DATA_STEWARD.equals(role)) return R.string.bo_mission_short_data;
        return R.string.bo_mission_short_admin;
    }

    private void afficherCloche(int unread) {
        TextView bell = findViewById(R.id.tvBellCount);
        String text = NewsTracker.badgeText(unread);
        bell.setText(text);
        bell.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
        findViewById(R.id.btnBell).setContentDescription(unread > 0
                ? getString(R.string.bo_notifs_title_fmt, unread) : getString(R.string.bo_notifs_title));
    }

    // ------------------------------------------------------- carte statistique

    /** Les 7 derniers jours (UTC, comme le serveur), le dernier = aujourd'hui, surligné. */
    private void afficherJours() {
        LinearLayout row = findViewById(R.id.dayRow);
        row.removeAllViews();
        SimpleDateFormat fmt = new SimpleDateFormat("EEE", Locale.getDefault());
        fmt.setTimeZone(TimeZone.getTimeZone("UTC"));
        Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        cal.add(Calendar.DAY_OF_YEAR, -6);
        for (int i = 0; i < 7; i++) {
            TextView day = new TextView(this);
            String label = fmt.format(cal.getTime()).replace(".", "");
            day.setText(label.isEmpty() ? label : Character.toUpperCase(label.charAt(0)) + label.substring(1));
            day.setGravity(Gravity.CENTER);
            day.setTextSize(12);
            boolean today = i == 6;
            if (today) {
                day.setBackgroundResource(R.drawable.bg_day_today);
                day.setTextColor(ContextCompat.getColor(this, R.color.white));
                day.setTypeface(day.getTypeface(), android.graphics.Typeface.BOLD);
            } else {
                day.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            }
            row.addView(day, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
            cal.add(Calendar.DAY_OF_YEAR, 1);
        }
    }

    private void afficherStatistique(StaffHome.Chart c) {
        if (c == null) {
            // Serveur d'une version précédente (sans la carte) : on le dit plutôt qu'une carte vide
            ((TextView) findViewById(R.id.tvStatValue)).setText(R.string.bo_home_no_value);
            ((TextView) findViewById(R.id.tvStatTitle)).setText(R.string.bo_home_stats_unavailable);
            ((TextView) findViewById(R.id.tvStatSub)).setText(R.string.bo_home_stats_unavailable_sub);
            return;
        }
        TextView value = findViewById(R.id.tvStatValue);
        TextView title = findViewById(R.id.tvStatTitle);
        TextView sub = findViewById(R.id.tvStatSub);
        value.setText(String.format(Locale.getDefault(), "%d", c.value));
        title.setText(titreStat(c.key));
        sub.setText(sousTitreStat(c));
        ((SparklineView) findViewById(R.id.sparkline)).setValues(c.series);

        LinearLayout chips = findViewById(R.id.chipRow);
        chips.removeAllViews();
        for (StaffHome.Chip chip : c.chips) {
            String text = texteEtiquette(chip);
            if (text == null) continue;
            TextView t = new TextView(this);
            t.setText(text);
            t.setTextSize(12);
            t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
            t.setTextColor(ContextCompat.getColor(this, R.color.brand_plum_light));
            t.setBackgroundResource(R.drawable.bg_chip_white);
            int px = getResources().getDimensionPixelSize(R.dimen.space_s);
            t.setPadding(px + 2, px / 2 + 1, px + 2, px / 2 + 1);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(px);
            chips.addView(t, lp);
        }
        // Responsable des données et administrateur : le détail du tableau de bord
        findViewById(R.id.tvStatMore).setVisibility(StaffRoles.canSeeStats(role()) ? View.VISIBLE : View.GONE);
        findViewById(R.id.cardStat).setContentDescription(value.getText() + " " + title.getText() + ", " + sub.getText());
    }

    static int titreStat(String key) {
        switch (key == null ? "" : key) {
            case "safety_week":          return R.string.bo_chart_safety_week;
            case "kb_validated_week":    return R.string.bo_chart_kb_validated_week;
            case "kb_published":         return R.string.bo_chart_kb_published;
            case "requests_closed_week": return R.string.bo_chart_requests_closed_week;
            case "staff_logins":         return R.string.bo_chart_staff_logins;
            default:                     return R.string.bo_home_no_value;
        }
    }

    private String sousTitreStat(StaffHome.Chart c) {
        switch (c.key == null ? "" : c.key) {
            case "safety_week":
                if (c.delta == null || c.delta == 0) return getString(R.string.bo_chart_sub_week_same);
                return c.delta < 0 ? getString(R.string.bo_chart_sub_week_less_fmt, -c.delta)
                        : getString(R.string.bo_chart_sub_week_more_fmt, c.delta);
            case "kb_validated_week":
                return getString(R.string.bo_chart_sub_by_you_week);
            case "kb_published":
                return getString(R.string.bo_chart_sub_new_week_fmt, c.delta == null ? 0 : c.delta);
            case "requests_closed_week":
                return c.avgDays == null ? getString(R.string.bo_chart_sub_week)
                        : getString(R.string.bo_chart_sub_avg_days_fmt, String.format(Locale.getDefault(), "%.1f", c.avgDays));
            case "staff_logins":
                return getString(R.string.bo_chart_sub_team_today_fmt, c.staffActive == null ? 0 : c.staffActive);
            default:
                return "";
        }
    }

    /** Texte d'une étiquette ; null = rien à montrer (pas encore de donnée). */
    private String texteEtiquette(StaffHome.Chip chip) {
        String k = chip.key == null ? "" : chip.key;
        if (chip.value == null) {
            // Agrégat sur les utilisatrices : masqué sous 5 personnes
            return "users_active_30d".equals(k) ? getString(R.string.bo_chip_users_active_masked) : null;
        }
        long n = Math.round(chip.value);
        switch (k) {
            case "critical_open":          return getString(R.string.bo_chip_critical_open_fmt, n);
            case "resolved_7d":            return getString(R.string.bo_chip_resolved_7d_fmt, n);
            case "avg_hours":              return getString(R.string.bo_chip_avg_hours_fmt,
                    String.format(Locale.getDefault(), "%.1f", chip.value));
            case "answers_ok_pct":         return getString(R.string.bo_chip_answers_ok_fmt, n);
            case "kb_to_review":           return getString(R.string.bo_chip_kb_to_review_fmt, n);
            case "directory_fresh_pct":    return getString(R.string.bo_chip_directory_fresh_fmt, n);
            case "kb_drafts":              return getString(R.string.bo_chip_kb_drafts_fmt, n);
            case "requests_open":          return getString(R.string.bo_chip_requests_open_fmt, n);
            case "consents_withdrawn_30d": return getString(R.string.bo_chip_consents_withdrawn_fmt, n);
            case "staff_inactive":         return getString(R.string.bo_chip_staff_inactive_fmt, n);
            case "users_active_30d":       return getString(R.string.bo_chip_users_active_fmt, n);
            default:                       return null;
        }
    }

    // ------------------------------------------------------------------ à faire

    private void afficherAFaire(final StaffHome.Todo t) {
        View row = findViewById(R.id.todoRow);
        if (t == null || t.count <= 0) {
            row.setVisibility(View.GONE);
            return;
        }
        boolean urgent = t.kind != null && (t.kind.startsWith("safety") || t.kind.equals("org_outdated")
                || t.kind.equals("requests_deletion") || t.kind.equals("roles_missing"));
        int color = ContextCompat.getColor(this, urgent ? R.color.state_error : R.color.state_warning);
        ImageView icon = findViewById(R.id.todoIcon);
        icon.setImageTintList(ColorStateList.valueOf(color));
        findViewById(R.id.todoIconBg).setBackgroundTintList(ColorStateList.valueOf(ColorUtils.setAlphaComponent(color, 30)));
        ((TextView) findViewById(R.id.tvTodo)).setText(getResources().getQuantityString(texteAFaire(t.kind), t.count, t.count));
        ((TextView) findViewById(R.id.tvTodoCta)).setText(boutonAFaire(t.kind));
        row.setVisibility(View.VISIBLE);
        row.setOnClickListener(v -> ouvrirAction(t));
    }

    /**
     * Ouvre directement l'action concernée : l'alerte, la fiche à relire, le service à
     * revérifier, la demande à traiter, ou le formulaire de nouveau compte. Sans élément
     * précis, la liste correspondante.
     */
    private void ouvrirAction(StaffHome.Todo t) {
        if (!sessionOk()) return;
        String k = t.kind == null ? "" : t.kind;
        Intent i;
        if (k.startsWith("safety") && t.refId != null) {
            i = new Intent(this, SafetyEventActivity.class).putExtra(SafetyEventActivity.EXTRA_ID, t.refId);
        } else if (k.equals("kb_to_review") && t.refId != null) {
            i = new Intent(this, KbReviewActivity.class).putExtra(KbReviewActivity.EXTRA_ID, t.refId);
        } else if (k.startsWith("org_") && t.refId != null) {
            i = new Intent(this, OrgEditActivity.class).putExtra(OrgEditActivity.EXTRA_ID, t.refId);
        } else if (k.startsWith("requests") && t.refId != null) {
            i = new Intent(this, RequestDetailActivity.class).putExtra(RequestDetailActivity.EXTRA_ID, t.refId);
        } else if (k.equals("roles_missing")) {
            i = new Intent(this, StaffAccountsActivity.class).putExtra(StaffAccountsActivity.EXTRA_NEW, true);
        } else {
            Class<?> target = cibleAFaire(k);
            if (target == null) return;
            i = new Intent(this, target);
        }
        startActivity(i);
    }

    static int texteAFaire(String kind) {
        switch (kind == null ? "" : kind) {
            case "safety_critical":   return R.plurals.bo_todo_safety_critical;
            case "safety_open":       return R.plurals.bo_todo_safety_open;
            case "kb_to_review":      return R.plurals.bo_todo_kb_to_review;
            case "answers_to_review": return R.plurals.bo_todo_answers_to_review;
            case "org_outdated":      return R.plurals.bo_todo_org_outdated_n;
            case "org_due_soon":      return R.plurals.bo_todo_org_due_soon_n;
            case "requests_deletion": return R.plurals.bo_todo_requests_deletion;
            case "requests_open":     return R.plurals.bo_todo_requests_open;
            default:                  return R.plurals.bo_todo_roles_missing_n;
        }
    }

    static int boutonAFaire(String kind) {
        if (kind == null) return R.string.bo_cta_open;
        if (kind.startsWith("kb_")) return R.string.bo_cta_review;
        if (kind.startsWith("answers")) return R.string.bo_cta_evaluate;
        if (kind.startsWith("org_")) return R.string.bo_cta_verify;
        if (kind.startsWith("requests")) return R.string.bo_cta_handle;
        if (kind.startsWith("roles")) return R.string.bo_cta_create_account;
        return R.string.bo_cta_open;
    }

    private static Class<?> cibleAFaire(String kind) {
        if (kind == null) return null;
        if (kind.startsWith("safety")) return SafetyQueueActivity.class;
        if (kind.startsWith("kb_")) return KbAdminActivity.class;
        if (kind.startsWith("answers")) return AnswerReviewActivity.class;
        if (kind.startsWith("org_")) return DirectoryAdminActivity.class;
        if (kind.startsWith("requests")) return RequestsAdminActivity.class;
        if (kind.startsWith("roles")) return StaffAccountsActivity.class;
        return null;
    }

    // --------------------------------------------------------------------- tuiles

    private void afficherTuiles(String role, StaffHome h) {
        final List<DashboardTile> tiles = new ArrayList<>();
        if (StaffRoles.canSeeContent(role)) {
            tiles.add(new DashboardTile(T_CONTENT, R.drawable.ic_book, StaffRoles.contentTitle(role),
                    StaffRoles.contentSubtitle(role), R.color.brand_raspberry, true).setBadge(badge(h, "content")));
        }
        if (StaffRoles.canReviewAnswers(role)) {
            tiles.add(new DashboardTile(T_REVIEW, R.drawable.ic_chat, R.string.bo_tile_review,
                    R.string.bo_tile_review_sub, R.color.brand_teal, true).setBadge(badge(h, "review")));
        }
        if (StaffRoles.canHandleSafety(role)) {
            tiles.add(new DashboardTile(T_SAFETY, R.drawable.ic_shield, R.string.bo_tile_safety,
                    R.string.bo_tile_safety_sub, R.color.state_error, true).setBadge(badge(h, "safety")));
        }
        if (StaffRoles.canManageDirectory(role)) {
            tiles.add(new DashboardTile(T_DIRECTORY, R.drawable.ic_place, R.string.bo_tile_directory,
                    R.string.bo_tile_directory_sub, R.color.brand_teal, true).setBadge(badge(h, "directory")));
        }
        if (StaffRoles.canManageGame(role)) {
            tiles.add(new DashboardTile(T_GAME, R.drawable.ic_school, R.string.bo_tile_game,
                    R.string.bo_tile_game_sub, R.color.brand_amber, true));
        }
        if (StaffRoles.canHandleRequests(role)) {
            tiles.add(new DashboardTile(T_REQUESTS, R.drawable.ic_shield, R.string.bo_tile_requests,
                    R.string.bo_tile_requests_sub, R.color.brand_amber, true).setBadge(badge(h, "requests")));
        }
        if (StaffRoles.canSeeConsents(role)) {
            tiles.add(new DashboardTile(T_CONSENTS, R.drawable.ic_check_circle, R.string.bo_tile_consents,
                    R.string.bo_tile_consents_sub, R.color.brand_plum, true));
        }
        if (StaffRoles.canSeeIdentities(role)) {
            tiles.add(new DashboardTile(T_IDENTITY, R.drawable.ic_lock, R.string.bo_tile_identity,
                    R.string.bo_tile_identity_sub, R.color.brand_plum_light, true));
        }
        if (StaffRoles.canSeeAccessLog(role)) {
            tiles.add(new DashboardTile(T_LOG, R.drawable.ic_history, R.string.bo_tile_log,
                    R.string.bo_tile_log_sub, R.color.brand_raspberry, true));
        }
        // Administrateur : comptes de l'équipe et jeu de données fictif
        if (StaffRoles.canManageAccounts(role)) {
            tiles.add(new DashboardTile(T_ACCOUNTS, R.drawable.ic_groups, R.string.bo_tile_accounts,
                    R.string.bo_tile_accounts_sub, R.color.brand_plum, true).setBadge(badge(h, "accounts")));
            tiles.add(new DashboardTile(T_DATASET, R.drawable.ic_chart, R.string.bo_tile_dataset,
                    R.string.bo_tile_dataset_sub, R.color.brand_raspberry, true));
        }
        RecyclerView rv = findViewById(R.id.rvTiles);
        GridLayoutManager grid = new GridLayoutManager(this, 2);
        // Nombre impair de tuiles : la dernière prend toute la largeur
        grid.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override
            public int getSpanSize(int position) {
                return tiles.size() % 2 == 1 && position == tiles.size() - 1 ? 2 : 1;
            }
        });
        rv.setLayoutManager(grid);
        rv.setAdapter(new DashboardAdapter(tiles, this));
    }

    /** Couleur d'un ton (alert | warn | ok | info), aussi utilisée par le registre des consentements. */
    static int toneColor(String tone) {
        if ("alert".equals(tone)) return R.color.state_error;
        if ("warn".equals(tone)) return R.color.state_warning;
        if ("ok".equals(tone)) return R.color.state_success;
        return R.color.brand_plum;
    }

    private static int badge(StaffHome h, String tile) {
        return h == null ? 0 : h.badge(tile);
    }

    @Override
    public void onTileClick(DashboardTile tile) {
        if (!sessionOk()) return;
        if (!tile.isAvailable()) {
            Toast.makeText(this, R.string.bo_soon, Toast.LENGTH_SHORT).show();
            return;
        }
        switch (tile.getId()) {
            case T_CONTENT:   ouvrir(KbAdminActivity.class); break;
            case T_ACCOUNTS:  ouvrir(StaffAccountsActivity.class); break;
            case T_SAFETY:    ouvrir(SafetyQueueActivity.class); break;
            case T_DIRECTORY: ouvrir(DirectoryAdminActivity.class); break;
            case T_REQUESTS:  ouvrir(RequestsAdminActivity.class); break;
            case T_LOG:       ouvrir(AccessLogActivity.class); break;
            case T_DATASET:   ouvrir(DemoDataActivity.class); break;
            case T_REVIEW:    ouvrir(AnswerReviewActivity.class); break;
            case T_GAME:      ouvrir(GameAdminActivity.class); break;
            case T_CONSENTS:  ouvrir(ConsentRegisterActivity.class); break;
            case T_IDENTITY:  ouvrir(IdentityLookupActivity.class); break;
            default: break;
        }
    }

    private void ouvrir(Class<?> target) {
        if (!sessionOk()) return;
        startActivity(new Intent(this, target));
    }

    /** android:onClick de la cloche : liste des notifications. */
    public void voirNotifications(View v) {
        ouvrir(StaffNotificationsActivity.class);
    }

    /** android:onClick de « Voir le détail » (tableau de bord). */
    public void ouvrirTableauDeBord(View v) {
        ouvrir(StatsActivity.class);
    }

    /** android:onClick de l'avatar : Mon profil. */
    public void ouvrirProfil(View v) {
        ouvrir(StaffProfileActivity.class);
    }

    /** android:onClick de l'icône de déconnexion du bandeau. */
    public void seDeconnecter(View v) {
        final Runnable quitter = () -> {
            staffSession.logout();
            Intent i = new Intent(this, com.example.chifaa.activities.WelcomeActivity.class);
            i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(i);
            finish();
        };
        // Session fermée sur le serveur ; hors ligne, elle est au moins effacée du téléphone
        Async.exec(this, () -> new StaffDao(this).logout(), quitter, e -> {
            quitter.run();
            return true;
        });
    }
}
