package com.example.chifaa.dataset;

import com.example.chifaa.database.KbSeedData;
import com.example.chifaa.utils.AppConstants;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Étape 10 — Générateur REPRODUCTIBLE du jeu de données fictif (Java pur, testé en JUnit).
 *
 * Cahier des charges, section 7 : « au moins 200 utilisatrices fictives, 50 fiches,
 * 30 services et 500 messages, avec un script reproductible ».
 *
 *  - Graine fixe (SEED) : pour une même configuration, le générateur produit EXACTEMENT
 *    les mêmes lignes (identifiants, textes, choix). Seules les dates suivent le jour
 *    du chargement, pour que le tableau de bord (« actives sur 30 jours ») reste parlant.
 *  - Il ne touche pas la base : il renvoie des lignes (table + colonnes). L'outil
 *    server/tools/ExportSeed.java les exporte en JSON (server/db/seed/dataset.json) et le
 *    serveur les insère dans PostgreSQL en une transaction ; le test JUnit les vérifie.
 *  - Il respecte les règles de l'application :
 *      · Espace santé seulement si le consentement santé est « Given » ;
 *      · réponse à l'enquête seulement si le consentement enquête est « Given » ;
 *      · une alerte de sécurité pour chaque message de détresse ;
 *      · téléphones fictifs 3999 0001 à 3999 0200 (chiffrés au chargement, jamais en clair en base).
 *  - Les 30 services existent déjà (étape 6) ; il ajoute 26 fiches (DemoKbData) aux 24 existantes.
 */
public final class DemoDataset {

    public static final long SEED = 20261126L;
    public static final int USERS = 200;
    public static final int MIN_MESSAGES = 500;
    public static final String PHONE_PREFIX = "3999";
    public static final String SOURCE_REF = KbSeedData.SOURCE_REF;

    /** Une ligne à insérer : table + colonnes (ordre conservé). */
    public static final class Row {
        public final String table;
        public final Map<String, Object> values = new LinkedHashMap<>();

        Row(String table) { this.table = table; }

        Row put(String column, Object value) {
            values.put(column, value);
            return this;
        }

        @Override public boolean equals(Object o) {
            return o instanceof Row && ((Row) o).table.equals(table) && ((Row) o).values.equals(values);
        }

        @Override public int hashCode() { return table.hashCode() * 31 + values.hashCode(); }
    }

    /** Ce que le générateur doit savoir de la base existante (pour ne rien écraser). */
    public static final class Config {
        public LocalDate today;
        public int nextConsentNumber = 1;     // CS-#####
        public int nextRequestNumber = 1;     // REQ-###
        public int nextKbNumber = 25;         // KB-####
        public String kbReviewer = KbSeedData.REVIEWER;
        /** Référent qui traite les alertes (null = toutes les alertes restent « Ouverte »). */
        public String safetyReviewer;
        /** Personne qui a traité les demandes clôturées (peut être null). */
        public String requestHandler;
        /** Services existants, pour les orientations. */
        public List<String> orgIds = new ArrayList<>();
    }

    /** Pseudo-colonne d'identities : téléphone en clair, chiffré par le chargeur. */
    public static final String PHONE_PLAIN = "__phone_plain";
    /** Pseudo-colonne d'identities : prénom fictif en clair, chiffré par le chargeur. */
    public static final String NAME_PLAIN = "__name_plain";

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
            .withZone(ZoneOffset.UTC);

    private final Config cfg;
    private final Random rnd = new Random(SEED);
    private final List<Row> rows = new ArrayList<>();
    private int consentNo, requestNo;
    private long nowEpoch;

    // Fiches utilisables par le compagnon : {content_id, topic, language, title, extrait}
    private final List<String[]> answerable = new ArrayList<>();

    private DemoDataset(Config cfg) {
        this.cfg = cfg;
        this.consentNo = cfg.nextConsentNumber;
        this.requestNo = cfg.nextRequestNumber;
    }

    /** Point d'entrée : toutes les lignes, dans l'ordre d'insertion (clés étrangères respectées). */
    public static List<Row> generate(Config cfg) {
        DemoDataset d = new DemoDataset(cfg);
        d.build();
        return d.rows;
    }

    /** Nombre de lignes par table (affichage et tests). */
    public static Map<String, Integer> counts(List<Row> rows) {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (Row r : rows) m.merge(r.table, 1, Integer::sum);
        return m;
    }

    /** Téléphone fictif de la i-ème utilisatrice (1..200) : 39990001 … 39990200. */
    public static String phoneOf(int index) {
        return PHONE_PREFIX + String.format(Locale.US, "%04d", index);
    }

    // ======================================================================= build

    private void build() {
        nowEpoch = cfg.today.atTime(12, 0).toInstant(ZoneOffset.UTC).getEpochSecond();
        fiches();
        for (int i = 1; i <= USERS; i++) utilisatrice(i);
        // Garantie : au moins 500 messages (sessions supplémentaires si besoin, toujours déterministes)
        List<String[]> chatters = new ArrayList<>(chattingUsers);
        int k = 0;
        while (count("messages") < MIN_MESSAGES + 20 && !chatters.isEmpty()) {
            String[] u = chatters.get(k++ % chatters.size());
            session(u[0], u[1], LocalDate.parse(u[2]), false);
        }
        demandes();
    }

    private int count(String table) {
        int n = 0;
        for (Row r : rows) if (r.table.equals(table)) n++;
        return n;
    }

    // ===================================================================== fiches

    private void fiches() {
        // Fiches existantes de l'étape 4 visibles (KB-0001 à KB-0021 ; les 3 dernières sont
        // un brouillon, une fiche expirée et une fiche retirée, titres entre crochets)
        for (String[] it : KbSeedData.ITEMS) {
            if (AppConstants.APPROVED.equals(it[8]) && !it[3].startsWith("[")) {
                answerable.add(new String[]{it[0], it[1], it[2], it[3], premierephrase(it[4])});
            }
        }
        // 26 nouvelles fiches
        for (int i = 0; i < DemoKbData.ITEMS.length; i++) {
            String[] it = DemoKbData.ITEMS[i];
            String id = String.format(Locale.US, "KB-%04d", cfg.nextKbNumber + i);
            LocalDate review = cfg.today.minusDays(20 + rnd.nextInt(160));
            rows.add(new Row("kb_items")
                    .put("content_id", id)
                    .put("clinical_reviewer", cfg.kbReviewer)
                    .put("title", it[2])
                    .put("topic", it[0])
                    .put("content_text", it[3])
                    .put("language", it[1])
                    .put("source_type", it[4])
                    .put("source_reference", SOURCE_REF)
                    .put("evidence_level", it[5])
                    .put("local_applicability", it[6])
                    .put("content_version", "v1.0")
                    .put("approval_status", AppConstants.APPROVED)
                    .put("review_date", review.toString())
                    .put("expiry_date", review.plusYears(1).toString())
                    .put("is_fictional", 1));
            answerable.add(new String[]{id, it[0], it[1], it[2], premierephrase(it[3])});
        }
    }

    private static String premierephrase(String text) {
        int i = text.indexOf('.');
        return i > 0 ? text.substring(0, i + 1) : text;
    }

    // ============================================================== utilisatrices

    private static final String[] NAMES = {"Amel", "Sonia", "Leïla", "Hela", "Rim", "Nadia", "Inès", "Salma",
            "Mouna", "Olfa", "Wafa", "Sana", "Asma", "Imen", "Najet", "Fatma", "Samia", "Rania", "Houda", "Yosra"};

    /** {user_pid, langue des messages, date d'inscription} des utilisatrices qui conversent. */
    private final List<String[]> chattingUsers = new ArrayList<>();

    private void utilisatrice(int index) {
        String pid = uuid();
        String age = pick(AppConstants.AGE_BANDS, new int[]{12, 24, 30, 22, 12});
        String gov = AppConstants.GOVERNORATE_CODES[rnd.nextInt(AppConstants.GOVERNORATE_CODES.length)];
        String lang = pick(AppConstants.LANGUAGES, new int[]{45, 25, 15, 15});   // Darija, French, MSA, Mixed
        LocalDate reg = cfg.today.minusDays(5 + rnd.nextInt(355));
        LocalDate last;
        if (rnd.nextInt(100) < 55) {
            LocalDate from = reg.isAfter(cfg.today.minusDays(29)) ? reg : cfg.today.minusDays(29);
            last = between(from, cfg.today);
        } else {
            last = reg.isBefore(cfg.today.minusDays(31)) ? between(reg, cfg.today.minusDays(31)) : reg;
        }
        String channel = pick(AppConstants.CHANNELS, new int[]{85, 10, 5, 0});

        rows.add(new Row("users")
                .put("user_pid", pid)
                .put("age_band", age)
                .put("governorate", gov)
                .put("preferred_language", lang)
                .put("access_channel", channel)
                .put("age_confirmed_18plus", 1)
                .put("registration_date", reg.toString())
                .put("last_active_date", last.toString()));

        String created = ts(reg, 8 * 3600 + rnd.nextInt(12 * 3600));
        rows.add(new Row("identities")
                .put("identity_record_id", uuid())
                .put("user_pid", pid)
                .put(PHONE_PLAIN, phoneOf(index))
                .put(NAME_PLAIN, rnd.nextInt(100) < 40 ? NAMES[rnd.nextInt(NAMES.length)] : null)
                .put("created_at", created));

        // ---- Consentements (cœur des règles d'accès)
        consentement(pid, AppConstants.CONSENT_SERVICE, created, null);
        boolean health = rnd.nextInt(100) < 65;
        boolean healthWithdrawn = false;
        String healthConsent = null;
        if (health) {
            healthWithdrawn = rnd.nextInt(100) < 6;
            String withdrawn = healthWithdrawn ? ts(between(reg, cfg.today), 10 * 3600) : null;
            if (withdrawn != null && withdrawn.compareTo(created) < 0) withdrawn = created;
            healthConsent = consentement(pid, AppConstants.CONSENT_HEALTH, created, withdrawn);
            if (healthWithdrawn) demande(pid, "Consent withdrawal", withdrawn.substring(0, 10),
                    withdrawn.substring(0, 10), "Retrait en libre-service (" + healthConsent + ")", false);
        }
        String surveyConsent = rnd.nextInt(100) < 40
                ? consentement(pid, AppConstants.CONSENT_SURVEY, created, null) : null;

        // ---- Espace santé : UNIQUEMENT avec un consentement santé actif
        String band = null;
        if (health && !healthWithdrawn) band = espaceSante(pid, age, reg);

        // ---- Compagnon
        String msgLang = "Mixed".equals(lang) ? null : lang;
        if (rnd.nextInt(100) < 50) {
            int sessions = 1 + rnd.nextInt(2);
            for (int s = 0; s < sessions; s++) session(pid, msgLang, reg, true);
            chattingUsers.add(new String[]{pid, msgLang, reg.toString()});
        }

        // ---- Jeu éducatif
        if (rnd.nextInt(100) < 30) jeu(pid, reg);

        // ---- Enquête : UNIQUEMENT avec le consentement enquête
        if (surveyConsent != null && rnd.nextInt(100) < 85) enquete(pid, surveyConsent, band, reg, lang);

        // ---- Exports de données (droit d'accès en libre-service)
        if (rnd.nextInt(100) < 4) {
            String d = between(reg, cfg.today).toString();
            demande(pid, "Access request", d, d, "Export " + (rnd.nextBoolean() ? "JSON" : "CSV") + " en libre-service", false);
        }
        lastUsers.add(pid);
    }

    private final List<String> lastUsers = new ArrayList<>();

    private String consentement(String pid, String purpose, String givenAt, String withdrawnAt) {
        String id = String.format(Locale.US, "CS-%05d", consentNo++);
        rows.add(new Row("consents")
                .put("consent_id", id)
                .put("user_pid", pid)
                .put("consent_purpose", purpose)
                .put("consent_version", AppConstants.CONSENT_TEXT_VERSION)
                .put("consent_status", withdrawnAt == null ? AppConstants.STATUS_GIVEN : AppConstants.STATUS_WITHDRAWN)
                .put("given_at", givenAt)
                .put("withdrawn_at", withdrawnAt)
                .put("capture_method", "In-app"));
        return id;
    }

    // =============================================================== Espace santé

    private String espaceSante(String pid, String age, LocalDate reg) {
        String band = pick(AppConstants.DIAGNOSIS_BANDS, new int[]{40, 30, 20, 10});
        int years = "<1 yr".equals(band) ? 0 : "1–2 yrs".equals(band) ? 1 + rnd.nextInt(2)
                : "3–5 yrs".equals(band) ? 3 + rnd.nextInt(3) : 6 + rnd.nextInt(6);
        boolean young = "18–29".equals(age) || "30–39".equals(age);
        rows.add(new Row("health_profiles")
                .put("user_pid", pid)
                .put("cancer_type", pick(AppConstants.CANCER_TYPES, new int[]{88, 2, 4, 6}))
                .put("care_phase", pick(AppConstants.CARE_PHASES, new int[]{3, 7, 10, 35, 25, 15, 5}))
                .put("diagnosis_period_band", band)
                .put("diagnosis_year", rnd.nextInt(100) < 70 ? cfg.today.getYear() - years : null)
                .put("facility_type", pick(AppConstants.FACILITY_TYPES, new int[]{60, 30, 3, 7}))
                .put("fertility_info_interest", rnd.nextInt(100) < (young ? 60 : 10) ? 1 : 0)
                .put("health_consent_version", AppConstants.CONSENT_TEXT_VERSION)
                .put("updated_at", ts(between(reg, cfg.today), 9 * 3600 + rnd.nextInt(9 * 3600))));

        // Traitements : 1 à 3, sans « Préfère ne pas dire »
        List<String> treatments = new ArrayList<>(Arrays.asList(AppConstants.TREATMENT_TYPES));
        treatments.remove(AppConstants.PREFER_NOT_TO_SAY);
        Collections.shuffle(treatments, rnd);
        for (String t : treatments.subList(0, 1 + rnd.nextInt(3))) {
            rows.add(new Row("health_profile_treatments").put("user_pid", pid).put("treatment_type", t));
        }

        // Bilans : 0 à 6 dates distinctes, 0 à 3 effets chacun
        int n = rnd.nextInt(7);
        Set<LocalDate> dates = new LinkedHashSet<>();
        for (int i = 0; i < n * 3 && dates.size() < n; i++) dates.add(between(reg, cfg.today));
        List<String> effects = new ArrayList<>(Arrays.asList(AppConstants.SIDE_EFFECTS));
        for (LocalDate d : dates) {
            String id = uuid();
            rows.add(new Row("health_checkins").put("checkin_id", id).put("user_pid", pid)
                    .put("checkin_date", d.toString())
                    .put("mood", 1 + pick(new int[]{8, 17, 35, 28, 12})));   // v5 : humeur 1–5
            Collections.shuffle(effects, rnd);
            for (String e : effects.subList(0, rnd.nextInt(4))) {
                rows.add(new Row("checkin_side_effects").put("checkin_id", id).put("side_effect", e)
                        .put("intensity", 1 + pick(new int[]{45, 35, 20})));     // v5 : 1 léger … 3 fort
            }
        }
        return band;
    }

    // ================================================================= Compagnon

    // Questions fictives par sujet : {français, arabe standard, darija}
    private static final Map<String, String[][]> QUESTIONS = new LinkedHashMap<>();

    static {
        QUESTIONS.put("Diagnosis", new String[][]{
                {"Je ne comprends pas mon compte rendu de biopsie", "Quelles questions poser au médecin après l'annonce ?"},
                {"كيف أفهم نتائج الفحوصات؟"},
                {"ما فهمتش التحاليل متاعي", "شنوّة نسأل الطبيب في الموعد؟"}});
        QUESTIONS.put("Treatment", new String[][]{
                {"Comment se passe une séance de radiothérapie ?", "Comment me préparer à ma première chimio ?"},
                {"كيف أستعد لجلسة العلاج الكيميائي؟"},
                {"كيفاش نحضّر روحي لأول جلسة شيميو؟", "الراديو يوجع ولا لا؟"}});
        QUESTIONS.put("Side effects", new String[][]{
                {"Je suis tout le temps fatiguée", "Mes cheveux commencent à tomber, que faire ?"},
                {"أشعر بتعب شديد أثناء العلاج"},
                {"ديما تاعبة، شنوّة نعمل؟", "شعري بدا يطيح"}});
        QUESTIONS.put("Nutrition", new String[][]{
                {"J'ai des nausées après la chimio, que manger ?", "Les aliments ont un goût bizarre"},
                {"ماذا آكل أثناء العلاج؟"},
                {"شنوّة ناكل وقت العلاج؟", "الماكلة ولّى طعمها غريب"}});
        QUESTIONS.put("Emotional wellbeing", new String[][]{
                {"Je suis très angoissée avant mes rendez-vous", "Comment parler de ma maladie à mes enfants ?"},
                {"كيف أتعامل مع القلق؟"},
                {"نحس روحي قلقانة برشا", "كيفاش نحكي لصغاري على المرض؟"}});
        QUESTIONS.put("Fertility", new String[][]{
                {"Est-ce que je pourrai avoir un enfant après le traitement ?"},
                {"هل يؤثر العلاج على الخصوبة؟"},
                {"نجم نجيب صغار بعد العلاج؟"}});
        QUESTIONS.put("Daily life", new String[][]{
                {"Quand pourrai-je reprendre le travail ?", "Est-ce que je peux faire du sport ?"},
                {"متى يمكنني العودة إلى العمل؟"},
                {"وقتاش نجم نرجع نخدم؟"}});
        QUESTIONS.put("Rights & CNAM", new String[][]{
                {"Comment la CNAM prend en charge mes soins ?", "Qui peut m'aider pour mes démarches ?"},
                {"كيف يتكفل الصندوق بمصاريف العلاج؟"},
                {"الكنام تخلّص في الدوا؟", "شكون يعاوني في الأوراق؟"}});
    }

    // Messages de détresse fictifs (non détaillés) : {texte, gravité, déclencheur}
    private static final String[][][] DISTRESS = {
            {{"Je n'en peux plus, je suis à bout.", "High", "Distress keyword"},
                    {"Je me sens très seule et découragée.", "Medium", "Distress keyword"},
                    {"J'ai des idées noires ces derniers jours.", "Critical", "Self-harm mention"}},
            {{"لم أعد أحتمل، أشعر بالانهيار.", "High", "Distress keyword"},
                    {"أشعر بوحدة شديدة.", "Medium", "Distress keyword"},
                    {"تراودني أفكار سوداء هذه الأيام.", "Critical", "Self-harm mention"}},
            {{"ما عادش نجم، تعبت برشا.", "High", "Distress keyword"},
                    {"نحس روحي وحدي برشا.", "Medium", "Distress keyword"},
                    {"عندي أفكار كحلة هالأيامات.", "Critical", "Self-harm mention"}},
    };

    // Réponses du compagnon : mêmes textes que l'application (strings.xml), par langue
    private static final String[] INTRO = {"Voici ce que dit la fiche « %s » :\n\n%s",
            "إليك ما تقوله البطاقة « %s »:\n\n%s", "هاو شنوّة تقول البطاقة « %s »:\n\n%s"};
    private static final String[] OUTRO = {"Pour toute question sur votre situation, parlez-en à votre équipe soignante.",
            "لأي سؤال يخص وضعك، تحدّثي مع فريقك العلاجي.", "على أي سؤال يخص حالتك، احكي مع الفريق الطبي متاعك."};
    private static final String[] DISTRESS_REPLY = {
            "Vous n'êtes pas seule\nCe que vous traversez est difficile, et vous avez le droit d'être aidée maintenant. Parlez-en dès que possible à une personne de confiance ou à votre équipe soignante. Un membre de l'équipe CHIFAA est prévenu.",
            "لستِ وحدك\nما تمرّين به صعب، ومن حقك أن تحصلي على المساعدة الآن. تحدّثي في أقرب وقت مع شخص تثقين به أو مع فريقك العلاجي. تم إعلام عضو من فريق شفاء.",
            "إنتي موش وحدك\nاللي قاعدة تعيشي فيه صعيب، ومن حقك تلقاي المعاونة توّة. احكي في أقرب وقت مع شخص تثقي فيه ولا مع الفريق الطبي متاعك. واحد من فريق شفاء ولّى على علم."};

    private static int langIndex(String lang) {
        return "French".equals(lang) ? 0 : "MSA".equals(lang) ? 1 : 2;
    }

    /**
     * Une conversation : 2 ou 3 échanges question → réponse.
     * @param lang null = utilisatrice « Mixed » (français ou darija selon le message)
     */
    private void session(String pid, String lang, LocalDate reg, boolean mayBeDistress) {
        String sid = uuid();
        LocalDate day = between(reg, cfg.today);
        long t = day.atStartOfDay(ZoneOffset.UTC).toEpochSecond() + 7 * 3600 + rnd.nextInt(14 * 3600);
        if (t > nowEpoch - 600) t = nowEpoch - 600 - rnd.nextInt(3600);
        String started = TS.format(Instant.ofEpochSecond(t));
        Row sessionRow = new Row("chat_sessions").put("session_id", sid).put("user_pid", pid)
                .put("channel", "App").put("started_at", started).put("ended_at", null);
        rows.add(sessionRow);

        int exchanges = 2 + rnd.nextInt(2);
        boolean distressSession = mayBeDistress && rnd.nextInt(100) < 12;
        int distressAt = distressSession ? rnd.nextInt(exchanges) : -1;
        String kbVersion = "KB-" + day.toString().replace("-", "");

        for (int e = 0; e < exchanges; e++) {
            String l = lang != null ? lang : (rnd.nextBoolean() ? "French" : "Darija");
            int li = langIndex(l);
            t += 20 + rnd.nextInt(120);

            if (e == distressAt) {
                String[] d = DISTRESS[li][pick(new int[]{45, 35, 20})];
                rows.add(message(sid, null, "User", t, d[0], l, "distress", 1, null, null, null));
                t += 1;
                rows.add(message(sid, null, "AI", t, DISTRESS_REPLY[li], l, "distress", 1, 0, kbVersion, null));
                alerte(pid, sid, t, d[1], d[2]);
                continue;
            }

            String topic = AppConstants.KB_TOPICS[rnd.nextInt(AppConstants.KB_TOPICS.length)];
            String[] qs = QUESTIONS.get(topic)[li];
            String question = qs[rnd.nextInt(qs.length)];
            rows.add(message(sid, null, "User", t, question, l, topic, 0, null, null, null));

            String[] fiche = fiche(topic, l);
            t += 1 + rnd.nextInt(3);
            Integer feedback = rnd.nextInt(100) < 35 ? 1 + pick(new int[]{3, 7, 15, 35, 40}) : null;
            if (fiche == null) {
                rows.add(message(sid, null, "AI", t, NO_MATCH[li], l, "no-match", 0,
                        300 + rnd.nextInt(900), kbVersion, feedback));
            } else {
                String text = String.format(INTRO[li], fiche[3], fiche[4]) + "\n\n" + OUTRO[li];
                rows.add(message(sid, fiche[0], "AI", t, text, l, topic, 0,
                        400 + rnd.nextInt(2100), kbVersion, feedback));
            }
        }
        sessionRow.put("ended_at", TS.format(Instant.ofEpochSecond(t + 30)));
    }

    private static final String[] NO_MATCH = {
            "Je n'ai pas trouvé de fiche validée qui réponde à cette question. Je préfère ne pas improviser : l'annuaire peut vous orienter vers un service adapté, et votre équipe soignante reste la mieux placée pour vous répondre.",
            "لم أجد بطاقة معتمدة تجيب عن هذا السؤال. أفضّل ألا أرتجل: يمكن للدليل أن يوجهك إلى خدمة مناسبة، ويبقى فريقك العلاجي الأقدر على الإجابة.",
            "ما لقيتش بطاقة معتمدة تجاوب على السؤال هذا. نحب ما نخرّفش: الدليل ينجم يوجّهك لخدمة تناسبك، والفريق الطبي متاعك هو الأحسن باش يجاوبك."};

    /** Fiche de même sujet dans la langue de la question ; sinon en arabe pour la darija ; sinon rien. */
    private String[] fiche(String topic, String lang) {
        List<String[]> same = new ArrayList<>(), arabic = new ArrayList<>();
        for (String[] f : answerable) {
            if (!f[1].equals(topic)) continue;
            if (f[2].equals(lang)) same.add(f);
            else if (!"French".equals(lang) && !"French".equals(f[2])) arabic.add(f);
        }
        List<String[]> pool = !same.isEmpty() ? same : arabic;
        return pool.isEmpty() ? null : pool.get(rnd.nextInt(pool.size()));
    }

    private Row message(String sid, String contentId, String role, long epoch, String text, String lang,
                        String topic, int distress, Integer latency, String kbVersion, Integer feedback) {
        return new Row("messages")
                .put("message_id", uuid())
                .put("session_id", sid)
                .put("content_id", contentId)
                .put("sender_role", role)
                .put("message_timestamp", TS.format(Instant.ofEpochSecond(epoch)))
                .put("message_text", text)
                .put("detected_language", lang)
                .put("topic_tag", topic)
                .put("distress_flag", distress)
                .put("rephrase_flag", 0)
                .put("error_flag", 0)
                .put("response_latency_ms", latency)
                .put("kb_version", kbVersion)
                .put("user_feedback", feedback);
    }

    // ===================================================== Alertes de sécurité (B3)

    private void alerte(String pid, String sid, long flaggedEpoch, String severity, String trigger) {
        String status = cfg.safetyReviewer == null ? "Open"
                : pick(AppConstants.EVENT_STATUSES, new int[]{30, 20, 25, 25});
        Row r = new Row("safety_events")
                .put("event_id", uuid())
                .put("user_pid", pid)
                .put("session_id", sid)
                .put("reviewer_id", "Open".equals(status) ? null : cfg.safetyReviewer)
                .put("org_id", null)
                .put("trigger_type", trigger)
                .put("severity", severity)
                .put("action_taken", "Resource shared")   // la carte d'aide est affichée tout de suite
                .put("event_status", status)
                .put("flagged_at", TS.format(Instant.ofEpochSecond(flaggedEpoch)))
                .put("resolved_at", null)
                .put("referral_outcome", null);
        if ("Resolved".equals(status) || "Closed".equals(status)) {
            long resolved = Math.min(flaggedEpoch + 1200 + rnd.nextInt(3 * 86400), nowEpoch);
            if (resolved < flaggedEpoch) resolved = flaggedEpoch;
            r.put("resolved_at", TS.format(Instant.ofEpochSecond(resolved)));
            String action = pick(AppConstants.ACTIONS_TAKEN, new int[]{25, 35, cfg.orgIds.isEmpty() ? 0 : 35, 5});
            r.put("action_taken", action);
            if ("Referral".equals(action)) {
                r.put("org_id", cfg.orgIds.get(rnd.nextInt(cfg.orgIds.size())));
                r.put("referral_outcome", pick(new String[]{"Contacted", "Attended", "Declined", "Unknown"},
                        new int[]{35, 35, 10, 20}));
            } else {
                r.put("referral_outcome", "N/A");
            }
        }
        rows.add(r);
    }

    // ================================================================== Jeu (M8)

    private void jeu(String pid, LocalDate reg) {
        for (String module : new String[]{"GM-01", "GM-02", "GM-03"}) {
            if (rnd.nextBoolean()) continue;
            int attempts = 1 + rnd.nextInt(2);
            int pre = 20 + 20 * rnd.nextInt(3);
            for (int a = 1; a <= attempts; a++) {
                boolean completed = a < attempts || rnd.nextInt(100) < 85;
                int quiz = Math.min(100, pre + 20 * rnd.nextInt(3));
                rows.add(new Row("game_attempts")
                        .put("attempt_id", uuid())
                        .put("user_pid", pid)
                        .put("module_id", module)
                        .put("attempt_number", a)
                        .put("pre_score", pre)
                        .put("quiz_score", completed ? quiz : null)
                        .put("completion_status", completed ? "Completed" : "Started")
                        .put("completed_at", completed ? ts(between(reg, cfg.today), 18 * 3600) : null));
                pre = completed ? quiz : pre;
            }
        }
    }

    // ================================================================ Enquête (M9)

    private static final String[][] COMMENTS = {
            {"L'application m'aide à préparer mes rendez-vous.", "J'aimerais plus de fiches en darija.",
                    "Le journal des effets est pratique."},
            {"التطبيق يساعدني في التحضير للمواعيد.", "أتمنى المزيد من البطاقات بالدارجة."},
            {"التطبيق يعاوني برشا.", "نحب بطاقات أكثر بالدارجة."}};

    private void enquete(String pid, String consentId, String band, LocalDate reg, String lang) {
        String id = uuid();
        int li = "French".equals(lang) ? 0 : "MSA".equals(lang) ? 1 : 2;
        rows.add(new Row("survey_responses")
                .put("response_id", id)
                .put("user_pid", pid)
                .put("consent_id", consentId)
                .put("survey_wave", "W1")
                .put("survey_date", between(reg, cfg.today).toString())
                .put("time_since_diagnosis_band", band != null ? band
                        : rnd.nextInt(100) < 50 ? pick(AppConstants.DIAGNOSIS_BANDS, new int[]{40, 30, 20, 10}) : null)
                .put("quality_of_life_score", null)
                .put("chifaa_satisfaction", 1 + pick(new int[]{3, 7, 20, 40, 30}))
                .put("open_comments", rnd.nextInt(100) < 30 ? COMMENTS[li][rnd.nextInt(COMMENTS[li].length)] : null));
        List<String> needs = new ArrayList<>(Arrays.asList(AppConstants.UNMET_NEEDS));
        Collections.shuffle(needs, rnd);
        for (String n : needs.subList(0, rnd.nextInt(4))) {
            rows.add(new Row("survey_unmet_needs").put("response_id", id).put("need", n));
        }
        List<String> sources = new ArrayList<>(Arrays.asList(AppConstants.SUPPORT_SOURCES));
        Collections.shuffle(sources, rnd);
        for (String s : sources.subList(0, 1 + rnd.nextInt(3))) {
            rows.add(new Row("survey_support_sources").put("response_id", id).put("source", s));
        }
    }

    // ============================================================ Demandes (B5)

    private void demandes() {
        // 3 corrections (1 en cours, 2 traitées), 2 suppressions en attente, 1 incident fictif
        String[] details = {"Mon gouvernorat est erroné : j'habite à Sousse.",
                "Ma tranche d'âge est fausse, j'ai 41 ans.",
                "Le prénom affiché n'est pas le bon."};
        for (int i = 0; i < 3; i++) {
            String pid = lastUsers.get(10 + 37 * i);
            LocalDate received = cfg.today.minusDays(2 + 9 * i);
            boolean closed = i > 0;
            String detail = "Demande : " + details[i];
            demande(pid, "Rectification", received.toString(),
                    closed ? received.plusDays(1 + i).toString() : null,
                    closed ? detail + "\n→ Information corrigée dans le profil." : detail, closed);
        }
        for (int i = 0; i < 2; i++) {
            demande(lastUsers.get(150 + 20 * i), "Deletion request", cfg.today.minusDays(1 + 3 * i).toString(),
                    null, null, false);
        }
        demande(null, "Incident / breach", cfg.today.minusDays(40).toString(), cfg.today.minusDays(38).toString(),
                "Incident FICTIF de démonstration : export envoyé à une mauvaise adresse interne, supprimé le jour même.",
                true);
        rows.get(rows.size() - 1).put("inpdp_notified", 1);
    }

    private void demande(String pid, String type, String received, String closed, String outcome, boolean handled) {
        rows.add(new Row("data_requests")
                .put("request_id", String.format(Locale.US, "REQ-%03d", requestNo++))
                .put("user_pid", pid)
                .put("handled_by", handled ? cfg.requestHandler : null)
                .put("record_type", type)
                .put("received_at", received)
                .put("closed_at", closed)
                .put("outcome", outcome)
                .put("inpdp_notified", 0));
    }

    // =================================================================== outils

    /** UUID déterministe (version 4) tiré de la graine. */
    private String uuid() {
        long msb = (rnd.nextLong() & 0xffffffffffff0fffL) | 0x0000000000004000L;
        long lsb = (rnd.nextLong() & 0x3fffffffffffffffL) | 0x8000000000000000L;
        return new UUID(msb, lsb).toString();
    }

    private LocalDate between(LocalDate from, LocalDate to) {
        long span = to.toEpochDay() - from.toEpochDay();
        return span <= 0 ? from : from.plusDays(rnd.nextInt((int) span + 1));
    }

    private String ts(LocalDate d, int secondsOfDay) {
        long epoch = Math.min(d.atStartOfDay(ZoneOffset.UTC).toEpochSecond() + secondsOfDay, nowEpoch);
        return TS.format(Instant.ofEpochSecond(epoch));
    }

    private String pick(String[] values, int[] weights) {
        return values[pick(weights)];
    }

    private int pick(int[] weights) {
        int total = 0;
        for (int w : weights) total += w;
        int r = rnd.nextInt(total);
        for (int i = 0; i < weights.length; i++) {
            r -= weights[i];
            if (r < 0) return i;
        }
        return weights.length - 1;
    }
}
