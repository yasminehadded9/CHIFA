package com.example.chifaa.game;

/**
 * Contenu du jeu éducatif (module M8), en français et en arabe.
 *
 * Chaque module : une courte leçon (3 points clés) + 5 questions à choix unique,
 * chacune avec son EXPLICATION (affichée en cas d'erreur, comme le demande le cahier des charges).
 * Les modules sont aussi enregistrés dans la table game_modules (DbSeeder) ;
 * les tentatives et les scores dans game_attempts.
 *
 * Contenu pédagogique général de démonstration : aucun diagnostic, aucune posologie.
 */
public final class GameContent {

    private GameContent() { }

    /** Une question : texte, choix, index de la bonne réponse, explication (FR puis AR). */
    public static final class Question {
        public final String textFr, textAr, explanationFr, explanationAr;
        public final String[] optionsFr, optionsAr;
        public final int correct;

        Question(String textFr, String[] optionsFr, String explanationFr,
                 String textAr, String[] optionsAr, String explanationAr, int correct) {
            this.textFr = textFr;
            this.optionsFr = optionsFr;
            this.explanationFr = explanationFr;
            this.textAr = textAr;
            this.optionsAr = optionsAr;
            this.explanationAr = explanationAr;
            this.correct = correct;
        }

        public String text(boolean ar) { return ar ? textAr : textFr; }

        public String[] options(boolean ar) { return ar ? optionsAr : optionsFr; }

        public String explanation(boolean ar) { return ar ? explanationAr : explanationFr; }
    }

    /** Un module thématique. */
    public static final class Module {
        public final String id, topic, titleFr, titleAr;
        public final String[] lessonFr, lessonAr;
        public final Question[] questions;

        Module(String id, String topic, String titleFr, String titleAr,
               String[] lessonFr, String[] lessonAr, Question... questions) {
            this.id = id;
            this.topic = topic;
            this.titleFr = titleFr;
            this.titleAr = titleAr;
            this.lessonFr = lessonFr;
            this.lessonAr = lessonAr;
            this.questions = questions;
        }

        public String title(boolean ar) { return ar ? titleAr : titleFr; }

        public String[] lesson(boolean ar) { return ar ? lessonAr : lessonFr; }
    }

    public static Module byId(String id) {
        for (Module m : MODULES) {
            if (m.id.equals(id)) return m;
        }
        return null;
    }

    private static String[] a(String... s) { return s; }

    public static final Module[] MODULES = {

            // ===================================================== GM-01 Traitements
            new Module("GM-01", "Treatment", "Comprendre les traitements", "فهم العلاجات",
                    a("Chaque traitement est discuté par une équipe de plusieurs spécialistes.",
                            "Chirurgie, radiothérapie, chimiothérapie, hormonothérapie et thérapies ciblées peuvent être associées.",
                            "Seule l'équipe soignante peut adapter un traitement : ne modifiez rien seule."),
                    a("يُناقَش كل علاج من طرف فريق يضم عدة أطباء مختصين.",
                            "يمكن الجمع بين الجراحة والعلاج الإشعاعي والكيميائي والهرموني والموجّه.",
                            "وحده الفريق العلاجي يمكنه تعديل العلاج: لا تغيّري شيئًا بمفردك."),
                    new Question("Qui décide du traitement le plus adapté ?",
                            a("Uniquement la patiente", "Une équipe de plusieurs spécialistes", "Un forum en ligne"),
                            "Le traitement est discuté en réunion pluridisciplinaire, puis expliqué à la patiente, qui participe à la décision.",
                            "من يقرّر العلاج الأنسب؟",
                            a("المريضة وحدها", "فريق من عدة أطباء مختصين", "منتدى على الإنترنت"),
                            "يُناقَش العلاج في اجتماع متعدد الاختصاصات ثم يُشرح للمريضة التي تشارك في القرار.", 1),
                    new Question("La séance de radiothérapie elle-même est-elle douloureuse ?",
                            a("Non, la séance est indolore", "Oui, toujours très douloureuse", "Elle nécessite une anesthésie générale"),
                            "Les séances sont courtes et indolores. La peau peut réagir ensuite : signalez-le à l'équipe.",
                            "هل حصة العلاج الإشعاعي في حد ذاتها مؤلمة؟",
                            a("لا، الحصة غير مؤلمة", "نعم، مؤلمة جدًا دائمًا", "تتطلب تخديرًا عامًا"),
                            "الحصص قصيرة وغير مؤلمة. قد يتأثر الجلد بعدها: أخبري الفريق العلاجي بذلك.", 0),
                    new Question("Peut-on arrêter seule un traitement quand on se sent mieux ?",
                            a("Oui, dès qu'on se sent mieux", "Oui, si une amie l'a fait", "Non, il faut toujours en parler à l'équipe"),
                            "Arrêter ou modifier un traitement sans avis peut le rendre moins efficace. Parlez-en toujours à l'équipe soignante.",
                            "هل يمكن إيقاف العلاج بمفردك عندما تشعرين بتحسّن؟",
                            a("نعم، بمجرد الشعور بالتحسّن", "نعم، إذا فعلت ذلك صديقة", "لا، يجب دائمًا استشارة الفريق"),
                            "إيقاف العلاج أو تعديله دون استشارة قد يقلّل من فعاليته. تحدّثي دائمًا مع الفريق العلاجي.", 2),
                    new Question("Que faire avant un rendez-vous pour ne rien oublier ?",
                            a("Noter ses questions à l'avance", "Ne rien préparer", "Attendre que le médecin devine"),
                            "Noter vos questions, et venir accompagnée si vous le souhaitez, aide à profiter pleinement du rendez-vous.",
                            "ماذا تفعلين قبل الموعد حتى لا تنسي شيئًا؟",
                            a("تدوين الأسئلة مسبقًا", "عدم تحضير أي شيء", "انتظار أن يخمّن الطبيب"),
                            "تدوين أسئلتك، والحضور مع مرافق إن رغبتِ، يساعدك على الاستفادة من الموعد.", 0),
                    new Question("Les traitements sont-ils les mêmes pour toutes les patientes ?",
                            a("Oui, c'est toujours identique", "Non, chaque parcours est personnalisé", "Cela dépend seulement de l'âge"),
                            "Le traitement dépend de nombreux éléments propres à chaque patiente : chaque parcours est unique.",
                            "هل العلاجات نفسها لكل المريضات؟",
                            a("نعم، هي نفسها دائمًا", "لا، كل مسار مخصّص", "تتوقف على العمر فقط"),
                            "يتوقف العلاج على عناصر عديدة خاصة بكل مريضة: كل مسار فريد.", 1)),

            // =============================================== GM-02 Effets secondaires
            new Module("GM-02", "Side effects", "Gérer les effets secondaires", "التعامل مع الآثار الجانبية",
                    a("La fatigue est fréquente et se prend en charge : parlez-en à l'équipe.",
                            "Un bras qui gonfle après une chirurgie des ganglions doit être signalé rapidement.",
                            "En cas de nausées, de petits repas fréquents sont souvent mieux tolérés."),
                    a("التعب شائع ويمكن التكفّل به: تحدّثي عنه مع الفريق.",
                            "يجب الإبلاغ بسرعة عن انتفاخ الذراع بعد جراحة العقد اللمفية.",
                            "في حالة الغثيان، تكون الوجبات الصغيرة المتكررة أسهل تحمّلًا غالبًا."),
                    new Question("La fatigue liée aux traitements…",
                            a("disparaît toujours après une nuit de sommeil", "est fréquente et peut être prise en charge", "signifie que le traitement ne marche pas"),
                            "La fatigue ne disparaît pas toujours avec le repos, mais elle se prend en charge : il faut en parler.",
                            "التعب المرتبط بالعلاج…",
                            a("يزول دائمًا بعد ليلة نوم", "شائع ويمكن التكفّل به", "يعني أن العلاج لا يعمل"),
                            "لا يزول التعب دائمًا بالراحة، لكن يمكن التكفّل به: يجب الحديث عنه.", 1),
                    new Question("Votre bras gonfle après une chirurgie des ganglions. Que faire ?",
                            a("Attendre plusieurs mois", "Le masser fort sans avis", "Le signaler rapidement à l'équipe soignante"),
                            "Ce gonflement peut être un lymphœdème : une prise en charge rapide par l'équipe est importante.",
                            "انتفخت ذراعك بعد جراحة العقد اللمفية. ماذا تفعلين؟",
                            a("الانتظار عدة أشهر", "تدليكها بقوة دون استشارة", "إبلاغ الفريق العلاجي بسرعة"),
                            "قد يكون هذا الانتفاخ وذمة لمفية: التكفّل السريع من الفريق مهم.", 2),
                    new Question("En cas de nausées, qu'est-ce qui est souvent mieux toléré ?",
                            a("De petits repas fréquents", "Trois très gros repas", "Arrêter de manger"),
                            "De petites quantités plus souvent sont généralement mieux supportées. Une diététicienne peut vous conseiller.",
                            "في حالة الغثيان، ما الذي يُتحمّل أكثر غالبًا؟",
                            a("وجبات صغيرة متكررة", "ثلاث وجبات كبيرة جدًا", "التوقف عن الأكل"),
                            "الكميات الصغيرة المتكررة أسهل تحمّلًا عادةً. يمكن لأخصائية تغذية أن تنصحك.", 0),
                    new Question("La chute des cheveux due à certaines chimiothérapies est généralement…",
                            a("définitive", "temporaire", "impossible"),
                            "Dans la plupart des cas, les cheveux repoussent après la fin du traitement.",
                            "تساقط الشعر بسبب بعض العلاجات الكيميائية يكون عادةً…",
                            a("نهائيًا", "مؤقتًا", "مستحيلًا"),
                            "في أغلب الحالات، ينمو الشعر من جديد بعد انتهاء العلاج.", 1),
                    new Question("Une activité physique douce pendant les traitements…",
                            a("est toujours interdite", "remplace le traitement", "peut aider contre la fatigue, avec l'accord de l'équipe"),
                            "Bouger un peu, à son rythme et avec l'accord de l'équipe, aide souvent à lutter contre la fatigue.",
                            "النشاط البدني الخفيف أثناء العلاج…",
                            a("ممنوع دائمًا", "يعوّض العلاج", "قد يساعد ضد التعب بموافقة الفريق"),
                            "الحركة الخفيفة، حسب قدرتك وبموافقة الفريق، تساعد غالبًا ضد التعب.", 2)),

            // ================================================ GM-03 Droits et CNAM
            new Module("GM-03", "Rights & CNAM", "Mes droits et la CNAM", "حقوقي والكنام",
                    a("Les maladies de longue durée peuvent ouvrir droit à une meilleure prise en charge.",
                            "Les démarches se font avec le médecin traitant et le centre CNAM.",
                            "Vos données vous appartiennent : vous pouvez les exporter ou retirer un consentement."),
                    a("قد تفتح الأمراض الطويلة الحق في تكفّل أفضل.",
                            "تتم الإجراءات مع الطبيب المعالج ومركز الكنام.",
                            "بياناتك ملكك: يمكنك تصديرها أو سحب موافقة."),
                    new Question("Avec qui commencer les démarches de prise en charge ?",
                            a("Votre médecin traitant et votre centre CNAM", "Personne, c'est automatique", "Uniquement un avocat"),
                            "Le médecin traitant et le centre CNAM vous guident dans les démarches.",
                            "مع من تبدئين إجراءات التكفّل؟",
                            a("طبيبك المعالج ومركز الكنام", "لا أحد، الأمر تلقائي", "محامٍ فقط"),
                            "يوجّهك الطبيب المعالج ومركز الكنام في الإجراءات.", 0),
                    new Question("Qui peut vous aider pour les papiers et le transport ?",
                            a("Personne", "Une assistante sociale ou une association", "Uniquement la famille"),
                            "Assistantes sociales et associations accompagnent les démarches. L'annuaire CHIFAA recense ces services.",
                            "من يمكنه مساعدتك في الأوراق والنقل؟",
                            a("لا أحد", "مرشدة اجتماعية أو جمعية", "العائلة فقط"),
                            "ترافقك المرشدات الاجتماعيات والجمعيات في الإجراءات. يضم دليل شفاء هذه الخدمات.", 1),
                    new Question("Vos consentements dans CHIFAA…",
                            a("sont définitifs", "ne sont jamais enregistrés", "peuvent être retirés à tout moment dans « Mes données »"),
                            "Chaque consentement est séparé et peut être retiré à tout moment depuis « Mes données ».",
                            "موافقاتك في شفاء…",
                            a("نهائية", "لا تُسجَّل أبدًا", "يمكن سحبها في أي وقت من «بياناتي»"),
                            "كل موافقة منفصلة ويمكن سحبها في أي وقت من «بياناتي».", 2),
                    new Question("Votre numéro de téléphone dans CHIFAA est…",
                            a("chiffré et utilisé seulement pour la connexion", "visible dans votre profil", "partagé avec les services"),
                            "Le numéro est chiffré, stocké à part du profil, et sert uniquement à vous connecter.",
                            "رقم هاتفك في شفاء…",
                            a("مشفّر ولا يُستعمل إلا لتسجيل الدخول", "ظاهر في ملفك الشخصي", "مشترك مع الخدمات"),
                            "الرقم مشفّر ومحفوظ بعيدًا عن الملف الشخصي، ولا يُستعمل إلا لتسجيل دخولك.", 0),
                    new Question("Comment obtenir une copie de vos données ?",
                            a("C'est impossible", "En les exportant depuis « Mes données »", "Seulement par courrier postal"),
                            "« Mes données » permet d'exporter toutes vos données en JSON ou en CSV.",
                            "كيف تحصلين على نسخة من بياناتك؟",
                            a("ذلك مستحيل", "بتصديرها من «بياناتي»", "عبر البريد فقط"),
                            "تسمح «بياناتي» بتصدير كل بياناتك بصيغة JSON أو CSV.", 1)),
    };
}
