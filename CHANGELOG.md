# Changelog

Toutes les évolutions notables de Target sont listées ici. Format inspiré de
[Keep a Changelog](https://keepachangelog.com/fr/1.1.0/), versions selon
[Semantic Versioning](https://semver.org/lang/fr/).

## [1.9.0] - 2026-12-02

### Modifié
- Écrans intérieurs au style de l'Accueil : cartes bleu nuit bordées, titres de section, bouton
  dégradé pour l'action principale (enregistrer la recherche, le profil, valider le CV).
- Écrans vides et d'erreur animés (icône qui flotte dans un halo) avec un vrai bouton d'action.
- Fiche entreprise : en-tête avec logo, distance, taille et activité en pastilles.
- Suivi : gros chiffres (envoyées, taux de réponse, entretiens) ; réglages repliés ; choix des
  relances et de la relève en pastilles claires.
- À envoyer : carte « Aucune lettre prête », la pause et la file d'envoi n'apparaissent que si
  elles servent.

### Corrigé
- Depuis le Suivi, toucher « À envoyer » (ou une notification) restait sur le Suivi.

## [1.8.0] - 2026-12-02

### Ajouté
- Mise en route en trois écrans au premier lancement : brancher l'IA (une clé Gemini, les modèles
  sont choisis tout seuls), importer son CV et se présenter, dire son métier et sa zone.
- Les modèles d'IA sont choisis automatiquement parmi les plus récents ; un modèle retiré par le
  fournisseur est remplacé sans intervention.
- Les lettres des 20 entreprises les mieux notées sont rédigées dès la fin de la notation : quand
  tu postules, elles sont déjà prêtes. Suivi « Lettres en rédaction : X sur Y ».
- Le classement apprend de toi : les activités que tu décoches souvent descendent, celles qui te
  répondent remontent.
- Suivi : noter à la main une réponse reçue (entretien, positive, refus) pour les mails envoyés
  avec Yahoo Mail.
- Notifications qui ouvrent le bon écran, avec un bouton d'action ; légère vibration sur les
  actions principales.

### Modifié
- Réglage de la recherche réduit à l'essentiel ; taille, exclusions, notation et lettres sous
  « Plus d'options ». Le modèle par tâche passe dans « Réglages avancés ».

## [1.7.0] - 2026-12-02

### Ajouté
- Envoi avec l'appli Yahoo Mail, pour les boîtes que Yahoo ferme aux autres applications :
  chaque candidature s'ouvre toute prête dans Yahoo Mail (destinataire, objet, texte, lettre et
  CV joints), tu appuies sur Envoyer, l'application l'enregistre comme envoyée et ouvre la
  suivante. « Tout envoyer avec Yahoo Mail » enchaîne toutes les lettres prêtes. Mêmes contrôles
  qu'un envoi automatique (une seule candidature par entreprise sur la période).

### Modifié
- Aide de la boîte Yahoo : lien direct vers la page des mots de passe d'application.

## [1.6.0] - 2026-12-02

### Modifié
- La recherche comprend le métier demandé. Au lancement, l'IA établit une fois le profil
  d'employeur du poste : les activités dont c'est le cœur de métier, celles qui l'emploient en
  interne à partir d'une certaine taille (hôpitaux, casinos, banques, administrations, sièges
  sociaux…), et celles où il n'existe pratiquement pas (commerce de proximité, restauration…).
- La collecte ne demande plus que ces cibles, aux tailles où le poste existe ; le filtre écarte
  les structures où le poste n'est pas réalisable (« Poste inexistant dans ce type de structure
  ou à cette taille »).
- Pour une alternance, les entreprises qui recrutent des alternants (La bonne alternance) pèsent
  plus lourd dans le classement.

## [1.5.0] - 2026-12-02

### Modifié
- Classement revu : le lien entre ton métier et l'activité de l'entreprise compte le plus (40 %),
  puis la distance (30 %), la taille (20 %) et un signal de recrutement (10 %). En mode « tous
  secteurs », l'IA dit une fois quelles activités emploient ton métier ; la recherche les
  collecte en premier.
- Les agences d'intérim et les cabinets de recrutement sont écartés d'office, sauf si tu choisis
  leur secteur.
- Recherche plus courte : 1 500 entreprises collectées au plus, et 100 notées à la fois, les
  mieux classées d'abord. « 100 de plus » note les suivantes sans relancer la recherche.
- Lettres réécrites selon les conseils des recruteurs : accroche sur un fait précis de
  l'entreprise, deux preuves concrètes tirées de ton CV, projet commun, demande d'entretien,
  formules creuses et suppliantes bannies.
- Lettres plus rapides : contacts lus une seule fois par entreprise, relecture allégée, deux
  essais au lieu de trois, six lettres rédigées en même temps.

### Ajouté
- Modifier une lettre générée et son mail depuis Candidatures, Lettres ; les contrôles repassent
  à l'enregistrement.
- « Disponible dès maintenant » comme date de début.

## [1.4.0] - 2026-12-01

### Modifié
- L'application s'appelle désormais **Embauche-moi**, slogan « Grand fou. ». Nouvelle icône (un M
  dont la dernière jambe devient une flèche qui monte), écran de démarrage où le M se trace d'un
  trait, interface bleu nuit et bleu électrique avec des touches de jaune, polices Bricolage
  Grotesque et Inter. L'application te tutoie ; les lettres envoyées restent formelles.
- Trois onglets au lieu de cinq : Accueil, Tri, Candidatures (À envoyer, Lettres, Suivi).
- La recherche est une seule étape : un bouton « C'est parti » enchaîne la recherche, la lecture
  des sites et la notation de toutes les entreprises, sans paquets à relancer.
- Le tri devient une liste déjà cochée : « Postuler aux N » rédige toutes les lettres en
  arrière-plan. Le tri carte par carte reste possible.

### Ajouté
- Accueil : ta recherche, le bouton unique, le nombre d'entreprises prêtes au tri, les compteurs
  (à envoyer, envoyées, réponses) et ce qui manque encore pour postuler.
- Écran de recherche en cours : une usine à gaz animée, 40 phrases drôles qui défilent et une
  barre de progression unique sur toute la recherche.
- « Tout envoyer » dans Candidatures : toutes les lettres relues partent dans la file d'envoi,
  étalées aux heures de bureau dans la limite de chaque boîte.
- Logos trouvés aussi pour les entreprises sans site validé : Wikidata (par SIREN, jamais par le
  nom), puis le service d'icônes public sur le site connu ; les images floues restent refusées.

## [1.3.3] - 2026-12-01

### Corrigé
- Aucune entreprise proposée au tri : quand le modèle choisi n'existe plus chez le fournisseur
  (par exemple « gemini-2.5-flash », retiré par Google) ou que la requête est refusée, chaque
  entreprise recevait 0/100 et était écartée. La notation s'arrête maintenant dès la première
  erreur de ce type et dit quel modèle changer dans Paramètres.
- Les entreprises écartées à tort par ces erreurs reviennent automatiquement dans la file à noter.
- Une adresse de source recopiée par l'IA avec une petite différence (barre finale, « www »,
  http ou https) est reconnue ; une raison citant une source inconnue est retirée seule au lieu
  de faire échouer toute la note.

### Modifié
- Notation pensée pour la candidature en nombre : l'IA n'écarte plus que les cibles clairement
  inadaptées (structure fermée, aucun salarié, cabinet de recrutement, activité sans place pour
  le poste). Une information absente, fréquente quand l'entreprise n'a pas de site lisible, rend
  le critère neutre au lieu de faire chuter la note.
- La contre-vérification ne bloque plus que les erreurs graves (fait inventé ou contredit, motif
  de rejet ignoré) ; en cas de doute, elle laisse passer.
- Seuil par défaut abaissé de 70 à 50, réglable dès 30.
- 300 entreprises notées par paquet au lieu de 100.

### Ajouté
- Résultats d'une campagne : carte « Écartées par l'IA » avec le nombre par motif (note sous le
  seuil, jugée inadaptée, refusée par la contre-vérification, notation impossible) et le détail
  de chaque entreprise.

## [1.3.2] - 2026-12-01

### Corrigé
- Très peu de logos affichés. Désormais :
  - les logos des entreprises déjà trouvées sont récupérés en arrière-plan au démarrage ;
  - les logos au format SVG et les icônes ICO sont acceptés, ainsi que les logos larges ;
  - les icônes déclarées par le site (fichier de manifeste) sont utilisées ;
  - si une image ne convient pas (trop petite, illisible), l'appli essaie la suivante au lieu
    d'abandonner ;
  - une photo d'en-tête n'est plus prise pour un logo.
- Notation qui semblait ne jamais finir quand le compte de l'IA n'a plus de crédit ou que la
  facturation n'est pas activée : l'appli réessayait pendant des heures puis s'arrêtait sans rien
  dire. Elle reconnaît maintenant ce cas, s'arrête tout de suite et l'explique dans une
  notification ; les entreprises restent à noter.

## [1.3.1] - 2026-12-01

### Corrigé
- Notation très lente avec Gemini : les modèles Gemini récents réfléchissaient sans limite avant de
  répondre, et ce temps de réflexion était compté dans la longueur de la réponse, qui pouvait être
  coupée puis redemandée. La réflexion est maintenant bornée selon la tâche, et n'empiète plus sur
  la réponse.

### Modifié
- 8 entreprises notées en même temps au lieu de 4.
- Lecture des sites officiels plus courte : 7 pages au plus par site (accueil, présentation,
  carrières, services, actualités, contact, mentions légales) au lieu de 10.

## [1.3.0] - 2026-12-01

### Ajouté
- Logos des entreprises, récupérés sur leur site officiel validé ; sinon, pastille de couleur avec
  leurs initiales.
- Nouvelle identité visuelle : couleurs indigo et orange, cartes blanches, mode sombre, nouvelle
  icône.
- Écran de tri repensé : cartes empilées, tampons « GARDER » / « ÉCARTER » pendant le geste, la
  carte s'envole à la décision, grands boutons ronds, barre de progression, note en anneau.
- Écran d'accueil repensé : liste « Pour bien démarrer » à cocher, cartes de campagne avec
  compteurs.

### Modifié
- Notation jusqu'à 4 à 6 fois plus rapide : 4 entreprises notées en même temps, et la seconde IA
  ne revérifie plus les entreprises déjà sous le seuil. Le budget reste strictement respecté.
- Démarrage plus rapide : la base chiffrée s'ouvre en 0,1 s au lieu de 1,5 s. Les données
  existantes sont converties une seule fois, sans perte.

### Corrigé
- L'onglet n'était plus mis en évidence dans les écrans secondaires (tri, résultats, formulaire,
  mode entretien).
- Accords au singulier (« 1 réponse », « 1 entretien ») et « tous secteurs » au lieu de
  « 0 secteur(s) ».

## [1.2.0] - 2026-12-01

### Ajouté
- Pré-classement gratuit, sans IA, des entreprises retenues : les plus grandes, celles qui
  recrutent en ce moment et les plus proches passent devant.
- Notation par paquets de 100, les plus prometteuses d'abord. Le paquet suivant se lance à la
  demande : on ne paie plus pour noter des centaines d'entreprises sans chance.
- Avertissement quand la limite de 3 000 entreprises par recherche est atteinte.

### Modifié
- Quand la limite est atteinte, ce sont les plus petites entreprises qui sont laissées de côté,
  et non une partie de la liste au hasard.
- Les sites officiels sont lus pour le premier paquet pendant la recherche, puis au moment de
  noter chaque paquet suivant : la recherche se termine beaucoup plus vite.
- Liste des résultats triée par pré-classement.
- Avec un modèle dont le prix n'est pas connu, l'appli indique clairement que le budget ne peut
  pas être contrôlé.

### Corrigé
- Le bouton de notation disparaissait après une première notation.

## [1.1.0] - 2026-12-01

### Ajouté
- Option « Tous les secteurs » dans une campagne, pour les métiers présents dans toute entreprise
  (réseau, informatique, support, RH, comptabilité…). La recherche ne filtre plus par secteur
  d'activité et l'IA juge si l'entreprise a besoin de ce métier en interne (effectif, sites,
  systèmes, offres), au lieu de ne proposer que des entreprises du secteur informatique. Les
  secteurs exclus restent exclus.

## [1.0.0] - 2026-12-01

Première version publique.

### Profil et IA
- Import du CV en PDF, extraction des informations par l'IA, écran de vérification : rien n'est
  gardé qui ne figure pas dans le CV.
- Fournisseurs d'IA au choix (Anthropic, OpenAI et compatibles, Gemini, Mistral, Ollama), un
  modèle par tâche avec un modèle de secours, clés testées puis chiffrées, journal des coûts.

### Recherche d'entreprises
- Campagnes : contrat, métiers ROME, secteurs NAF (avec proposition par l'IA), zones, tailles,
  exclusions, budget IA.
- Recherche en arrière-plan sur les données publiques (Recherche d'entreprises, Sirene, BODACC,
  géocodage), reprise automatique après interruption.
- Filtres stricts sans IA : entreprise active, sans procédure collective, secteur, taille,
  distance, exclusions, pas de candidature récente.
- Site officiel validé par les mentions légales, lecture respectueuse (robots.txt, une requête
  par seconde), extraits conservés avec leur source.
- Notation sourcée et contre-vérifiée, seuil de proposition, signaux de recrutement France
  Travail, La Bonne Boîte et La bonne alternance.
- Tri des entreprises en cartes, avec annulation et exclusion définitive.

### Lettres et contacts
- Lettre et mail d'accompagnement en quatre tons, contrôles bloquants, régénération ciblée.
- Lettres PDF et Word, dossier de candidature par entreprise, briefing de l'entreprise.
- Recherche du contact avec niveau de confiance ; seules les adresses du domaine officiel sont
  utilisées automatiquement.

### Envoi
- Boîtes mail Yahoo, Gmail, iCloud, Orange, Free, SFR, La Poste et serveur personnalisé, test de
  connexion obligatoire, copie dans « Envoyés ».
- Validation lettre par lettre, file d'envoi aux heures de bureau, espacement aléatoire, quotas,
  pause, nouvelles vérifications juste avant chaque envoi, mention d'opposition « STOP ».
- Formulaires de contact des sites préremplis, envoyés par l'utilisateur.

### Suivi
- Lecture des réponses, classement, résumé, brouillon de réponse jamais envoyé seul.
- Relance unique dans le même fil, désinscription et adresses invalides gérées.
- Entretiens : agenda, rappel la veille, mode entretien. Liste « à rappeler ».
- Reconnaissance des appels des entreprises contactées (option).
- Tableau de bord, statistiques par ton et par secteur, export XLSX / CSV, widget.

### Sécurité
- Base chiffrée (SQLCipher), secrets chiffrés (Tink et Keystore Android), aucun journal en
  version publiée, sauvegarde Android désactivée, aucune télémétrie.
