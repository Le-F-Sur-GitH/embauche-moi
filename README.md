# Target

App Android personnelle de **candidatures spontanées** assistées par IA : trouver des entreprises
pertinentes, les trier en swipe, générer une lettre sourcée, trouver le bon contact, envoyer après
validation explicite, suivre les réponses.

Règle d'or : **mieux vaut zéro candidature qu'une candidature fausse.**

Les choix techniques sont tracés dans [`DECISIONS.md`](DECISIONS.md), l'historique dans [`CHANGELOG.md`](CHANGELOG.md).

## État d'avancement

| Lot | Contenu | État |
|---|---|---|
| L0 | Squelette multi-module, Hilt, Room + SQLCipher, thème, navigation, CI | Fait |
| L1 | Profil, import CV, parsing IA, couche IA multi-fournisseurs | Fait |
| L2 | Campagnes et critères (NAF, ROME, zones, tailles, exclusions) | Fait |
| L3 | Sources API, filtres durs, WorkManager | Fait |
| L4 | Identification du site officiel, crawl, extraits | Fait |
| L5 | Scoring, contre-vérification, swipe entreprises | Fait |
| L6 | Lettres, contrôles, PDF / DOCX, dossiers, briefing | Fait |
| L7 | Recherche de contacts et niveaux de confiance | Fait |
| L8 | Boîtes mail, file d'envoi, swipe lettres | Fait |
| L9 | Suivi IMAP, classification, relances, appels entrants | Fait |
| L10 | Formulaires web, export, tableau de bord | Fait |
| L11 | Signaux France Travail / La Bonne Boîte / La bonne alternance | Fait |
| L12 | Durcissement et recette | Fait |

## Stack

Kotlin 2.4, Jetpack Compose + Material 3 (Material You), Hilt, Room + SQLCipher (clé protégée par
l'Android Keystore), DataStore + Tink, OkHttp, SDK Java Anthropic, PDFBox-Android, Navigation
Compose typée, kotlinx.serialization.
Android 10+ (minSdk 29), targetSdk 37. 100 % local, aucun serveur, aucune télémétrie.

## Modules

```
app                     Application, MainActivity, navigation globale
core/model              Modèle métier pur Kotlin (Siren, Exclusion...)
core/designsystem       Thème Target, états vide / chargement / erreur
core/database           Room + SQLCipher, DAO, passphrase Keystore
core/datastore          Secrets chiffrés (Tink + Keystore), préférences IA
core/data               Dépôts (profil, CV, campagnes, IA) et référentiels NAF / ROME / géo embarqués
core/network            Client HTTP, sources (Recherche d'entreprises, BODACC, BAN, Sirene, geo.api), crawler
core/ai                 Fournisseurs IA, runner de tâches, prompts versionnés (assets/prompts)
core/mail               SMTP / IMAP (Angus Mail)
core/documents          Lecture des CV PDF ; (L6) lettres PDF / DOCX, dossiers SAF
feature/profile         Profil et CV
feature/search          Campagnes, critères, recherche et résultats
feature/swipe           Tri des entreprises proposées (swipe)
feature/letters         Lettres, contrôles, dossiers de candidature, briefings
feature/outbox          Boîtes mail, validation des lettres, file d'envoi
feature/tracking        Suivi des réponses, relances, mode entretien des candidatures
feature/settings        Paramètres (clés IA, boîtes mail)
build-logic             Plugins Gradle de convention
```

Les features dépendent uniquement des modules `core`, jamais les unes des autres.

## Construire

Prérequis : JDK 17, Android SDK (platform 37). Créer `local.properties` avec `sdk.dir=...`
(fichier ignoré par git).

```bash
./gradlew ktlintCheck              # style
./gradlew testDebugUnitTest :core:model:test   # tests unitaires (JVM + Robolectric)
./gradlew :app:lintDebug           # Android lint
./gradlew :app:assembleDebug       # APK debug (id: io.github.lefsurgith.target.debug)
./gradlew :app:assembleRelease     # APK release R8, non signé
./gradlew ktlintFormat             # corrige le style automatiquement
```

La signature release se configure en local uniquement, aucun keystore n'est versionné.

## Utiliser l'IA

1. Paramètres > Fournisseurs d'IA : saisir une clé (elle est testée avant d'être enregistrée).
   Ollama : saisir l'adresse du serveur sur le réseau local.
2. Paramètres > Modèle par tâche : choisir le modèle de chaque tâche (et un secours si besoin).
3. Profil > Importer un CV : l'analyse se lance, puis vérifier et valider les informations.
4. Campagnes > Nouvelle campagne : renseigner les critères, puis "Enregistrer et marquer prête".
5. Campagnes > Rechercher : la recherche tourne en arrière-plan, une notification annonce le résultat.
6. Résultats > Lancer la notation (coût estimé affiché), puis onglet Tri.
7. Onglet Lettres : choisir le dossier de rangement, générer la lettre (un ou plusieurs tons), le
   briefing, puis créer le dossier de candidature.
8. Onglet Envoi : ajouter une boîte mail (testée), puis valider les lettres une par une.
9. Onglet Suivi : réponses classées, entretiens, relances, liste à rappeler, mode entretien,
   tableau de bord et export XLSX / CSV. Widget d'écran d'accueil disponible.

## Données ouvertes utilisées

NAF rév. 2 (INSEE), ROME (France Travail), régions et départements (geo.api.gouv.fr), sous
Licence Ouverte / Etalab. En ligne : API Recherche d'entreprises, BODACC (DILA), BAN (IGN
Géoplateforme), Sirene (INSEE, clé facultative). Reconstruction : `tools/referential/build_referentials.py`.

## Sécurité et données personnelles

- Aucune clé API, mot de passe, CV ou donnée personnelle dans le dépôt (`.gitignore` strict).
- Clés API chiffrées (Tink, clé maîtresse dans le Keystore), jamais réaffichées ni journalisées.
- Le journal des appels IA ne contient ni prompt ni réponse.
- Base chiffrée (SQLCipher), passphrase aléatoire de 32 octets chiffrée par une clé AES-GCM non
  exportable de l'Android Keystore, stockée hors sauvegarde.
- Sauvegarde Android et transfert d'appareil désactivés (`dataExtractionRules`).
- Aucun log en release.

## Recette (section 11.2 du cahier des charges)

| Critère | Comment c'est garanti | Preuve |
|---|---|---|
| Aucune candidature envoyée sans swipe droit | Seule `Outbox.queue` (bouton Envoyer d'une lettre) crée un envoi | `OutboxTest.acceptanceNothingLeavesWithoutARightSwipe` |
| 0 doublon SIREN sur la période | Historique vérifié à la mise en file et juste avant l'envoi | `acceptanceNoDuplicateSirenAcrossCampaigns` |
| 100 % des envois : SIREN et domaine validés | Site validé par SIREN obligatoire ; adresse d'un autre domaine jamais utilisée | `siteValidatedByNameOnlyIsNeverSentTo`, `acceptanceNeverToAnAddressOnAnotherDomain` |
| 100 % des lettres passent les contrôles 5.3 | Une lettre non READY ne part pas, même modifiée après mise en file | `LetterChecksTest`, `acceptanceABlockedLetterNeverLeaves` |
| Reprise d'une recherche après arrêt | Phase et page sauvegardées, WorkManager reprend | `CompanySearchEngineTest.searchResumesFromTheSavedPageAfterAnOutage` |
| Envoi Yahoo de bout en bout | Testé contre un vrai serveur SMTP/IMAP local (GreenMail) | `MailClientTest`, `OutboxTest`, `ReplyTrackerTest` |
| CI : lint, ktlint, tests, build release | GitHub Actions à chaque PR | `.github/workflows/ci.yml` |

Pièges obligatoires (11.1), tous rejetés ou bloqués : homonymes (`HardFiltersTest`), mentions légales
avec un autre SIREN (`SiteTest`), liquidation (`HardFiltersTest`), NAF hors liste à activité proche
(`HardFiltersTest`), lettre citant une autre entreprise (`LetterChecksTest`), adresse sur un autre
domaine (`ContactFinderTest`, `OutboxTest`).

À vérifier sur un vrai téléphone, avec de vrais comptes (impossible en test automatique) :
1. Yahoo : mot de passe d'application, test de connexion, envoi réel vers une adresse à soi, copie dans
   "Envoyés", réponse reçue puis classée.
2. Clés IA : une notation et une lettre réelles (build release, pour valider les règles R8 du SDK).
3. France Travail et La bonne alternance avec de vrais identifiants : une recherche affiche des signaux
   ou un incident lisible dans Paramètres.
4. Formulaire d'un site réel : champs préremplis, rien n'est soumis sans le bouton du site.
5. Rôle de filtrage d'appels : appel depuis un numéro publié, notification sans blocage de l'appel.
