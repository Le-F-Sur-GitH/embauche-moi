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
| L3 | Sources API, filtres durs, WorkManager | En cours de revue |
| L4 | Identification du site officiel, crawl, extraits | En cours de revue |
| L5 | Scoring, contre-vérification, swipe entreprises | En cours de revue |
| L6 | Lettres, contrôles, PDF / DOCX, dossiers, briefing | En cours de revue |
| L7 | Recherche de contacts et niveaux de confiance | En cours de revue |
| L8 | Boîtes mail, file d'envoi, swipe lettres | En cours de revue |
| L9 | Suivi IMAP, classification, relances, appels entrants | A faire |
| L10 | Formulaires web, export, tableau de bord | En cours de revue |
| L11 | Signaux France Travail / La Bonne Boîte / La bonne alternance | En cours de revue |
| L12 | Durcissement et recette | A faire |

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
