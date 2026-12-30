package com.example.chifaa.backoffice;

import android.content.Context;
import android.widget.AutoCompleteTextView;

import com.example.chifaa.R;
import com.example.chifaa.database.KbAdminDao;
import com.example.chifaa.utils.AppConstants;
import com.example.chifaa.utils.ValidationUtils;
import com.google.android.material.textfield.TextInputLayout;

/** Petits outils d'interface partagés par les écrans du back-office. */
public final class BoUi {

    private BoUi() { }

    /** Index du libellé choisi dans une liste déroulante (-1 si rien). */
    public static int selectedIndex(Context ctx, AutoCompleteTextView view, int arrayRes) {
        String text = view.getText() == null ? "" : view.getText().toString();
        String[] labels = ctx.getResources().getStringArray(arrayRes);
        for (int i = 0; i < labels.length; i++) {
            if (labels[i].equals(text)) return i;
        }
        return -1;
    }

    /** Code stocké correspondant au choix (null si rien). */
    public static String selectedCode(Context ctx, AutoCompleteTextView view, int arrayRes, String[] codes) {
        int i = selectedIndex(ctx, view, arrayRes);
        return ValidationUtils.isValidChoice(i, codes) ? codes[i] : null;
    }

    /** Pré-sélectionne le libellé d'un code. */
    public static void select(Context ctx, AutoCompleteTextView view, int arrayRes, String[] codes, String code) {
        int i = AppConstants.indexOf(codes, code);
        String[] labels = ctx.getResources().getStringArray(arrayRes);
        if (i >= 0 && i < labels.length) view.setText(labels[i], false);
    }

    /** Message d'erreur d'un identifiant (null si correct). */
    public static String loginError(Context ctx, ValidationUtils.LoginResult r) {
        switch (r) {
            case EMPTY:     return ctx.getString(R.string.error_login_empty);
            case TOO_SHORT: return ctx.getString(R.string.error_login_short);
            case INVALID_CHARS: return ctx.getString(R.string.error_login_chars);
            default:        return null;
        }
    }

    /** Message d'erreur d'un mot de passe : le champ concerné est 'password' ou 'confirm'. */
    public static String passwordError(Context ctx, ValidationUtils.PasswordResult r) {
        switch (r) {
            case EMPTY:     return ctx.getString(R.string.error_password_empty);
            case TOO_SHORT: return ctx.getString(R.string.error_password_short);
            case TOO_LONG:  return ctx.getString(R.string.error_password_long);
            case NO_UPPER:  return ctx.getString(R.string.error_password_upper);
            case NO_LOWER:  return ctx.getString(R.string.error_password_lower);
            case NO_DIGIT:  return ctx.getString(R.string.error_password_digit);
            case MISMATCH:  return ctx.getString(R.string.error_password_mismatch);
            default:        return null;
        }
    }

    /** Affiche l'erreur de mot de passe sous le bon champ. Renvoie false si erreur. */
    public static boolean showPasswordResult(Context ctx, ValidationUtils.PasswordResult r,
                                             TextInputLayout tilPassword, TextInputLayout tilConfirm) {
        if (r == ValidationUtils.PasswordResult.OK) return true;
        TextInputLayout target = r == ValidationUtils.PasswordResult.MISMATCH ? tilConfirm : tilPassword;
        target.setError(passwordError(ctx, r));
        return false;
    }

    /** Couleurs du badge de statut d'une fiche : {texte, fond}. */
    public static int[] statusColors(String status) {
        if (KbAdminDao.DRAFT.equals(status)) return new int[]{R.color.state_warning, R.color.state_warning_soft};
        if (AppConstants.APPROVED.equals(status)) return new int[]{R.color.state_success, R.color.state_success_soft};
        return new int[]{R.color.text_secondary, R.color.surface_variant};
    }

    /** Durée lisible : "45 min", "2 h 10 min", "3 j 4 h". */
    public static String duration(Context ctx, long minutes) {
        if (minutes < 0) return "—";
        long[] p = SafetyRules.split(minutes);
        if (p[0] > 0) return ctx.getString(R.string.bo_duration_d_fmt, (int) p[0], (int) p[1]);
        if (p[1] > 0) return ctx.getString(R.string.bo_duration_h_fmt, (int) p[1], (int) p[2]);
        return ctx.getString(R.string.bo_duration_min_fmt, (int) p[2]);
    }

    /** Couleurs de la gravité : {texte, fond}. */
    public static int[] severityColors(String severity) {
        switch (SafetyRules.severityRank(severity)) {
            case 0:  return new int[]{R.color.white, R.color.state_error};
            case 1:  return new int[]{R.color.state_error, R.color.state_error_soft};
            case 2:  return new int[]{R.color.state_warning, R.color.state_warning_soft};
            default: return new int[]{R.color.text_secondary, R.color.surface_variant};
        }
    }

    /** Couleurs du statut d'une alerte : {texte, fond}. */
    public static int[] eventStatusColors(String status) {
        if (SafetyRules.OPEN.equals(status)) return new int[]{R.color.state_error, R.color.state_error_soft};
        if (SafetyRules.IN_PROGRESS.equals(status)) return new int[]{R.color.state_warning, R.color.state_warning_soft};
        if (SafetyRules.RESOLVED.equals(status)) return new int[]{R.color.state_success, R.color.state_success_soft};
        return new int[]{R.color.text_secondary, R.color.surface_variant};
    }

    /** Applique un badge arrondi coloré à un TextView. */
    public static void badge(android.widget.TextView tv, int[] colors) {
        Context ctx = tv.getContext();
        tv.setTextColor(androidx.core.content.ContextCompat.getColor(ctx, colors[0]));
        tv.setBackgroundResource(R.drawable.bg_badge_optional);
        tv.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                androidx.core.content.ContextCompat.getColor(ctx, colors[1])));
    }

    /** Couleurs d'une action du journal : {texte, fond}. */
    public static int[] logActionColors(String action) {
        if ("Delete".equals(action)) return new int[]{R.color.state_error, R.color.state_error_soft};
        if ("Export".equals(action)) return new int[]{R.color.state_warning, R.color.state_warning_soft};
        if ("Edit".equals(action)) return new int[]{R.color.brand_plum, R.color.brand_rose_soft};
        return new int[]{R.color.brand_teal, R.color.brand_teal_soft};
    }
}
