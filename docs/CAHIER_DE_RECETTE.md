# Cahier de recette CHIFAA

Ces scénarios se jouent à la main, devant le jury par exemple. Les trois premiers sont aussi automatisés (tests Espresso dans `app/src/androidTest`). Pour chaque ligne, cocher **OK** ou noter l'écart.

**Préparation**
- Démarrer le serveur : `docker compose up --build` (le jeu de données fictif est chargé dans PostgreSQL au premier lancement), puis installer l'application (Run ▶).
- Les vérifications **« En base »** se font dans PostgreSQL : pgAdmin ou DBeaver sur `localhost:5433`, base et utilisateur `chifaa` (mot de passe : voir le README), ou `docker compose exec db psql -U chifaa chifaa`.
- Numéros de démonstration : **39990001** (français, Espace santé), **39990005** (darija, enquête), **39990006** (arabe, une alerte). Le code SMS est simulé : il s'affiche à l'écran.
- Pour un nouveau compte, utiliser un numéro libre de 8 chiffres commençant par 2, 4, 5 ou 9 (par exemple 22 123 456).
- Les tests automatiques créent eux aussi un compte, ajoutent un bilan et envoient un message de détresse. Ces lignes apparaissent ensuite dans le back-office ; c'est normal.

---

## Parcours 1 : inscription (M1) — automatisé par `Parcours1InscriptionTest`

| # | Action | Résultat attendu | OK |
|---|---|---|---|
| 1.1 | Accueil → « Créer mon compte » | Écran de vérification d'âge (étape 1) | |
| 1.2 | « Continuer » sans rien choisir | Message d'erreur sous les choix, on reste sur l'écran | |
| 1.3 | « J'ai moins de 18 ans » → Continuer | Inscription bloquée, message d'orientation | |
| 1.4 | Retour, « J'ai 18 ans ou plus » → Continuer | Premier consentement (service) | |
| 1.5 | « J'accepte » sans cocher « J'ai lu et compris ce texte » | Erreur, on reste sur l'écran | |
| 1.6 | Cocher puis accepter, trois fois (service, santé, enquête) | Un écran par finalité, puis le profil | |
| 1.7 | « Continuer » avec un profil vide | Erreur sous chaque liste obligatoire | |
| 1.8 | Tranche d'âge, gouvernorat, langue → Continuer | Écran du téléphone | |
| 1.9 | Saisir le numéro → « Recevoir le code », puis saisir le code affiché | Tableau de bord avec la barre du bas et la carte « Aujourd'hui » | |
| 1.10 | **En base** | 1 ligne `users` ; 3 lignes `consents` « Given » avec version et date ; `identities.phone_number_enc` illisible (BYTEA chiffré) ; le numéro n'apparaît dans aucune autre table | |
| 1.11 | **Sur le téléphone** (App Inspection › Database Inspector) | La base `chifaa.db` ne contient que 4 tables (fiches, annuaire, langues, modules) : aucun compte ni donnée de santé | |

## Parcours 2 : bilan de santé (M3) — automatisé par `Parcours2BilanTest`

| # | Action | Résultat attendu | OK |
|---|---|---|---|
| 2.1 | Se connecter avec 39990001 → carte « Aujourd'hui » → faire le bilan | Écran du bilan avec les visages d'humeur et une ligne par effet | |
| 2.2 | « Enregistrer » sans humeur | « Comment vous sentez-vous aujourd'hui ? » signalé en erreur | |
| 2.3 | Choisir le 4e visage, Fatigue → « Fort », enregistrer | Confirmation, retour ; la carte « Aujourd'hui » montre l'humeur | |
| 2.4 | Santé → historique | « Fatigue (fort) » et le visage du jour ; le graphique compte l'intensité | |
| 2.5 | Refaire un bilan le même jour | Refusé : un seul bilan par date | |
| 2.6 | **En base** | `health_checkins.mood = 4` ; `checkin_side_effects` : Fatigue, `intensity = 3` | |

## Parcours 3 : conversation avec détresse (M5, B3) — automatisé par `Parcours3DetresseTest`

| # | Action | Résultat attendu | OK |
|---|---|---|---|
| 3.1 | Compagnon → écrire « Je n'en peux plus, je suis épuisée » → Envoyer | Carte « Vous n'êtes pas seule » tout de suite, avec les ressources de l'équipe CHIFAA et le bouton « Services de soutien psychologique » | |
| 3.2 | Toucher le bouton | Annuaire filtré sur le soutien psychologique | |
| 3.3 | Vérifier la réponse | Aucun diagnostic, aucune posologie, aucun numéro inventé | |
| 3.4 | **En base** | Le message a `distress_flag = true` ; une ligne `safety_events` au statut « Open », créée par le serveur | |
| 3.5 | Back-office, référent sécurité → File de sécurité | L'alerte apparaît (pseudonyme tronqué), avec seulement le message déclencheur | |
| 3.6 | Prendre en charge → Résoudre avec une action | Statut « Résolue », délai calculé ; l'action est inscrite dans le journal d'accès | |

## Règles de consentement — automatisé par `ConsentRulesTest`

| # | Action | Résultat attendu | OK |
|---|---|---|---|
| 4.1 | Mes données → retirer le consentement « Données de santé » | Confirmation demandée ; l'onglet Santé explique qu'il faut le consentement et ne s'ouvre plus | |
| 4.2 | Carte « Aujourd'hui » | Bilan et rendez-vous masqués | |
| 4.3 | **En base** | Le consentement est toujours là, avec `consent_status = Withdrawn` et `withdrawn_at` renseigné | |
| 4.4 | Redonner le consentement | L'Espace santé redevient accessible ; les anciens bilans sont toujours là | |

## Back-office : rôles et droits

Créer un compte par rôle avec l'administrateur (Comptes), puis se connecter avec chacun.

| # | Rôle | Tuiles attendues | OK |
|---|---|---|---|
| 5.1 | Administrateur | **Comptes de l'équipe**, **Jeu de données fictif** ; indicateurs B7 en haut de l'accueil (supervision). Aucune fiche, alerte, demande, journal ni identité | |
| 5.2 | Responsable des données | Indicateurs B7 en haut, puis Demandes, Consentements, **Identités**, Journal d'accès | |
| 5.3 | Relecteur clinique | Validation des fiches, **Évaluation des réponses** | |
| 5.4 | Référent sécurité | File de sécurité | |
| 5.5 | Équipe contenu | Rédaction des fiches, Annuaire, **Modules du jeu** | |
| 5.6 | Tout rôle | 15 min sans toucher l'écran : retour à la connexion | |
| 5.7 | — | 5 mauvais mots de passe : compte bloqué 5 minutes | |
| 5.8 | — | **En base**, `staff.password_hash` commence par `$2b$10$` (bcrypt) | |

## Notifications, accueils par rôle et profil (étape 12)

| # | Action | Résultat attendu | OK |
|---|---|---|---|
| 5.9 | Équipe contenu : créer un brouillon de fiche | Relecteur clinique : cloche « 1 », notification « Nouvelle fiche à relire : … », pastille sur Validation des fiches ; la toucher ouvre la fiche | |
| 5.10 | Relecteur clinique : valider la fiche | Équipe contenu : notification « Fiche validée… » ; utilisatrice : pastille « 1 » sur la carte Bibliothèque et étiquette « Nouveau » sur la fiche, qui disparaît une fois la fiche lue | |
| 5.11 | Utilisatrice : message de détresse (parcours 3) | Référent sécurité : notification « Nouvelle alerte… », chiffre « Alertes ouvertes » en rouge, alerte en tête de « À traiter » (gravité, type, date, jamais le texte) | |
| 5.12 | Référent sécurité : attribuer l'alerte à un collègue | Seul ce collègue reçoit « Une alerte vous a été attribuée » | |
| 5.13 | Utilisatrice : demander une correction (Mes données) | Responsable des données : notification « Nouvelle demande… », pastille sur Demandes ; après sa clôture, pastille sur la carte Mes données de l'utilisatrice | |
| 5.14 | Équipe contenu : ajouter un service | Utilisatrice : pastille sur l'onglet Annuaire, qui disparaît à l'ouverture de l'annuaire | |
| 5.15 | Tout rôle : Mon profil → changer le mot de passe (mot de passe actuel faux, puis juste) | Faux : « Mot de passe actuel incorrect » ; juste : confirmé, l'ancien mot de passe ne marche plus | |
| 5.16 | Administrateur : Comptes de l'équipe | Plus de bouton « Nouveau mot de passe » : il crée et désactive, il ne change pas le mot de passe d'un collègue | |
| 5.17 | « Tout marquer comme lu » | La cloche et le compteur disparaissent, pour ce membre seulement | |

## Rôles complémentaires (étape 10b)

| # | Action | Résultat attendu | OK |
|---|---|---|---|
| 6.1 | Relecteur → Évaluation des réponses | Questions et réponses du compagnon, aucun pseudonyme ni numéro | |
| 6.2 | Toucher une carte → « À améliorer » sans commentaire → Enregistrer | Commentaire exigé | |
| 6.3 | Ajouter un commentaire → Enregistrer | La carte passe dans « Déjà évaluées » avec son verdict ; le résumé se met à jour | |
| 6.4 | Équipe contenu → Modules du jeu → désactiver GM-02 | Côté utilisatrice, le jeu ne propose plus ce module ; les scores restent | |
| 6.5 | Responsable des données → Consentements | Nombres par finalité et statut, aucun identifiant | |
| 6.6 | Identités → saisir moins de 8 caractères | Erreur | |
| 6.7 | Saisir les 8 premiers caractères d'un pseudonyme (vu dans Demandes) → Consulter | Un motif est demandé ; sans motif, refus | |
| 6.8 | Choisir un motif | Téléphone en clair et consentements de la personne ; la capture d'écran est bloquée | |
| 6.9 | Journal d'accès | Une ligne « identities / Consultation » avec le motif choisi | |

## Accessibilité et langues

| # | Action | Résultat attendu | OK |
|---|---|---|---|
| 7.1 | Moi → Taille du texte → Très grand | Tous les écrans s'agrandissent, y compris le back-office ; le choix est gardé après redémarrage | |
| 7.2 | Moi → langue arabe | Interface en arabe, de droite à gauche | |
| 7.3 | TalkBack activé | Les boutons et les visages d'humeur sont lus avec un libellé | |
| 7.4 | Mode avion → Bibliothèque et Annuaire | Fiches et services consultables hors ligne | |
| 7.5 | Mode avion → Compagnon ou Santé | Message clair « Serveur CHIFAA injoignable », pas de plantage | |
| 7.6 | Couper le mode avion | La copie hors ligne se met à jour toute seule (Logcat, filtre `CHIFAA`) | |

## Données fictives et éthique

| # | Vérification | OK |
|---|---|---|
| 8.1 | Fiches de démonstration marquées « Contenu fictif – non validé » | |
| 8.2 | Aucun numéro d'aide inventé : sans numéro saisi par l'équipe contenu (Gestion de l'annuaire → Numéros d'aide), la carte de détresse affiche une consigne sans numéro ; une fois saisi, le numéro s'affiche après synchronisation | |
| 8.3 | Aucun mot de passe ni clé dans le dépôt : `git status` ne montre ni `server/secrets/`, ni `.env`, ni `*.pem` ; les secrets sont dans le volume Docker | |
| 8.4 | Tableau de bord : un groupe de moins de 5 personnes affiche « < 5 » (chiffre masqué) | |

## Serveur et sécurité (section 6)

| # | Vérification | Résultat attendu | OK |
|---|---|---|---|
| 9.1 | Ouvrir `http://localhost:8443` (sans « s ») | Refusé : l'API ne parle que HTTPS | |
| 9.2 | Ouvrir `https://localhost:8443/docs` | Documentation OpenAPI de toutes les routes | |
| 9.3 | Dans `/docs`, appeler `GET /me/health` sans jeton | 401 `missing_token` | |
| 9.4 | Utilisatrice sans consentement santé : ouvrir Santé | Accès refusé ; l'API répond 403 `health_consent_required` (journal du serveur) | |
| 9.5 | Équipe contenu : tenter de valider une fiche (`POST /admin/kb/{id}/approve` dans `/docs`, avec son jeton) | 403 `insufficient_role` : le droit est vérifié par le serveur | |
| 9.6 | Tableau de bord B7 | Les valeurs d'un groupe de moins de 5 sont absentes de la réponse de l'API (pas seulement cachées à l'écran) | |
| 9.7 | `UPDATE access_log SET purpose = 'Other';` dans psql | Refusé par le déclencheur : le journal est en ajout seul | |
| 9.8 | `DELETE FROM staff WHERE staff_id = 'CR-01';` dans psql | Refusé : un membre se désactive, il ne se supprime pas | |
| 9.9 | `docker compose --profile test run --rm test` | Tous les tests de l'API passent (consentement, droits, fonctions) | |

