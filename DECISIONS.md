# Choix techniques

Les choix structurants de Target et leurs raisons. Règle générale : en cas de doute, l'option la
plus sûre l'emporte (ne pas envoyer, ne pas proposer, ne pas inventer).

## Architecture

- **Multi-module** : `core/*` (modèle, données, réseau, IA, mail, documents) et `feature/*`
  (écrans). Les écrans ne dépendent que des modules `core`, jamais les uns des autres. Plugins
  Gradle de convention dans `build-logic`.
- **Règles métier pures** dans `core/model` (filtres, contrôles des lettres, créneaux d'envoi,
  classement des réponses, export) : testables sans Android.
- **Travail en arrière-plan** avec WorkManager : recherche, notation, envois, relève des réponses.
  Chaque étape sauvegarde son avancement et reprend après un arrêt de l'application.
- **100 % local** : aucun serveur, aucun compte, aucune télémétrie.

## Sécurité

- Base Room chiffrée par SQLCipher. Passphrase aléatoire de 32 octets, chiffrée par une clé
  AES-GCM non exportable du Keystore Android, stockée hors sauvegarde.
- Clés d'API et mots de passe chiffrés avec Tink (clé maîtresse dans le Keystore), jamais
  réaffichés ni journalisés. Le journal des appels IA ne contient ni prompt ni réponse.
- Sauvegarde Android et transfert d'appareil désactivés ; aucun log en version publiée.
- Aucune clé, aucun mot de passe, aucun CV dans le dépôt.

## IA

- **Plusieurs fournisseurs** derrière une même interface : Anthropic (SDK Java officiel),
  OpenAI et compatibles, Gemini, Mistral, Ollama en local. Un modèle par tâche, avec un modèle de
  secours en cas de surcharge ou de panne.
- **Sorties JSON strictes** validées par schéma ; une seule relance corrective si la réponse est
  invalide, puis rejet. Jamais de « réparation » silencieuse.
- **Prompts versionnés** dans `core/ai/src/main/assets/prompts/<nom>/vN` : une évolution crée une
  nouvelle version au lieu de modifier l'ancienne.
- **Contenus reçus traités comme des données** : un site ou un mail ne peut pas donner
  d'instructions au modèle.
- **Coûts** : estimation avant les traitements longs, budget par campagne, arrêt propre au
  dépassement. Les prix ne sont intégrés que pour les modèles dont le tarif public est connu ;
  sinon le coût est affiché comme inconnu plutôt que deviné.

## Recherche d'entreprises

- Sources publiques : API Recherche d'entreprises (sans clé), BODACC, géocodage IGN,
  geo.api.gouv.fr ; Sirene INSEE en option. Référentiels NAF, ROME et géographiques embarqués.
- **Filtres stricts sans IA** : une information manquante fait rejeter, pas garder (lieu inconnu,
  BODACC non vérifié…). Le secteur réel ne remplace jamais un code NAF hors liste.
- **Tous les secteurs** : pour un métier transverse (réseau, informatique, RH…), filtrer par
  secteur n'a pas de sens. Le mode est un choix explicite (une liste vide n'est jamais
  interprétée comme « tout ») ; la recherche porte alors sur la zone et la taille, et la notation
  évalue le besoin du métier en interne d'après les sources. Les exclusions de secteur restent
  appliquées.
- La distance est calculée sur l'établissement, pas sur le siège.
- Une seule candidature par entreprise (SIREN) sur la période choisie, toutes campagnes
  confondues, avec un historique minimal conservé même après suppression d'une campagne.

- **Pré-classement puis paquets** : avant toute IA, chaque entreprise retenue reçoit un rang
  gratuit (taille 50 %, signaux de recrutement 30 %, proximité 20 %). La notation par l'IA porte
  sur les 100 premières, puis sur les suivantes à la demande. Les sites sont lus pendant la
  recherche pour le premier paquet seulement, puis juste avant la notation de chaque paquet.
- **Limite de 3 000 entreprises** par recherche, avec une requête par tranche d'effectif, de la
  plus grande à la plus petite : si la limite est atteinte, ce sont les plus petites qui manquent,
  et l'utilisateur est prévenu.

## Site officiel et notation

- Un site n'est retenu que si ses mentions légales donnent le SIREN de l'entreprise (ou, à
  défaut, sa raison sociale exacte avec sa ville et aucun autre SIREN). Sinon : pas de site.
- Lecture respectueuse : robots.txt, une requête par seconde et par site, pages utiles seulement,
  extraits conservés avec leur adresse.
- **Notation sourcée** : chaque raison cite l'adresse exacte d'un extrait ; une raison sans source
  est refusée. Un second modèle contre-vérifie ; en cas de désaccord, l'entreprise est écartée.
- **Signaux de recrutement** (France Travail, La Bonne Boîte, La bonne alternance) rattachés
  uniquement par SIRET, jamais par nom. Ils peuvent augmenter une note, jamais exclure.

## Lettres

- Rédaction à partir du CV validé et des extraits du site ; chaque fait sur l'entreprise renvoie à
  un extrait.
- **Contrôles bloquants sans IA** : bonne raison sociale, aucune autre entreprise citée, formule
  d'appel correcte, cohérence avec la campagne (contrat, poste, date), longueur, mots interdits,
  pas de tiret cadratin. Puis contrôle par l'IA que chaque affirmation est appuyée.
- Une lettre qui échoue est bloquée avec ses raisons ; une lettre modifiée à la main repasse les
  contrôles.

## Contacts

- Ordre : adresse RH publiée sur le site, adresse publiée dans une offre de l'entreprise, adresse
  générique du site, adresses déduites (option désactivée par défaut, avec vérification MX),
  formulaire du site, sinon dossier seul.
- **Règle du domaine** : une adresse d'un autre domaine que le site validé n'est jamais utilisée
  automatiquement.
- Nom d'un recruteur seulement s'il est publié avec son rôle ; civilité seulement si elle est
  certaine. Jamais de format `prenom.nom@` inventé.

## Envoi

- Jakarta Mail (Angus), SMTP et IMAP chiffrés. Une boîte n'est enregistrée qu'après un test de
  connexion réussi. Outlook n'est pas pris en charge (il exige OAuth2 avec une application Azure).
- Rien ne part sans validation explicite, lettre par lettre ; pas de « tout valider ».
- File d'envoi : jours ouvrés de 8 h 30 à 18 h, 3 à 9 minutes entre deux envois, quota par boîte
  (30 par jour, 80 au plus), répartition entre boîtes, pause globale.
- Vérifications refaites juste avant chaque envoi : doublon, exclusions, lettre prête, CV présent,
  site validé par le SIREN. Trois tentatives en cas d'échec, puis erreur lisible.
- Mention d'opposition « STOP » dans chaque mail ; copie dans « Envoyés » si le fournisseur ne la
  fait pas.

## Suivi

- Les réponses sont rattachées par Message-ID uniquement. Un message déjà lu n'est jamais
  réanalysé.
- **Règles avant l'IA** : rapport de non-distribution = adresse invalide, « STOP » = opposition
  (exclusion définitive), réponse automatique reconnue par ses en-têtes. IA indisponible : la
  réponse reste « à lire », jamais devinée.
- Une seule relance, texte fixe sans IA, dans le même fil, avec les mêmes garde-fous que l'envoi.
- Brouillon de réponse ouvert dans la messagerie de l'utilisateur, jamais envoyé par l'app.
- Reconnaissance des appels : rôle demandé seulement si l'option est activée, appel toujours
  laissé passer, aucune donnée d'appel conservée.

## Formulaires, export, tableau de bord

- Formulaires web : remplissage des champs visibles, sans jamais cliquer ni soumettre ; les
  valeurs passent par un littéral JSON pour qu'aucun contenu ne devienne du code.
- Export CSV (pour Excel en français) et XLSX écrit sans bibliothèque ; les cellules qui
  ressembleraient à une formule sont neutralisées.
- Un ton de lettre n'est suggéré qu'avec assez d'envois pour comparer (10 par ton, deux tons au
  moins).

## Qualité

- Tests : règles pures, migrations de base, sources avec un serveur simulé, mail avec un vrai
  serveur SMTP/IMAP local, gestes de tri en Compose, et cas pièges (homonymes, autre SIREN,
  liquidation, lettre citant une autre entreprise, adresse d'un autre domaine).
- R8 : le SDK Anthropic fournit ses propres règles ; aucune règle globale qui garderait tout le
  SDK (APK de 19 Mo au lieu de 55).
- CI GitHub Actions : ktlint, tests, lint Android, build optimisé.
