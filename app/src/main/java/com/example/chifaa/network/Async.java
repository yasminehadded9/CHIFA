package com.example.chifaa.network;

import android.app.Activity;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import com.example.chifaa.R;
import com.example.chifaa.activities.WelcomeActivity;
import com.example.chifaa.backoffice.StaffBaseActivity;
import com.example.chifaa.backoffice.StaffLoginActivity;
import com.example.chifaa.backoffice.StaffSession;
import com.example.chifaa.utils.SessionManager;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Appels à l'API HORS du fil d'affichage (Android interdit le réseau sur le fil principal),
 * puis retour du résultat sur ce fil.
 *
 *   Async.run(this, () -> dao.getCheckins(), checkins -> afficher(checkins));
 *
 * Erreurs : sans gestionnaire particulier, un message clair s'affiche ; une session expirée
 * renvoie vers la connexion (utilisatrice ou équipe). Rien n'est appelé si l'écran est fermé.
 */
public final class Async {

    public interface Task<T> { T run() throws Exception; }
    public interface Ui<T> { void accept(T value); }
    /** Retourner true si l'erreur a été traitée (sinon : traitement par défaut). */
    public interface OnError { boolean handle(ApiException e); }
    public interface Action { void run() throws Exception; }

    private static final ExecutorService POOL = Executors.newFixedThreadPool(4);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** Appels en cours (y compris l'affichage du résultat) : utilisé par les tests d'interface. */
    private static final AtomicInteger RUNNING = new AtomicInteger();

    private Async() { }

    private static volatile Runnable idleListener;

    /** Vrai quand aucun appel n'est en cours (IdlingResource des tests Espresso). */
    public static boolean isIdle() {
        return RUNNING.get() == 0;
    }

    /** Prévenu quand le dernier appel en cours se termine (tests Espresso). */
    public static void setIdleListener(Runnable listener) {
        idleListener = listener;
    }

    private static void done() {
        if (RUNNING.decrementAndGet() == 0) {
            Runnable l = idleListener;
            if (l != null) l.run();
        }
    }

    public static <T> void run(Activity a, Task<T> task, Ui<T> onOk) {
        run(a, task, onOk, null);
    }

    public static <T> void run(final Activity a, final Task<T> task, final Ui<T> onOk, final OnError onError) {
        RUNNING.incrementAndGet();
        POOL.execute(() -> {
            try {
                final T value = task.run();
                MAIN.post(() -> {
                    try {
                        if (alive(a) && onOk != null) onOk.accept(value);
                    } finally {
                        done();
                    }
                });
            } catch (Throwable t) {
                final ApiException e = ApiException.wrap(t);
                MAIN.post(() -> {
                    try {
                        if (!alive(a)) return;
                        if (onError != null && onError.handle(e)) return;
                        showError(a, e);
                    } finally {
                        done();
                    }
                });
            }
        });
    }

    /** Action sans résultat (enregistrer, supprimer…). */
    public static void exec(Activity a, Action action, Runnable onOk) {
        run(a, () -> {
            action.run();
            return Boolean.TRUE;
        }, v -> {
            if (onOk != null) onOk.run();
        }, null);
    }

    public static void exec(Activity a, Action action, Runnable onOk, OnError onError) {
        run(a, () -> {
            action.run();
            return Boolean.TRUE;
        }, v -> {
            if (onOk != null) onOk.run();
        }, onError);
    }

    /** Tâche de fond sans écran (synchronisation…). Les erreurs sont ignorées. */
    public static void background(Runnable r) {
        POOL.execute(() -> {
            try {
                r.run();
            } catch (Throwable ignored) {
                // pas de réseau : on réessaiera au retour du réseau
            }
        });
    }

    private static boolean alive(Activity a) {
        return a != null && !a.isFinishing() && !a.isDestroyed();
    }

    /** Affichage par défaut d'une erreur. */
    public static void showError(Activity a, ApiException e) {
        if (e.isSessionExpired()) {
            boolean staff = a instanceof StaffBaseActivity || a instanceof StaffLoginActivity;
            if (staff) {
                new StaffSession(a).logout();
                TokenStore.clear(a, TokenStore.Account.STAFF);
                Toast.makeText(a, R.string.bo_session_expired, Toast.LENGTH_LONG).show();
                Intent i = new Intent(a, StaffLoginActivity.class);
                i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                a.startActivity(i);
            } else {
                new SessionManager(a).logout();
                Toast.makeText(a, R.string.api_session_expired, Toast.LENGTH_LONG).show();
                Intent i = new Intent(a, WelcomeActivity.class);
                i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                a.startActivity(i);
            }
            a.finish();
            return;
        }
        Toast.makeText(a, message(a, e), Toast.LENGTH_LONG).show();
    }

    /** Message lisible pour une erreur de l'API. */
    public static String message(Activity a, ApiException e) {
        if (e.is(ApiException.CERTIFICATE_MISSING)) return a.getString(R.string.api_certificate_missing);
        if (e.isNetwork()) return a.getString(R.string.api_unreachable);
        if (e.status == 403 && e.is("insufficient_role")) return a.getString(R.string.bo_not_allowed);
        if (e.status == 403 && e.is("health_consent_required")) return a.getString(R.string.api_health_consent_required);
        if (e.status == 429) return a.getString(R.string.api_too_many);
        if (e.status >= 500 || e.status < 0) return a.getString(R.string.error_generic);
        String m = e.getMessage();
        return m == null || m.isEmpty() ? a.getString(R.string.error_generic) : m;
    }
}
