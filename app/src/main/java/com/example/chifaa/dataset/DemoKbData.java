package com.example.chifaa.dataset;

/**
 * Étape 10 — 26 fiches de DÉMONSTRATION supplémentaires (24 de l'étape 4 + 26 = 50).
 *
 * ⚠ Contenu FICTIF, NON VALIDÉ médicalement (is_fictional = 1) : textes généraux,
 * aucun diagnostic, aucune posologie, aucun numéro d'aide inventé.
 * Les identifiants KB-#### sont attribués au chargement (suite des fiches existantes).
 *
 * Colonnes : topic, language, title, content_text, source_type, evidence_level, local_applicability
 */
public final class DemoKbData {

    private DemoKbData() { }

    public static final String[][] ITEMS = {
            // ------------------------------------------------------------ Français (8)
            {"Diagnosis", "French", "Les examens d'imagerie : à quoi servent-ils ?",
                    "Mammographie, échographie ou IRM n'ont pas le même rôle : certains repèrent une anomalie, d'autres précisent son étendue. Demandez à l'équipe pourquoi un examen est prescrit et quand les résultats seront expliqués. Gardez vos comptes rendus dans un même dossier.",
                    "Institutional website", "Moderate", "Applies"},
            {"Treatment", "French", "La réunion de concertation pluridisciplinaire",
                    "Votre dossier est discuté par plusieurs spécialistes qui proposent ensemble un plan de traitement. Vous pouvez demander ce qui a été décidé, pourquoi, et quelles étaient les autres options. Le plan est expliqué lors d'une consultation dédiée.",
                    "Clinical guideline", "High", "Applies"},
            {"Side effects", "French", "Troubles du sommeil pendant les traitements",
                    "Les inquiétudes, certains traitements ou les bouffées de chaleur peuvent perturber le sommeil. Des horaires réguliers, un temps calme avant le coucher et moins d'écrans le soir aident souvent. Si le manque de sommeil dure, parlez-en à votre équipe.",
                    "Peer-reviewed article", "Moderate", "Applies"},
            {"Nutrition", "French", "Quand le goût change",
                    "Certains traitements modifient le goût des aliments : goût métallique, aliments fades ou trop salés. Varier les assaisonnements, préférer des plats tièdes ou froids et utiliser des couverts en plastique peut aider. Une diététicienne peut proposer des idées adaptées.",
                    "Patient association", "Expert opinion", "Applies"},
            {"Emotional wellbeing", "French", "Image de soi et féminité",
                    "Les changements du corps peuvent toucher l'image de soi. Ces émotions sont légitimes. En parler avec une personne de confiance, une association ou un psychologue aide souvent à les traverser. Prendre du temps pour soi compte aussi.",
                    "Patient association", "Expert opinion", "Applies"},
            {"Fertility", "French", "Fertilité : préparer ses questions",
                    "Avant de commencer un traitement, vous pouvez demander s'il risque d'affecter la fertilité et quelles options existent. Notez vos questions et demandez à être orientée vers une consultation spécialisée si vous avez un projet d'enfant.",
                    "Expert consensus", "Moderate", "Needs adaptation"},
            {"Daily life", "French", "Organiser son quotidien pendant les traitements",
                    "Un agenda des rendez-vous, une liste de tâches à confier aux proches et des moments de repos planifiés allègent les semaines de traitement. Accepter l'aide proposée n'est pas un signe de faiblesse.",
                    "Patient association", "Expert opinion", "Applies"},
            {"Rights & CNAM", "French", "Garder une trace de ses démarches",
                    "Conservez les copies de vos ordonnances, comptes rendus et formulaires envoyés. Notez la date de chaque démarche et le nom de la personne contactée. Un service social hospitalier peut vous aider à compléter un dossier.",
                    "Institutional website", "Low", "Needs adaptation"},

            // ---------------------------------------------------- Arabe standard (9)
            {"Diagnosis", "MSA", "فهم نتائج الفحوصات",
                    "تتضمن تقارير الفحوصات مصطلحات تقنية قد يصعب فهمها. لا تترددي في طلب شرح كل كلمة من طبيبك، وسجّلي أسئلتك قبل الموعد. يمكنك أيضًا اصطحاب شخص تثقين به.",
                    "Clinical guideline", "High", "Applies"},
            {"Treatment", "MSA", "الاستعداد لجلسات العلاج الكيميائي",
                    "قبل الجلسة الأولى، اسألي الفريق عن مدة الجلسة وما يمكن إحضاره معك. ارتدي ملابس مريحة وخطّطي للعودة إلى المنزل مع مرافق. أبلغي الفريق بأي عرض غير معتاد.",
                    "Institutional website", "Moderate", "Applies"},
            {"Treatment", "MSA", "العلاج الإشعاعي: أسئلة شائعة",
                    "يتم العلاج الإشعاعي على جلسات قصيرة لا تسبب ألمًا. اسألي الفريق عن عدد الجلسات وعن العناية بالجلد الموصى بها في مركزك قبل استعمال أي منتج.",
                    "Clinical guideline", "Moderate", "Needs adaptation"},
            {"Side effects", "MSA", "تساقط الشعر",
                    "قد تسبب بعض العلاجات تساقط الشعر بشكل مؤقت في الغالب. قصّ الشعر مسبقًا أو اختيار وشاح أو شعر مستعار قد يسهّل هذه المرحلة. يمكن للجمعيات تقديم النصح.",
                    "Patient association", "Expert opinion", "Applies"},
            {"Nutrition", "MSA", "التغذية خلال العلاج",
                    "يساعد التنوع في الطعام على الحفاظ على القوة. عند الغثيان، غالبًا ما تكون الوجبات الصغيرة والمتكررة أسهل. تجنّبي الحميات القاسية دون استشارة طبية.",
                    "Institutional website", "Moderate", "Applies"},
            {"Emotional wellbeing", "MSA", "الحديث مع الأطفال عن المرض",
                    "يلاحظ الأطفال التغيرات من حولهم. شرح الوضع بكلمات بسيطة تناسب أعمارهم يطمئنهم غالبًا أكثر من الصمت. ادعيهم لطرح أسئلتهم.",
                    "Patient association", "Expert opinion", "Applies"},
            {"Fertility", "MSA", "مشروع الحمل بعد العلاج",
                    "إن كان لديك مشروع حمل، تحدثي عنه مع فريقك العلاجي في أقرب وقت. سيشرح لك الفريق ما يجب مراعاته وفق وضعك، ويمكن توجيهك إلى استشارة مختصة.",
                    "Expert consensus", "Moderate", "Needs adaptation"},
            {"Daily life", "MSA", "العودة إلى العمل",
                    "يمكن التخطيط للعودة إلى العمل تدريجيًا بالتنسيق مع الطبيب وجهة العمل. لا تترددي في طلب تكييف ساعات العمل إن احتجت إلى ذلك.",
                    "Institutional website", "Low", "Needs adaptation"},
            {"Rights & CNAM", "MSA", "التكفل بمصاريف العلاج",
                    "يمكن للصندوق الوطني للتأمين على المرض التكفل بجزء من مصاريف العلاج حسب وضعيتك. استفسري لدى المصلحة الاجتماعية بالمستشفى عن الوثائق المطلوبة.",
                    "Institutional website", "Low", "Needs adaptation"},

            // ---------------------------------------------------------- Darija (9)
            {"Diagnosis", "Darija", "كيفاش نفهم التحاليل متاعي",
                    "التقارير فيها كلمات صعيبة. ما تحشميش تسألي الطبيب يفسّرلك كل كلمة، واكتبي الأسئلة متاعك قبل الموعد. تنجم تجيب معاك شخص تثق فيه.",
                    "Clinical guideline", "Moderate", "Applies"},
            {"Treatment", "Darija", "قبل أول جلسة شيميو",
                    "اسألي الفريق قداش تدوم الجلسة وشنوّة تجيب معاك. البسي حوايج مريحة وخلّي حد يروّح معاك. إذا حسّيت بحاجة موش عادية قول للفريق.",
                    "Institutional website", "Moderate", "Applies"},
            {"Side effects", "Darija", "التعب وقت العلاج",
                    "التعب حاجة برشا نساء يحسّوا بيها وقت العلاج وبعدو. شوية حركة خفيفة يوافق عليها الطبيب، وتنظيم النهار حسب الأولويات ينجموا يعاونوك. احكي على التعب، فما حلول.",
                    "Peer-reviewed article", "Moderate", "Applies"},
            {"Side effects", "Darija", "طيحان الشعر",
                    "بعض العلاجات تطيّح الشعر، وفي أغلب الأحيان يرجع. تنجم تقصّو قبل، ولا تختار فولار ولا باروكة. الجمعيات تنجم تنصحك.",
                    "Patient association", "Expert opinion", "Applies"},
            {"Nutrition", "Darija", "كي يتبدّل طعم الماكلة",
                    "ساعات العلاج يبدّل طعم الماكلة. بدّلي في التوابل، كولي ماكلة دافية ولا باردة، وإذا تحب اسألي أخصائية تغذية على أفكار تناسبك.",
                    "Patient association", "Expert opinion", "Applies"},
            {"Emotional wellbeing", "Darija", "كي نحس روحي قلقانة",
                    "القلق حاجة عادية قدّام المرض. احكي مع حد قريب ليك، ولا مع جمعية ولا أخصائي نفساني. إذا القلق ولّى كبير برشا، كلّمي الفريق الطبي متاعك بلا ما تستنّاي.",
                    "Expert consensus", "Moderate", "Applies"},
            {"Fertility", "Darija", "الخصوبة: احكي عليها بكري",
                    "قبل ما تبدا العلاج، تنجم تسأل كان العلاج ينجم يأثّر على الخصوبة وشنوّة الحلول. إذا عندك مشروع صغار، اطلبي توجيه لاستشارة مختصة.",
                    "Expert consensus", "Moderate", "Needs adaptation"},
            {"Daily life", "Darija", "نظّمي نهارك",
                    "اكتبي المواعيد في أجندة، وخلّي العايلة تعاونك في بعض الخدمة، وخلّي وقت للراحة. القبول بالمعاونة موش ضعف.",
                    "Patient association", "Expert opinion", "Applies"},
            {"Rights & CNAM", "Darija", "خبّي الأوراق متاعك",
                    "خبّي نسخة من الوصفات والتقارير والملفات اللي بعثتها. اكتبي تاريخ كل خطوة واسم الشخص اللي كلّمتو. المصلحة الاجتماعية في السبيطار تنجم تعاونك.",
                    "Institutional website", "Low", "Needs adaptation"},
    };
}
