package com.example.chifaa.backoffice;

/**
 * Droits de chaque rôle (section 2 du cahier des charges) :
 * chaque rôle ne voit QUE les données dont il a besoin, et chaque contenu a son propriétaire.
 * L'administrateur (rôle ajouté par le projet) gère les comptes de l'équipe, le jeu de données
 * fictif et supervise par les indicateurs agrégés (B7) ; il n'accède à aucun contenu,
 * aucune alerte, aucune demande, ni au journal d'accès, ni aux identités.
 * Même matrice que server/src/lib/rights.js (le serveur la revérifie à chaque requête).
 */
public final class StaffRoles {

    private StaffRoles() { }

    public static final String DATA_STEWARD = "Data steward";
    public static final String CLINICAL_REVIEWER = "Clinical reviewer";
    public static final String SAFETY_REVIEWER = "Safety reviewer";
    public static final String CONTENT_TEAM = "Content team";
    public static final String ADMIN = "Admin";

    /** Ordre d'affichage (même ordre que R.array.staff_roles et AppConstants.STAFF_ROLES). */
    public static final String[] ALL = {DATA_STEWARD, CLINICAL_REVIEWER, SAFETY_REVIEWER, CONTENT_TEAM, ADMIN};

    /** Préfixe du code de chaque rôle : DS-01, CR-01, SR-01, CT-01, AD-01. */
    public static String prefix(String role) {
        switch (role) {
            case DATA_STEWARD:      return "DS";
            case CLINICAL_REVIEWER: return "CR";
            case SAFETY_REVIEWER:   return "SR";
            case CONTENT_TEAM:      return "CT";
            default:                return "AD";
        }
    }

    /** B2 : voir la liste des fiches (relecteurs et équipe contenu). */
    public static boolean canSeeContent(String role) {
        return CLINICAL_REVIEWER.equals(role) || CONTENT_TEAM.equals(role);
    }

    /** B2 : créer et modifier des brouillons. */
    public static boolean canEditContent(String role) {
        return CONTENT_TEAM.equals(role);
    }

    /** B2 : approuver ou retirer une fiche (relecture clinique). */
    public static boolean canReviewContent(String role) {
        return CLINICAL_REVIEWER.equals(role);
    }

    /** B3 : file des événements de sécurité. */
    public static boolean canHandleSafety(String role) {
        return SAFETY_REVIEWER.equals(role);
    }

    /** B4 : gestion de l'annuaire. */
    public static boolean canManageDirectory(String role) {
        return CONTENT_TEAM.equals(role);
    }

    /** B5 : demandes des utilisatrices (accès, correction, suppression). */
    public static boolean canHandleRequests(String role) {
        return DATA_STEWARD.equals(role);
    }

    /** B6 : journal d'accès (responsable des données). */
    public static boolean canSeeAccessLog(String role) {
        return DATA_STEWARD.equals(role);
    }

    /** B7 : tableau de bord agrégé (supervision ; aucun chiffre pour un groupe de moins de 5). */
    public static boolean canSeeStats(String role) {
        return ADMIN.equals(role) || DATA_STEWARD.equals(role);
    }

    /** Section 2 — relecteur clinique : « évaluation des réponses » du compagnon. */
    public static boolean canReviewAnswers(String role) {
        return CLINICAL_REVIEWER.equals(role);
    }

    /** Section 2 — équipe contenu : « modules du jeu ». */
    public static boolean canManageGame(String role) {
        return CONTENT_TEAM.equals(role);
    }

    /** Section 2 — responsable des données : « consentements » (registre, sans contenu de santé). */
    public static boolean canSeeConsents(String role) {
        return DATA_STEWARD.equals(role);
    }

    /**
     * Section 2 — responsable des données : « identités » (téléphone déchiffré).
     * Moindre privilège : le responsable des données SEUL, pas l'administrateur ;
     * chaque consultation exige un motif et est journalisée.
     */
    public static boolean canSeeIdentities(String role) {
        return DATA_STEWARD.equals(role);
    }

    /** B1 : gestion des comptes du personnel. */
    public static boolean canManageAccounts(String role) {
        return ADMIN.equals(role);
    }

    /**
     * Nom du module « fiches » selon ce que le rôle y fait :
     * l'équipe contenu RÉDIGE, le relecteur clinique VALIDE (séparation des tâches).
     */
    public static int contentTitle(String role) {
        if (CONTENT_TEAM.equals(role)) return com.example.chifaa.R.string.bo_tile_content_write;
        return com.example.chifaa.R.string.bo_tile_content;
    }

    public static int contentSubtitle(String role) {
        if (CONTENT_TEAM.equals(role)) return com.example.chifaa.R.string.bo_tile_content_write_sub;
        return com.example.chifaa.R.string.bo_tile_content_sub;
    }
}
