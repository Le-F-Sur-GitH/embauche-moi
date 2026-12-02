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

- **Clé de la base sans étirement** : la clé est un secret aléatoire de 32 octets protégé par le
  Keystore, pas un mot de passe humain ; l'étirement PBKDF2 de SQLCipher (256 000 tours, 1,5 s à
  chaque démarrage) ne protégeait rien. La même clé est fournie en clé brute. Les bases existantes
  sont converties une fois (`changePassword`), avec un repère ; si la conversion est interrompue,
  les deux formats sont essayés, aucune donnée n'est perdue.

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
- **Réflexion des modèles Gemini** : les modèles qui « réfléchissent » (Gemini 2.5 et suivants)
  reçoivent un budget de réflexion selon l'effort demandé (aucune réflexion pour Flash sur une tâche
  simple, 512 jetons pour la notation, le minimum imposé pour Pro), ajouté à la longueur maximale
  de la réponse pour qu'une réponse ne soit jamais coupée par la réflexion.
- **Crédit épuisé** : un refus pour quota, crédit ou facturation (429, 402 ou 403 avec ces mots)
  n'est pas une surcharge passagère : il n'est pas réessayé, la notation s'arrête avec une
  explication et les entreprises restent à noter. Une notation ne s'arrête jamais sans notification.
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

- **Logos** : pris uniquement sur un site validé : icône déclarée pour les téléphones, icônes du
  manifeste du site, grandes icônes, image marquée « logo » ou lien vers l'accueil (jamais une
  image d'en-tête quelconque, souvent une photo), puis favicon. robots.txt respecté, 300 Ko au plus.
  Chaque image est décodée (PNG, JPEG, WebP, ICO, SVG dessiné sans exécution de script), vérifiée
  (48 px au moins, proportions jusqu'à 6 pour 1) et réenregistrée en PNG dans les fichiers privés
  de l'appli ; si elle ne convient pas, le candidat suivant est essayé. Les entreprises déjà
  trouvées reçoivent leur logo par une tâche de fond, une seule fois. Mesure sur des sites réels
  lisibles : environ 8 logos sur 10.
- **Notation en parallèle** : 8 entreprises à la fois. La première est notée seule pour connaître
  son coût ; ensuite une entreprise ne démarre que si la dépense plus le coût probable des notations
  en cours reste sous le budget. La contre-vérification ne sert qu'à bloquer une proposition : elle
  n'est plus demandée pour une entreprise déjà rejetée ou sous le seuil.

- Un site n'est retenu que si ses mentions légales donnent le SIREN de l'entreprise (ou, à
  défaut, sa raison sociale exacte avec sa ville et aucun autre SIREN). Sinon : pas de site.
- Lecture respectueuse : robots.txt, une requête par seconde et par site, 7 pages utiles au plus,
  extraits conservés avec leur adresse.
- **Notation sourcée** : chaque raison cite l'adresse exacte d'un extrait ; une raison sans source
  est refusée. Un second modèle contre-vérifie ; en cas de désaccord, l'entreprise est écartée.
- **Candidature en nombre** : la notation écarte les cibles clairement inadaptées, elle ne
  sélectionne pas les cibles parfaites. Une information absente rend un critère neutre ; le rejet
  exige un motif net tiré des sources. La contre-vérification ne bloque que les erreurs graves et
  laisse passer en cas de doute. Seuil par défaut 50 (minimum 30), paquets de 300. Le tri par
  l'utilisateur et la validation lettre par lettre restent le filtre final.
  Les adresses sont comparées sans tenir compte de « www », du protocole ni de la barre finale ;
  une raison sans source fournie est retirée, la note n'échoue que s'il n'en reste aucune.
- **Erreur du fournisseur pendant la notation** : clé refusée, crédit épuisé ou requête rejetée
  (modèle retiré, paramètre refusé) concernent toutes les entreprises. La notation s'arrête avec
  un message, sans juger personne ; les entreprises déjà marquées « notation impossible » pour
  cette raison sont remises à noter au lancement suivant. Une réponse inexploitable, elle, reste
  un jugement sur l'entreprise. Le détail des entreprises écartées par l'IA est visible dans les
  résultats de la campagne.
- **Signaux de recrutement** (France Travail, La Bonne Boîte, La bonne alternance) rattachés
  uniquement par SIRET, jamais par nom. Ils peuvent augmenter une note, jamais exclure.

## Identité et parcours

- **Identité Embauche-moi** : une seule apparence sombre (bleu nuit, bleu électrique, jaune
  soleil), quel que soit le réglage du téléphone, pour une marque reconnaissable. Polices
  Bricolage Grotesque (titres) et Inter (texte), incluses dans l'application (licence OFL).
- **Trois onglets** : Accueil, Tri, Candidatures. Les vues Lettres, À envoyer et Suivi restent des
  écrans distincts, réunis sous un même onglet avec un sélecteur en haut.
- **Recherche en une étape** : la recherche et la notation sont deux tâches de fond enchaînées
  sous un même nom ; la progression affichée les couvre toutes les deux (30 % pour la recherche,
  70 % pour la notation).
- **Postuler en masse** : sélectionner les entreprises cochées puis écrire leurs lettres par une
  tâche de fond, quatre à la fois. Une lettre impossible (pas d'extrait de site, contrôles
  bloquants) est sautée ; un réglage manquant arrête tout avec une notification. Rien n'est
  envoyé sans « Tout envoyer » ou une validation lettre par lettre.
- **Profil d'employeur du métier** : un appel à l'IA par recherche (modèle de « Correspondance
  secteurs NAF ») donne les divisions NAF cœur (taille minimale, souvent 10 salariés), hôtes
  (taille minimale pour avoir le poste en interne, souvent 100 salariés) et exclues (sauf à partir
  de 500 salariés). Il oriente la collecte, filtre ce qui n'est pas réalisable et pondère le
  classement (cœur 1 ; hôte 0,75 ; autre 0,45 ; exclue 0,1). Sans profil (pas de métier, IA
  indisponible), la recherche suit les seuls critères de l'utilisateur.
- **Alternance** : poids du classement 35 % métier, 25 % distance, 15 % taille, 25 % signal de
  recrutement (recruteurs d'alternants de La bonne alternance).
- **Classement** : 40 % lien métier et activité (code NAF parmi ceux que l'IA associe au métier :
  1 ; même division : 0,6), 30 % distance, 20 % taille, 10 % signal de recrutement. Agences
  d'intérim et cabinets de recrutement (NAF 78.1, 78.2, 78.3) exclus d'office sauf choix explicite.
  Collecte plafonnée à 1 500 entreprises, activités du métier d'abord ; notation par 100.
- **Lettres** : structure en quatre temps (accroche sur un fait sourcé de l'entreprise, preuves
  tirées du CV, projet commun et cadre pratique, demande d'entretien), 220 à 320 mots, d'après
  les guides de La Poste, L'Étudiant et makesense. Deux essais au plus ; relecture en effort
  réduit ; contacts lus une fois par entreprise.
- **Logos** : site officiel, puis Wikidata par SIREN (propriété P1616, logo P154), puis le
  service d'icônes public sur le site connu. Les images de moins de 48 px sont refusées.

## Envoi par l'appli mail du téléphone

- Yahoo réserve l'accès IMAP et SMTP par « Se connecter avec Yahoo » aux applications qu'il
  approuve une à une ; un mot de passe d'application peut être refusé. Solution qui marche
  toujours : ouvrir chaque mail tout prêt dans l'appli Yahoo Mail (partage Android avec la lettre
  et le CV en pièces jointes, via un FileProvider sur le cache), l'utilisateur appuie sur Envoyer,
  puis confirme. Les réponses à ces mails ne sont pas relevées automatiquement (pas d'accès IMAP).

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

## Interface

- Identité propre plutôt que les couleurs du fond d'écran (Material You), pour une appli
  reconnaissable (voir « Identité et parcours »).
- Chaque geste de tri a son bouton et son action d'accessibilité ; un geste court ne décide rien.
- La version de développement contient un jeu de données fictif (entreprises et personnes
  inventées) pour voir tous les écrans sans clé ni compte ; il n'existe pas dans la version publiée.
- Écrans intérieurs : mêmes briques partout (carte de marque, titre de section, bouton dégradé
  pour l'action principale, écran vide animé) plutôt qu'un style par écran, pour rester cohérent
  quand l'appli évolue.
- Un écran vide ne montre que l'essentiel : les réglages secondaires (suivi, pause d'envoi, file
  vide) n'apparaissent que lorsqu'ils servent.
- Choisir une section des Candidatures mène toujours à cette section, sans restaurer l'ancienne
  pile de l'onglet (qui pouvait finir sur une autre section).

## Qualité

- Tests : règles pures, migrations de base, sources avec un serveur simulé, mail avec un vrai
  serveur SMTP/IMAP local, gestes de tri en Compose, et cas pièges (homonymes, autre SIREN,
  liquidation, lettre citant une autre entreprise, adresse d'un autre domaine).
- R8 : le SDK Anthropic fournit ses propres règles ; aucune règle globale qui garderait tout le
  SDK (APK de 19 Mo au lieu de 55).
- CI GitHub Actions : ktlint, tests, lint Android, build optimisé.
