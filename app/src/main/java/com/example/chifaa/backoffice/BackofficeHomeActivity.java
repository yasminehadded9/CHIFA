package com.example.chifaa.backoffice;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.widget.NestedScrollView;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.chifaa.R;
import com.example.chifaa.activities.WelcomeActivity;
import com.example.chifaa.adapters.DashboardAdapter;
import com.example.chifaa.database.StaffDao;
import com.example.chifaa.models.DashboardTile;
import com.example.chifaa.models.StaffHome;
import com.example.chifaa.network.Async;
import com.example.chifaa.utils.AppConstants;
import com.example.chifaa.utils.LabelUtils;
import com.example.chifaa.utils.NewsTracker;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Accueil du back-office, ADAPTÉ AU RÔLE connecté (GET /admin/home) :
 *  - responsable des données et administrateur : indicateurs agrégés B7 en haut (supervision) ;
 *  - chiffres clés du rôle (alertes ouvertes, fiches à relire, services à revérifier…) ;
 *  - « À traiter » : rappels calculés par le serveur (et dernières alertes pour le référent) ;
 *  - notifications : nouvelle fiche à relire, fiche validée ou retirée, alerte, demande… ;
 *  - modules autorisés au rôle, avec une pastille du nombre d'éléments à traiter.
 * Chaque rôle ne reçoit que SES chiffres : le serveur les calcule selon le rôle relu en base.
 */
public class BackofficeHomeActivity extends StaffBaseActivity implements DashboardAdapter.OnTileClickListener {

    private static final int T_CONTENT = 101, T_ACCOUNTS = 102, T_SAFETY = 103,
            T_DIRECTORY = 104, T_REQUESTS = 105,
            T_LOG = 106, T_DATASET = 108,
            T_REVIEW = 109, T_GAME = 110, T_CONSENTS = 111, T_IDENTITY = 112;

    private StaffHome home;

    @Override
    protected boolean isAllowed(String role) {
        return role != null;   // tout membre connecté
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_backoffice_home);
        staffSession = new StaffSession(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!staffSession.isValid()) return;   // déjà renvoyé à la connexion
        afficherEntete(role());
        afficherTuiles(role(), null);
        charger();
    }

    /** Accueil du rôle ; le rôle est relu par le serveur (un changement s'applique tout de suite). */
    private void charger() {
        Async.run(this, () -> new StaffDao(this).home(), h -> {
            home = h;
            if (h.role != null && !h.role.equals(role())) {
                staffSession.setRole(h.role);
                afficherEntete(h.role);
            }
            afficherKpis(h);
            afficherChiffres(h);
            afficherATraiter(h);
            afficherNotifications(h);
            afficherTuiles(role(), h);
        }, e -> {
            if (e.isSessionExpired()) return false;   // retour à la connexion (comportement par défaut)
            // Hors ligne : les modules restent accessibles, les chiffres seront chargés au retour
            ((TextView) findViewById(R.id.tvNotifsEmpty)).setText(R.string.bo_home_offline);
            findViewById(R.id.tvNotifsEmpty).setVisibility(View.VISIBLE);
            return true;
        });
    }

    // ------------------------------------------------------------------ en-tête

    private void afficherEntete(String role) {
        String roleLabel = LabelUtils.label(this, R.array.staff_roles, AppConstants.STAFF_ROLES, role);
        ((TextView) findViewById(R.id.tvStaff)).setText(getString(R.string.bo_home_hello_fmt, staffId(), roleLabel));
        ((TextView) findViewById(R.id.tvMission)).setText(mission(role));
    }

    /** Une phrase qui rappelle ce que fait ce rôle (et seulement lui). */
    static int mission(String role) {
        if (StaffRoles.SAFETY_REVIEWER.equals(role)) return R.string.bo_mission_safety;
        if (StaffRoles.CLINICAL_REVIEWER.equals(role)) return R.string.bo_mission_clinical;
        if (StaffRoles.CONTENT_TEAM.equals(role)) return R.string.bo_mission_content;
        if (StaffRoles.DATA_STEWARD.equals(role)) return R.string.bo_mission_data;
        return R.string.bo_mission_admin;
    }

    // ------------------------------------------------------- chiffres et KPI

    /** B7 en haut de la page (supervision), et non dans une tuile. */
    private void afficherKpis(StaffHome h) {
        View section = findViewById(R.id.sectionKpis);
        LinearLayout strip = findViewById(R.id.kpiStrip);
        strip.removeAllViews();
        if (h.kpis == null) {
            section.setVisibility(View.GONE);
            return;
        }
        section.setVisibility(View.VISIBLE);
        for (StaffHome.Stat s : h.kpis) {
            String value = s.masked ? getString(R.string.bo_stats_masked) : format(s.key, s.value);
            strip.addView(carte(value, getString(kpiLabel(s.key)), "info", v -> ouvrirTableauDeBord(null)));
        }
    }

    private void afficherChiffres(StaffHome h) {
        LinearLayout strip = findViewById(R.id.statStrip);
        strip.removeAllViews();
        boolean any = !h.stats.isEmpty();
        findViewById(R.id.tvStatsTitle).setVisibility(any ? View.VISIBLE : View.GONE);
        findViewById(R.id.statScroll).setVisibility(any ? View.VISIBLE : View.GONE);
        for (StaffHome.Stat s : h.stats) {
            final Class<?> target = cibleChiffre(s.key);
            strip.addView(carte(format(s.key, s.value), getString(statLabel(s.key)), s.tone,
                    target == null ? null : v -> ouvrir(target, null, null)));
        }
    }

    private View carte(String value, String label, String tone, View.OnClickListener click) {
        View card = getLayoutInflater().inflate(R.layout.item_kpi, (LinearLayout) findViewById(R.id.statStrip), false);
        int color = ContextCompat.getColor(this, toneColor(tone));
        ((TextView) card.findViewById(R.id.kpiValue)).setText(value);
        ((TextView) card.findViewById(R.id.kpiValue)).setTextColor("ok".equals(tone) || "info".equals(tone)
                ? ContextCompat.getColor(this, R.color.text_primary) : color);
        ((TextView) card.findViewById(R.id.kpiLabel)).setText(label);
        card.findViewById(R.id.kpiAccent).setBackgroundTintList(ColorStateList.valueOf(color));
        card.setContentDescription(label + " : " + value);
        if (click != null) {
            card.setClickable(true);
            card.setFocusable(true);
            card.setOnClickListener(click);
        }
        return card;
    }

    static int toneColor(String tone) {
        if ("alert".equals(tone)) return R.color.state_error;
        if ("warn".equals(tone)) return R.color.state_warning;
        if ("ok".equals(tone)) return R.color.state_success;
        return R.color.brand_plum;
    }

    /** Entier, moyenne sur 5 ou durée en heures ; « — » sans donnée. */
    private String format(String key, Double value) {
        if (value == null) return getString(R.string.bo_home_no_value);
        if ("rating".equals(key) || "survey".equals(key)) return String.format(Locale.getDefault(), "%.1f/5", value);
        if ("safety_avg_hours".equals(key)) return String.format(Locale.getDefault(), "%.1f h", value);
        return String.format(Locale.getDefault(), "%d", Math.round(value));
    }

    static int statLabel(String key) {
        switch (key == null ? "" : key) {
            case "safety_open":           return R.string.bo_stat_safety_open;
            case "safety_critical":       return R.string.bo_stat_safety_critical;
            case "safety_mine":           return R.string.bo_stat_safety_mine;
            case "safety_resolved_7d":    return R.string.bo_stat_safety_resolved_7d;
            case "safety_avg_hours":      return R.string.bo_stat_safety_avg_hours;
            case "kb_to_review":          return R.string.bo_stat_kb_to_review;
            case "kb_expiring_30d":       return R.string.bo_stat_kb_expiring_30d;
            case "answers_to_review":     return R.string.bo_stat_answers_to_review;
            case "kb_reviewed_by_me":     return R.string.bo_stat_kb_reviewed_by_me;
            case "kb_drafts":             return R.string.bo_stat_kb_drafts;
            case "kb_published":          return R.string.bo_stat_kb_published;
            case "org_outdated":          return R.string.bo_stat_org_outdated;
            case "org_due_soon":          return R.string.bo_stat_org_due_soon;
            case "game_inactive":         return R.string.bo_stat_game_inactive;
            case "requests_open":         return R.string.bo_stat_requests_open;
            case "requests_deletion":     return R.string.bo_stat_requests_deletion;
            case "requests_late":         return R.string.bo_stat_requests_late;
            case "consents_withdrawn_30d": return R.string.bo_stat_consents_withdrawn_30d;
            case "staff_active":          return R.string.bo_stat_staff_active;
            case "staff_inactive":        return R.string.bo_stat_staff_inactive;
            case "roles_missing":         return R.string.bo_stat_roles_missing;
            default:                      return R.string.bo_home_no_value;
        }
    }

    static int kpiLabel(String key) {
        switch (key == null ? "" : key) {
            case "active":        return R.string.bo_stats_active;
            case "registered":    return R.string.bo_stats_registered;
            case "rating":        return R.string.bo_stats_rating_companion;
            case "survey":        return R.string.bo_stats_rating_survey;
            case "safety_active": return R.string.bo_kpi_safety_active;
            default:              return R.string.bo_home_no_value;
        }
    }

    /** Écran ouvert par un chiffre (seulement ceux du rôle connecté). */
    private Class<?> cibleChiffre(String key) {
        if (key == null) return null;
        if (key.startsWith("safety_")) return SafetyQueueActivity.class;
        if (key.startsWith("kb_")) return KbAdminActivity.class;
        if (key.startsWith("answers_")) return AnswerReviewActivity.class;
        if (key.startsWith("org_")) return DirectoryAdminActivity.class;
        if (key.startsWith("game_")) return GameAdminActivity.class;
        if (key.startsWith("requests_")) return RequestsAdminActivity.class;
        if (key.startsWith("consents_")) return ConsentRegisterActivity.class;
        if (key.startsWith("staff_") || key.startsWith("roles_")) return StaffAccountsActivity.class;
        return null;
    }

    // ---------------------------------------------------------------- à traiter

    private void afficherATraiter(StaffHome h) {
        LinearLayout list = findViewById(R.id.todoList);
        list.removeAllViews();
        for (StaffHome.Reminder r : h.reminders) {
            Class<?> target = cibleRappel(r.kind);
            ligne(list, iconeRappel(r.kind), "safety_critical".equals(r.kind) || "requests_late".equals(r.kind)
                            || "org_outdated".equals(r.kind) || "roles_missing".equals(r.kind) ? "alert" : "warn",
                    getString(texteRappel(r.kind), r.count), null, false,
                    target == null ? null : v -> ouvrir(target, null, null));
        }
        // Référent sécurité : les alertes en cours, les plus graves d'abord (jamais le texte du message)
        for (final StaffHome.Alert a : h.latest) {
            String title = getString(R.string.bo_home_alert_fmt,
                    LabelUtils.label(this, R.array.severities, AppConstants.SEVERITIES, a.severity),
                    LabelUtils.label(this, R.array.trigger_types, AppConstants.TRIGGER_TYPES, a.triggerType));
            String status = LabelUtils.label(this, R.array.event_statuses, AppConstants.EVENT_STATUSES, a.status);
            String meta = LabelUtils.mediumDateTimeUtc(a.flaggedAt) + " · " + status
                    + (a.reviewerId == null ? "" : " · " + a.reviewerId);
            ligne(list, R.drawable.ic_warning, "Critical".equals(a.severity) || "High".equals(a.severity) ? "alert" : "warn",
                    title, meta, false, v -> ouvrir(SafetyEventActivity.class, SafetyEventActivity.EXTRA_ID, a.eventId));
        }
        findViewById(R.id.cardTodo).setVisibility(list.getChildCount() > 0 ? View.VISIBLE : View.GONE);
    }

    static int texteRappel(String kind) {
        switch (kind == null ? "" : kind) {
            case "safety_critical": return R.string.bo_todo_safety_critical;
            case "kb_expiring":     return R.string.bo_todo_kb_expiring;
            case "org_outdated":    return R.string.bo_todo_org_outdated;
            case "org_due_soon":    return R.string.bo_todo_org_due_soon;
            case "requests_late":   return R.string.bo_todo_requests_late;
            case "roles_missing":   return R.string.bo_todo_roles_missing;
            default:                return R.string.bo_todo_generic;
        }
    }

    private static int iconeRappel(String kind) {
        if (kind == null) return R.drawable.ic_info;
        if (kind.startsWith("safety")) return R.drawable.ic_warning;
        if (kind.startsWith("kb")) return R.drawable.ic_book;
        if (kind.startsWith("org")) return R.drawable.ic_place;
        if (kind.startsWith("requests")) return R.drawable.ic_shield;
        if (kind.startsWith("roles")) return R.drawable.ic_groups;
        return R.drawable.ic_info;
    }

    private static Class<?> cibleRappel(String kind) {
        if (kind == null) return null;
        if (kind.startsWith("safety")) return SafetyQueueActivity.class;
        if (kind.startsWith("kb")) return KbAdminActivity.class;
        if (kind.startsWith("org")) return DirectoryAdminActivity.class;
        if (kind.startsWith("requests")) return RequestsAdminActivity.class;
        if (kind.startsWith("roles")) return StaffAccountsActivity.class;
        return null;
    }

    // ------------------------------------------------------------ notifications

    private void afficherNotifications(StaffHome h) {
        LinearLayout list = findViewById(R.id.notifList);
        list.removeAllViews();
        for (final StaffHome.Notification n : h.notifications) {
            if (list.getChildCount() >= 8) break;   // les plus récentes
            ligne(list, iconeNotif(n.kind), n.read ? "info" : "warn", texteNotif(n), LabelUtils.mediumDateTimeUtc(n.createdAt),
                    !n.read, v -> ouvrirNotification(n));
        }
        TextView empty = findViewById(R.id.tvNotifsEmpty);
        empty.setText(R.string.bo_notifs_empty);
        empty.setVisibility(h.notifications.isEmpty() ? View.VISIBLE : View.GONE);
        findViewById(R.id.btnMarkRead).setVisibility(h.unread > 0 ? View.VISIBLE : View.GONE);
        ((TextView) findViewById(R.id.tvNotifsTitle)).setText(h.unread > 0
                ? getString(R.string.bo_notifs_title_fmt, h.unread) : getString(R.string.bo_notifs_title));

        TextView bell = findViewById(R.id.tvBellCount);
        String text = NewsTracker.badgeText(h.unread);
        bell.setText(text);
        bell.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
        findViewById(R.id.btnBell).setContentDescription(h.unread > 0
                ? getString(R.string.bo_notifs_title_fmt, h.unread) : getString(R.string.bo_notifs_title));
    }

    /** Texte d'une notification : aucune donnée personnelle (titre de fiche, gravité, type). */
    private String texteNotif(StaffHome.Notification n) {
        String d = n.detail == null ? "" : n.detail;
        switch (n.kind == null ? "" : n.kind) {
            case "kb_draft":        return getString(R.string.bo_notif_kb_draft_fmt, d);
            case "kb_approved":     return getString(R.string.bo_notif_kb_approved_fmt, d);
            case "kb_retired":      return getString(R.string.bo_notif_kb_retired_fmt, d);
            case "safety_new":      return getString(R.string.bo_notif_safety_new_fmt,
                    LabelUtils.label(this, R.array.severities, AppConstants.SEVERITIES, d));
            case "safety_assigned": return getString(R.string.bo_notif_safety_assigned_fmt,
                    LabelUtils.label(this, R.array.severities, AppConstants.SEVERITIES, d));
            case "request_new":     return getString(R.string.bo_notif_request_new_fmt,
                    LabelUtils.label(this, R.array.record_types, AppConstants.RECORD_TYPES, d));
            default:                return d;
        }
    }

    private static int iconeNotif(String kind) {
        if (kind == null) return R.drawable.ic_bell;
        if (kind.startsWith("kb_approved")) return R.drawable.ic_check_circle;
        if (kind.startsWith("kb_retired")) return R.drawable.ic_block;
        if (kind.startsWith("kb")) return R.drawable.ic_book;
        if (kind.startsWith("safety")) return R.drawable.ic_warning;
        if (kind.startsWith("request")) return R.drawable.ic_shield;
        return R.drawable.ic_bell;
    }

    private void ouvrirNotification(StaffHome.Notification n) {
        String k = n.kind == null ? "" : n.kind;
        if (k.equals("kb_draft") && StaffRoles.canReviewContent(role())) {
            ouvrir(KbReviewActivity.class, KbReviewActivity.EXTRA_ID, n.refId);
        } else if (k.startsWith("kb_")) {
            ouvrir(KbAdminActivity.class, null, null);
        } else if (k.startsWith("safety_")) {
            ouvrir(SafetyEventActivity.class, SafetyEventActivity.EXTRA_ID, n.refId);
        } else if (k.equals("request_new")) {
            ouvrir(RequestDetailActivity.class, RequestDetailActivity.EXTRA_ID, n.refId);
        }
    }

    /** android:onClick de la cloche : descend jusqu'aux notifications. */
    public void voirNotifications(View v) {
        final NestedScrollView scroll = findViewById(R.id.scroll);
        final View card = findViewById(R.id.cardNotifs);
        scroll.post(() -> scroll.smoothScrollTo(0, card.getTop()));
    }

    /** android:onClick de « Tout marquer comme lu ». */
    public void toutMarquerLu(View v) {
        if (!sessionOk()) return;
        Async.exec(this, () -> new StaffDao(this).markNotificationsRead(), this::charger);
    }

    // --------------------------------------------------------------------- lignes

    private void ligne(LinearLayout parent, int icon, String tone, String title, String meta, boolean unread,
                       View.OnClickListener click) {
        View row = getLayoutInflater().inflate(R.layout.item_home_row, parent, false);
        int color = ContextCompat.getColor(this, toneColor(tone));
        ImageView iv = row.findViewById(R.id.rowIcon);
        iv.setImageResource(icon);
        iv.setImageTintList(ColorStateList.valueOf(color));
        row.findViewById(R.id.rowIconBg).setBackgroundTintList(
                ColorStateList.valueOf(ColorUtils.setAlphaComponent(color, 30)));
        ((TextView) row.findViewById(R.id.rowTitle)).setText(title);
        TextView tvMeta = row.findViewById(R.id.rowMeta);
        tvMeta.setText(meta);
        tvMeta.setVisibility(meta == null ? View.GONE : View.VISIBLE);
        row.findViewById(R.id.rowDot).setVisibility(unread ? View.VISIBLE : View.GONE);
        if (click != null) row.setOnClickListener(click);
        parent.addView(row);
    }

    // --------------------------------------------------------------------- tuiles

    private void afficherTuiles(String role, StaffHome h) {
        List<DashboardTile> tiles = new ArrayList<>();
        if (StaffRoles.canSeeContent(role)) {
            tiles.add(new DashboardTile(T_CONTENT, R.drawable.ic_book, StaffRoles.contentTitle(role),
                    StaffRoles.contentSubtitle(role), R.color.brand_raspberry, true).setBadge(badge(h, "content")));
        }
        if (StaffRoles.canReviewAnswers(role)) {
            tiles.add(new DashboardTile(T_REVIEW, R.drawable.ic_chat, R.string.bo_tile_review,
                    R.string.bo_tile_review_sub, R.color.brand_teal, true).setBadge(badge(h, "review")));
        }
        if (StaffRoles.canHandleSafety(role)) {
            tiles.add(new DashboardTile(T_SAFETY, R.drawable.ic_warning, R.string.bo_tile_safety,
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
        // Administrateur : comptes de l'équipe et jeu de données fictif (la supervision est en haut)
        if (StaffRoles.canManageAccounts(role)) {
            tiles.add(new DashboardTile(T_ACCOUNTS, R.drawable.ic_groups, R.string.bo_tile_accounts,
                    R.string.bo_tile_accounts_sub, R.color.brand_plum, true).setBadge(badge(h, "accounts")));
            tiles.add(new DashboardTile(T_DATASET, R.drawable.ic_chart, R.string.bo_tile_dataset,
                    R.string.bo_tile_dataset_sub, R.color.brand_raspberry, true));
        }
        RecyclerView rv = findViewById(R.id.rvTiles);
        rv.setLayoutManager(new GridLayoutManager(this, 2));
        rv.setAdapter(new DashboardAdapter(tiles, this));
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
            case T_CONTENT:   ouvrir(KbAdminActivity.class, null, null); break;
            case T_ACCOUNTS:  ouvrir(StaffAccountsActivity.class, null, null); break;
            case T_SAFETY:    ouvrir(SafetyQueueActivity.class, null, null); break;
            case T_DIRECTORY: ouvrir(DirectoryAdminActivity.class, null, null); break;
            case T_REQUESTS:  ouvrir(RequestsAdminActivity.class, null, null); break;
            case T_LOG:       ouvrir(AccessLogActivity.class, null, null); break;
            case T_DATASET:   ouvrir(DemoDataActivity.class, null, null); break;
            case T_REVIEW:    ouvrir(AnswerReviewActivity.class, null, null); break;
            case T_GAME:      ouvrir(GameAdminActivity.class, null, null); break;
            case T_CONSENTS:  ouvrir(ConsentRegisterActivity.class, null, null); break;
            case T_IDENTITY:  ouvrir(IdentityLookupActivity.class, null, null); break;
            default: break;
        }
    }

    private void ouvrir(Class<?> target, String extra, String value) {
        if (!sessionOk()) return;
        Intent i = new Intent(this, target);
        if (extra != null && value != null) i.putExtra(extra, value);
        startActivity(i);
    }

    /** android:onClick de « Voir le détail » (B7) et des indicateurs. */
    public void ouvrirTableauDeBord(View v) {
        ouvrir(StatsActivity.class, null, null);
    }

    /** android:onClick de l'icône « Mon profil ». */
    public void ouvrirProfil(View v) {
        ouvrir(StaffProfileActivity.class, null, null);
    }

    /** android:onClick de l'icône de déconnexion. */
    public void seDeconnecter(View v) {
        final Runnable quitter = () -> {
            staffSession.logout();
            Intent i = new Intent(this, WelcomeActivity.class);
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
