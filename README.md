<p align="center">
  <img src="docs/images/icone.png" width="96" alt="Icône d'Embauche-moi">
</p>

<h1 align="center">Embauche-moi</h1>

<p align="center">
  <strong>Grand fou.</strong><br>Des candidatures spontanées en nombre : un bouton pour chercher, un geste pour postuler, l'IA écrit les lettres, tu relis avant l'envoi.
</p>

<p align="center">
  <a href="https://github.com/Le-F-Sur-GitH/embauche-moi/releases/latest"><img src="https://img.shields.io/github/v/release/Le-F-Sur-GitH/embauche-moi?label=version&color=2F6BFF" alt="Version"></a>
  <a href="https://github.com/Le-F-Sur-GitH/embauche-moi/actions/workflows/ci.yml"><img src="https://github.com/Le-F-Sur-GitH/embauche-moi/actions/workflows/ci.yml/badge.svg" alt="Vérifications automatiques"></a>
  <img src="https://img.shields.io/badge/Android-10%2B-0F766E" alt="Android 10 ou plus">
  <img src="https://img.shields.io/badge/donn%C3%A9es-100%25%20sur%20le%20t%C3%A9l%C3%A9phone-E0571F" alt="Données 100 % sur le téléphone">
</p>

<p align="center">
  <a href="https://github.com/Le-F-Sur-GitH/embauche-moi/releases/latest"><strong>Télécharger l'application</strong></a>
  ·
  <a href="#installer">Installer</a>
  ·
  <a href="#configurer-sa-boîte-mail">Configurer sa boîte mail</a>
</p>


Target est une application Android qui trouve les entreprises qui correspondent à votre profil, vous
les présente à trier d'un geste, rédige pour chacune une lettre de motivation fondée sur des
informations vérifiées, trouve le bon contact, puis suit les réponses.

Principe : **mieux vaut zéro candidature qu'une candidature fausse.** Aucune information n'est
inventée, aucun mail ne part sans votre accord, lettre par lettre.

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

- Un seul bouton « C'est parti » : recherche, lecture des sites, logos et notation de toutes les
  entreprises s'enchaînent en arrière-plan, pendant qu'une usine à gaz animée tourne à l'écran.

### Trier en un geste
- Les entreprises notées arrivent dans une liste déjà cochée, de la meilleure note à la moins
  bonne. Tu décoches celles qui ne te plaisent pas, puis « Postuler aux N » : toutes les lettres
  sont rédigées en arrière-plan. Le tri carte par carte reste disponible.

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


## Installer

1. Téléchargez `EmbaucheMoi-x.y.z.apk` depuis la page
   [Releases](https://github.com/Le-F-Sur-GitH/embauche-moi/releases/latest).
2. Ouvrez le fichier sur votre téléphone et autorisez l'installation si Android le demande.
3. Au premier lancement, l'accueil liste ce qui manque encore : profil et CV, clé IA, boîte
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

## Configurer sa boîte mail

Pour envoyer vos candidatures, Target se connecte à votre boîte mail avec un **mot de passe
d'application** : un mot de passe spécial, créé par votre messagerie pour Target seulement. Votre
vrai mot de passe n'est jamais demandé, et vous pouvez supprimer ce mot de passe d'application à tout
moment depuis votre compte.

### Yahoo

1. Activez la **vérification en deux étapes** : compte Yahoo, « Sécurité du compte ».
2. Toujours dans « Sécurité du compte », rubrique **« Connexions externes »**, choisissez
   **« Créer un mot de passe d'application »**, nommez-le Target et copiez les 16 lettres affichées.
3. Dans Target : onglet **Envoi**, « Ajouter une boîte », Yahoo, collez les 16 lettres, puis
   **« Tester et ajouter »**.

> Si la rubrique « Connexions externes » n'apparaît pas : Yahoo la cache quelques jours après un
> changement de mot de passe ou l'activation de la vérification en deux étapes. Utilisez votre
> navigateur habituel (pas en navigation privée) et réessayez deux ou trois jours plus tard.

### Gmail

1. Activez la **validation en deux étapes** sur votre compte Google.
2. Allez dans « Sécurité », puis **« Mots de passe des applications »**, créez-en un pour Target et
   copiez le code de 16 lettres.
3. Dans Target : onglet **Envoi**, « Ajouter une boîte », Gmail, collez le code, puis « Tester et
   ajouter ».

Orange, Free, SFR, La Poste, iCloud et les serveurs personnalisés sont aussi pris en charge.
Outlook et Hotmail ne le sont pas encore.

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
