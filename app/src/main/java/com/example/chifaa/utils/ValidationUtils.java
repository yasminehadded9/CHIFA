package com.example.chifaa.utils;

import java.util.regex.Pattern;

/**
 * Contrôle de saisie centralisé (Java pur, testé dans ValidationUtilsTest).
 *
 * Chaque méthode renvoie un code d'erreur (enum) et non un texte :
 * l'écran choisit ensuite le message dans strings.xml (traduisible).
 */
public final class ValidationUtils {

    private ValidationUtils() { }

    // =========================================================== Téléphone
    public enum PhoneResult { OK, EMPTY, INVALID_CHARS, WRONG_LENGTH, BAD_PREFIX }

    /** Premiers chiffres possibles d'un numéro tunisien (mobiles et fixes). */
    private static final String VALID_FIRST_DIGITS = "234579";

    /**
     * Normalise un numéro saisi : retire espaces, tirets, points, parenthèses
     * et l'indicatif +216 / 00216. "+216 98 123 456" -> "98123456".
     */
    public static String normalizePhone(String raw) {
        if (raw == null) return "";
        String s = raw.replaceAll("[\\s\\-.()]", "");
        if (s.startsWith("+216")) {
            s = s.substring(4);
        } else if (s.startsWith("00216")) {
            s = s.substring(5);
        }
        return s;
    }

    public static PhoneResult validatePhone(String raw) {
        String phone = normalizePhone(raw);
        if (phone.isEmpty()) return PhoneResult.EMPTY;
        if (!phone.matches("\\d+")) return PhoneResult.INVALID_CHARS;
        if (phone.length() != 8) return PhoneResult.WRONG_LENGTH;
        if (VALID_FIRST_DIGITS.indexOf(phone.charAt(0)) < 0) return PhoneResult.BAD_PREFIX;
        return PhoneResult.OK;
    }

    /** "98123456" -> "98 123 456" (affichage). */
    public static String formatPhone(String phone8) {
        if (phone8 == null || phone8.length() != 8) return phone8;
        return phone8.substring(0, 2) + " " + phone8.substring(2, 5) + " " + phone8.substring(5);
    }

    // ============================================================ Surnom
    public enum NameResult { OK, EMPTY_OPTIONAL, TOO_SHORT, TOO_LONG, INVALID_CHARS }

    public static final int NAME_MIN = 2;
    public static final int NAME_MAX = 30;

    /** Lettres (toutes langues, accents, arabe), espaces, tirets, apostrophes. */
    private static final Pattern NAME_PATTERN = Pattern.compile("^\\p{L}[\\p{L} '\\-]*$");

    /** Le surnom est facultatif : une saisie vide est acceptée. */
    public static NameResult validateDisplayName(String raw) {
        String name = raw == null ? "" : raw.trim().replaceAll("\\s+", " ");
        if (name.isEmpty()) return NameResult.EMPTY_OPTIONAL;
        if (name.length() < NAME_MIN) return NameResult.TOO_SHORT;
        if (name.length() > NAME_MAX) return NameResult.TOO_LONG;
        if (!NAME_PATTERN.matcher(name).matches()) return NameResult.INVALID_CHARS;
        return NameResult.OK;
    }

    // ======================================================= Code SMS (OTP)
    public enum OtpResult { OK, EMPTY, WRONG_FORMAT }

    public static final int OTP_LENGTH = 6;

    public static OtpResult validateOtpFormat(String raw) {
        String code = raw == null ? "" : raw.trim();
        if (code.isEmpty()) return OtpResult.EMPTY;
        if (code.length() != OTP_LENGTH || !code.matches("\\d+")) return OtpResult.WRONG_FORMAT;
        return OtpResult.OK;
    }

    // ================================================ Année du diagnostic (M3)
    public enum YearResult { OK, EMPTY, NOT_A_NUMBER, OUT_OF_RANGE }

    public static final int MIN_DIAGNOSIS_YEAR = 1950;

    public static YearResult validateDiagnosisYear(String raw, int currentYear) {
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty()) return YearResult.EMPTY;
        if (!s.matches("\\d{4}")) return YearResult.NOT_A_NUMBER;
        int year = Integer.parseInt(s);
        if (year < MIN_DIAGNOSIS_YEAR || year > currentYear) return YearResult.OUT_OF_RANGE;
        return YearResult.OK;
    }

    /**
     * Cohérence entre l'année et l'ancienneté déclarées (tolérance d'un an,
     * car l'utilisatrice ne connaît pas toujours le mois exact).
     * @param band code AppConstants.DIAGNOSIS_BANDS, ou null si non renseigné
     */
    public static boolean isYearConsistentWithBand(int year, String band, int currentYear) {
        if (band == null) return true;
        int years = currentYear - year;
        switch (band) {
            case "<1 yr":   return years <= 1;
            case "1–2 yrs": return years <= 3;
            case "3–5 yrs": return years >= 2 && years <= 6;
            case ">5 yrs":  return years >= 5;
            default:        return true;
        }
    }

    // =================================================== Date d'un bilan (M3)
    public enum DateResult { OK, EMPTY, INVALID, FUTURE, TOO_OLD }

    /** Un bilan ne peut pas être daté dans le futur, ni de plus d'un an. */
    public static DateResult validateCheckinDate(String isoDate, java.time.LocalDate today) {
        if (isoDate == null || isoDate.trim().isEmpty()) return DateResult.EMPTY;
        java.time.LocalDate date;
        try {
            date = java.time.LocalDate.parse(isoDate.trim());
        } catch (Exception e) {
            return DateResult.INVALID;
        }
        if (date.isAfter(today)) return DateResult.FUTURE;
        if (date.isBefore(today.minusYears(1))) return DateResult.TOO_OLD;
        return DateResult.OK;
    }

    // ================================================== Recherche (M4)
    public static final int SEARCH_MIN = 2;

    /** Vrai si le mot-clé est assez long pour lancer une recherche (vide = pas de filtre). */
    public static boolean isSearchUsable(String raw) {
        String s = raw == null ? "" : raw.trim();
        return s.isEmpty() || s.length() >= SEARCH_MIN;
    }

    // ===================================================== Annuaire (M6)
    public static final int VERIFICATION_MAX_MONTHS = 12;

    /** Vrai si la fiche n'a pas été vérifiée depuis plus de 12 mois (ou date invalide). */
    public static boolean isVerificationOutdated(String verifiedIso, java.time.LocalDate today) {
        try {
            java.time.LocalDate verified = java.time.LocalDate.parse(verifiedIso);
            return verified.isBefore(today.minusMonths(VERIFICATION_MAX_MONTHS));
        } catch (Exception e) {
            return true;
        }
    }

    /**
     * Numéro à composer pour l'intent ACTION_DIAL : "98123456" -> "+21698123456".
     * Renvoie null si le numéro est absent ou invalide (le bouton d'appel est alors désactivé).
     */
    public static String toDialNumber(String rawPhone) {
        if (validatePhone(rawPhone) != PhoneResult.OK) return null;
        return "+216" + normalizePhone(rawPhone);
    }

    // ================================================= Mes données (M7)
    public enum ConfirmResult { OK, EMPTY, WRONG }

    /**
     * Mot de confirmation d'une action grave (ex. "SUPPRIMER") :
     * espaces autour et majuscules/minuscules ignorés.
     */
    public static ConfirmResult checkConfirmWord(String typed, String expected) {
        String s = typed == null ? "" : typed.trim();
        if (s.isEmpty()) return ConfirmResult.EMPTY;
        return s.equalsIgnoreCase(expected.trim()) ? ConfirmResult.OK : ConfirmResult.WRONG;
    }

    // =================================================== Enquête (M9)
    public static final int COMMENT_MAX = 500;

    public enum CommentResult { OK, TOO_LONG, OTHER_NEEDS_DETAIL }

    /** La note de satisfaction est obligatoire, entre 1 et 5. */
    public static boolean isValidSatisfaction(int rating) {
        return rating >= 1 && rating <= 5;
    }

    /**
     * Commentaire libre : facultatif, 500 caractères maximum ;
     * OBLIGATOIRE si le besoin "Autre" est coché (il faut préciser lequel).
     */
    public static CommentResult validateSurveyComment(String comment, boolean otherNeedSelected) {
        String c = comment == null ? "" : comment.trim();
        if (c.length() > COMMENT_MAX) return CommentResult.TOO_LONG;
        if (otherNeedSelected && c.isEmpty()) return CommentResult.OTHER_NEEDS_DETAIL;
        return CommentResult.OK;
    }

    // =============================================== Back-office (B1, B2)
    public enum LoginResult { OK, EMPTY, TOO_SHORT, INVALID_CHARS }

    /** Identifiant du personnel : 3 à 30 caractères, minuscules, chiffres, point, tiret, souligné. */
    public static LoginResult validateStaffLogin(String raw) {
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty()) return LoginResult.EMPTY;
        if (s.length() < 3) return LoginResult.TOO_SHORT;
        if (!s.matches("[a-z0-9._-]{3,30}")) return LoginResult.INVALID_CHARS;
        return LoginResult.OK;
    }

    public enum PasswordResult { OK, EMPTY, TOO_SHORT, TOO_LONG, NO_UPPER, NO_LOWER, NO_DIGIT, MISMATCH }

    public static final int PASSWORD_MIN = 10;
    /** Limite de bcrypt (72 octets), appliquée aussi par le serveur. */
    public static final int PASSWORD_MAX_BYTES = 72;

    /** Mot de passe fort : 10 caractères (72 octets au plus), une majuscule, une minuscule, un chiffre, confirmation identique. */
    public static PasswordResult validateStaffPassword(String password, String confirmation) {
        String p = password == null ? "" : password;
        if (p.isEmpty()) return PasswordResult.EMPTY;
        if (p.length() < PASSWORD_MIN) return PasswordResult.TOO_SHORT;
        // bcrypt ignore tout ce qui dépasse 72 octets (les lettres accentuées comptent double)
        if (p.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > PASSWORD_MAX_BYTES) return PasswordResult.TOO_LONG;
        if (!p.matches("(?s).*[A-Z].*")) return PasswordResult.NO_UPPER;
        if (!p.matches("(?s).*[a-z].*")) return PasswordResult.NO_LOWER;
        if (!p.matches("(?s).*\\d.*")) return PasswordResult.NO_DIGIT;
        if (confirmation != null && !p.equals(confirmation)) return PasswordResult.MISMATCH;
        return PasswordResult.OK;
    }

    public enum TextResult { OK, EMPTY, TOO_SHORT, TOO_LONG }

    /** Longueur d'un champ texte obligatoire (titre, texte d'une fiche…). */
    public static TextResult validateText(String raw, int min, int max) {
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty()) return TextResult.EMPTY;
        if (s.length() < min) return TextResult.TOO_SHORT;
        if (s.length() > max) return TextResult.TOO_LONG;
        return TextResult.OK;
    }

    public enum ExpiryResult { OK, EMPTY, NOT_AFTER_REVIEW, TOO_FAR }

    public static final int EXPIRY_MAX_YEARS = 3;

    /** Date de nouvelle revue : après la date de revue, et au plus 3 ans plus tard. */
    public static ExpiryResult validateExpiry(String expiryIso, java.time.LocalDate reviewDate) {
        if (expiryIso == null || expiryIso.trim().isEmpty()) return ExpiryResult.EMPTY;
        java.time.LocalDate expiry;
        try {
            expiry = java.time.LocalDate.parse(expiryIso.trim());
        } catch (Exception e) {
            return ExpiryResult.EMPTY;
        }
        if (!expiry.isAfter(reviewDate)) return ExpiryResult.NOT_AFTER_REVIEW;
        if (expiry.isAfter(reviewDate.plusYears(EXPIRY_MAX_YEARS))) return ExpiryResult.TOO_FAR;
        return ExpiryResult.OK;
    }

    /** Version suivante d'une fiche modifiée : "v1.0" -> "v1.1", "v1.9" -> "v1.10". */
    public static String nextMinorVersion(String version) {
        if (version != null && version.matches("v\\d+\\.\\d+")) {
            String[] parts = version.substring(1).split("\\.");
            return "v" + parts[0] + "." + (Integer.parseInt(parts[1]) + 1);
        }
        return "v1.0";
    }

    // ============================================== Back-office : annuaire (B4)
    public static final int ORG_NAME_MIN = 3, ORG_NAME_MAX = 200, ADDRESS_MAX = 300;

    /** Téléphone d'un service : facultatif, mais s'il est saisi il doit être un numéro tunisien valide. */
    public static PhoneResult validateOptionalPhone(String raw) {
        PhoneResult r = validatePhone(raw);
        return r == PhoneResult.EMPTY ? PhoneResult.OK : r;
    }

    /**
     * Date de vérification d'un service : pas dans le futur, et pas plus vieille que 12 mois
     * (sinon le service serait signalé "à vérifier" dès son enregistrement).
     */
    public static DateResult validateVerificationDate(String isoDate, java.time.LocalDate today) {
        if (isoDate == null || isoDate.trim().isEmpty()) return DateResult.EMPTY;
        java.time.LocalDate date;
        try {
            date = java.time.LocalDate.parse(isoDate.trim());
        } catch (Exception e) {
            return DateResult.INVALID;
        }
        if (date.isAfter(today)) return DateResult.FUTURE;
        if (date.isBefore(today.minusMonths(VERIFICATION_MAX_MONTHS))) return DateResult.TOO_OLD;
        return DateResult.OK;
    }

    /** Numéro suivant d'un service : "ORG-030" -> "ORG-031" (null si la limite ORG-999 est atteinte). */
    public static String nextOrgId(int currentMax) {
        int next = currentMax + 1;
        return next > 999 ? null : String.format(java.util.Locale.US, "ORG-%03d", next);
    }

    // ============================================== v5 : humeur, journal, rendez-vous
    public static final int JOURNAL_MIN = 3, JOURNAL_MAX = 1000, APPOINTMENT_LABEL_MAX = 60;
    public static final int APPOINTMENT_MAX_DAYS = 730;

    /** Humeur valide : 1 (très mal) à 5 (très bien). */
    public static boolean isValidMood(int mood) {
        return mood >= 1 && mood <= 5;
    }

    /** Intensité d'un effet : 0 (absent) à 3 (fort). */
    public static boolean isValidIntensity(int level) {
        return level >= 0 && level <= 3;
    }

    public enum AppointmentResult { OK, EMPTY, PAST, TOO_FAR, LABEL_TOO_LONG }

    /**
     * Prochain rendez-vous : date et heure obligatoires, dans le futur, à moins de 2 ans ;
     * intitulé facultatif, 60 caractères maximum.
     * @param when  heure locale "yyyy-MM-ddTHH:mm"
     * @param now   maintenant (heure locale)
     */
    public static AppointmentResult validateAppointment(String when, String label, java.time.LocalDateTime now) {
        if (when == null || when.trim().isEmpty()) return AppointmentResult.EMPTY;
        java.time.LocalDateTime at;
        try {
            at = java.time.LocalDateTime.parse(when.trim());
        } catch (Exception e) {
            return AppointmentResult.EMPTY;
        }
        if (!at.isAfter(now)) return AppointmentResult.PAST;
        if (at.isAfter(now.plusDays(APPOINTMENT_MAX_DAYS))) return AppointmentResult.TOO_FAR;
        if (label != null && label.trim().length() > APPOINTMENT_LABEL_MAX) return AppointmentResult.LABEL_TOO_LONG;
        return AppointmentResult.OK;
    }

    // ===================================================== Listes fermées
    /** Vrai si l'index choisi dans une liste déroulante est valide. */
    public static boolean isValidChoice(int index, String[] values) {
        return index >= 0 && index < values.length;
    }
}
