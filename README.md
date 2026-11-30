# Target

App Android personnelle de **candidatures spontanées** assistées par IA : trouver des entreprises
pertinentes, les trier en swipe, générer une lettre sourcée, trouver le bon contact, envoyer après
validation explicite, suivre les réponses.

Règle d'or : **mieux vaut zéro candidature qu'une candidature fausse.**

Les choix techniques sont tracés dans [`DECISIONS.md`](DECISIONS.md), l'historique dans [`CHANGELOG.md`](CHANGELOG.md).

## État d'avancement

| Lot | Contenu | État |
|---|---|---|
| L0 | Squelette multi-module, Hilt, Room + SQLCipher, thème, navigation, CI | En cours de revue |
| L1 | Profil, import CV, parsing IA, couche IA multi-fournisseurs | A faire |
| L2 | Campagnes et critères (NAF, ROME, zones, tailles, exclusions) | A faire |
| L3 | Sources API, filtres durs, WorkManager | A faire |
| L4 | Identification du site officiel, crawl, extraits | A faire |
| L5 | Scoring, contre-vérification, swipe entreprises | A faire |
| L6 | Lettres, contrôles, PDF / DOCX, dossiers, briefing | A faire |
| L7 | Recherche de contacts et niveaux de confiance | A faire |
| L8 | Boîtes mail, file d'envoi, swipe lettres | A faire |
| L9 | Suivi IMAP, classification, relances, appels entrants | A faire |
| L10 | Formulaires web, export, tableau de bord | A faire |
| L11 | Signaux France Travail / La Bonne Boîte / La bonne alternance | A faire |
| L12 | Durcissement et recette | A faire |

## Stack

Kotlin 2.4, Jetpack Compose + Material 3 (Material You), Hilt, Room + SQLCipher (clé protégée par
l'Android Keystore), Navigation Compose typée, WorkManager, kotlinx.serialization.
Android 10+ (minSdk 29), targetSdk 37. 100 % local, aucun serveur, aucune télémétrie.

## Modules

```
app                     Application, MainActivity, navigation globale
core/model              Modèle métier pur Kotlin (Siren, Exclusion...)
core/designsystem       Thème Target, états vide / chargement / erreur
core/database           Room + SQLCipher, DAO, passphrase Keystore
core/network            (L3) Sources API, crawler
core/ai                 (L1) Fournisseurs IA, prompts versionnés
core/mail               (L8) SMTP / IMAP
core/documents          (L6) PDF, DOCX, dossiers SAF
feature/profile         Profil et CV
feature/search          Campagnes et recherche
feature/swipe           Tri des entreprises
feature/letters         Lettres et validation
feature/outbox          File d'envoi
feature/tracking        Suivi des candidatures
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

## Sécurité et données personnelles

- Aucune clé API, mot de passe, CV ou donnée personnelle dans le dépôt (`.gitignore` strict).
- Base chiffrée (SQLCipher), passphrase aléatoire de 32 octets chiffrée par une clé AES-GCM non
  exportable de l'Android Keystore, stockée hors sauvegarde.
- Sauvegarde Android et transfert d'appareil désactivés (`dataExtractionRules`).
- Aucun log en release.
