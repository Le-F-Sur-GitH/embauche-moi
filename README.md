# Target

**Des candidatures spontanées ciblées, préparées par l'IA, envoyées seulement quand vous le décidez.**

Target est une application Android qui trouve les entreprises qui correspondent à votre profil, vous
les présente à trier d'un geste, rédige pour chacune une lettre de motivation fondée sur des
informations vérifiées, trouve le bon contact, puis suit les réponses.

Principe : **mieux vaut zéro candidature qu'une candidature fausse.** Aucune information n'est
inventée, aucun mail ne part sans votre accord, lettre par lettre.

[**Télécharger la dernière version (APK)**](https://github.com/Le-F-Sur-GitH/target/releases/latest)

---

## Fonctionnalités

### Trouver les bonnes entreprises
- Campagnes de recherche : contrat (alternance, stage, CDI…), métiers, secteurs, zone
  géographique, taille d'entreprise, exclusions.
- Option « Tous les secteurs » pour les métiers présents partout (réseau, informatique, RH…) :
  l'IA juge si l'entreprise a besoin de ce métier en interne, quel que soit son secteur.
- Données publiques officielles : API Recherche d'entreprises, répertoire Sirene, BODACC (les
  entreprises en procédure collective sont écartées), géolocalisation des établissements.
- Site officiel de chaque entreprise vérifié par ses mentions légales (SIREN), jamais deviné.
- Note de pertinence par l'IA, chaque argument cité avec sa source, puis contre-vérifiée par un
  second modèle. Signaux de recrutement France Travail, La Bonne Boîte et La bonne alternance.

- Pré-classement gratuit des entreprises (taille, recrutement en cours, distance) puis notation
  par paquets de 100, les plus prometteuses d'abord : vous ne payez que ce qui vous sert.

### Trier d'un geste
- Les entreprises retenues s'affichent en cartes : à droite pour garder, à gauche pour écarter,
  vers le haut pour le détail.

### Des lettres sans invention
- Lettre et mail d'accompagnement rédigés à partir de votre CV et du site de l'entreprise, en
  quatre tons au choix.
- Contrôles automatiques avant tout envoi : bonne raison sociale, aucune autre entreprise citée,
  faits sourcés, longueur, cohérence avec la campagne. Une lettre qui échoue est bloquée.
- Export en PDF et Word, dossier de candidature complet par entreprise.
- Briefing de l'entreprise à lire en 30 secondes avant un appel.

### Envoyer en toute maîtrise
- Boîtes mail Yahoo, Gmail, iCloud, Orange, Free, SFR, La Poste ou serveur personnalisé, avec
  test de connexion obligatoire.
- Validation lettre par lettre, envois espacés aux heures de bureau, quota quotidien, pause en
  un geste, copie dans vos « Envoyés ».
- Une seule candidature par entreprise sur la période choisie, et uniquement à une adresse du
  domaine officiel de l'entreprise.
- Formulaires de contact des sites préremplis : c'est vous qui cliquez sur « Envoyer ».

### Suivre les réponses
- Réponses lues et classées : entretien, réponse positive, refus, réponse automatique,
  opposition, adresse invalide.
- Une relance automatique dans le même fil après 10 jours ouvrés (réglable, désactivable).
- « STOP » respecté : l'entreprise n'est plus jamais contactée.
- Entretien proposé : ajout à l'agenda, rappel la veille, mode entretien avec pitch de
  30 secondes et vos 3 points forts pour cette entreprise.
- Reconnaissance des appels d'une entreprise contactée (option), sans jamais bloquer un appel.
- Tableau de bord, statistiques par ton de lettre et par secteur, export XLSX / CSV, widget.

---

## Installer

1. Téléchargez `Target-x.y.z.apk` depuis la page
   [Releases](https://github.com/Le-F-Sur-GitH/target/releases/latest).
2. Ouvrez le fichier sur votre téléphone et autorisez l'installation si Android le demande.
3. Au premier lancement, la carte « Pour bien démarrer » vous guide : profil et CV, clé IA, boîte
   mail.

Android 10 ou plus récent.

## Démarrer

1. **Profil** : importez votre CV (PDF), vérifiez les informations extraites.
2. **Paramètres** : ajoutez une clé d'un fournisseur d'IA (Anthropic, OpenAI, Gemini, Mistral,
   Ollama en local…) et choisissez un modèle par tâche.
3. **Campagnes** : créez une campagne, lancez la recherche, puis la notation.
4. **Tri** : gardez ou écartez les entreprises proposées.
5. **Lettres** : générez les lettres et les dossiers de candidature.
6. **Envoi** : ajoutez votre boîte mail, validez les lettres une par une.
7. **Suivi** : réponses, relances, entretiens, tableau de bord.

## Vie privée

- Tout reste sur votre téléphone : aucun serveur, aucun compte, aucune télémétrie.
- Base de données chiffrée, clés et mots de passe chiffrés par le Keystore Android, jamais
  réaffichés.
- Seuls partent vers l'extérieur : les requêtes aux services publics de données, les appels au
  fournisseur d'IA que vous choisissez, et les mails que vous validez.
- Sauvegarde Android désactivée pour ne pas copier vos données ailleurs.

---

## Développement

Kotlin, Jetpack Compose et Material 3, Hilt, Room et SQLCipher, WorkManager, OkHttp, Jakarta Mail,
PDFBox. Android 10+ (minSdk 29), targetSdk 37.

Prérequis : JDK 17 et le SDK Android. Indiquez son chemin dans `local.properties`
(`sdk.dir=...`, fichier non versionné).

```bash
./gradlew :app:assembleDebug                    # APK de développement
./gradlew testDebugUnitTest :core:model:test    # tests
./gradlew ktlintCheck :app:lintDebug            # style et lint
./gradlew :app:assembleRelease                  # APK optimisé
```

Pour signer une version, créez un fichier `keystore.properties` (non versionné) à la racine :

```properties
storeFile=/chemin/vers/cle.jks
storePassword=...
keyAlias=target
keyPassword=...
```

### Organisation

```
app                 Application, navigation, widget
core/model          Modèle métier et règles pures (filtres, contrôles des lettres, envois)
core/database       Base Room chiffrée
core/datastore      Préférences et secrets chiffrés
core/network        Sources de données publiques, crawler respectueux (robots.txt)
core/ai             Fournisseurs d'IA et prompts versionnés
core/mail           SMTP et IMAP
core/documents      Lecture des CV, lettres PDF et Word
core/data           Logique de l'application (recherche, notation, lettres, envoi, suivi)
feature/*           Écrans : profil, campagnes, tri, lettres, envoi, suivi, paramètres
```

Les choix techniques sont expliqués dans [`DECISIONS.md`](DECISIONS.md), les versions dans
[`CHANGELOG.md`](CHANGELOG.md).

## Données ouvertes

NAF rév. 2 et Sirene (INSEE), ROME et offres d'emploi (France Travail), BODACC (DILA), Base
Adresse Nationale et Géoplateforme (IGN), découpage administratif (geo.api.gouv.fr), sous
Licence Ouverte / Etalab.
