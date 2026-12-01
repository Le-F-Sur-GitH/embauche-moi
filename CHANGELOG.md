# Changelog

Format inspiré de [Keep a Changelog](https://keepachangelog.com/fr/1.1.0/).

## [Non publié]

Tous les lots L0 à L12 du cahier des charges sont livrés. Restent les vérifications sur téléphone
avec de vrais comptes, listées dans la section Recette du README.

### L12 - Durcissement et recette

#### Modifié
- Règles R8 : suppression des règles qui gardaient tout le SDK Anthropic, Jackson et la réflexion
  Kotlin ; fichiers inutiles exclus de l'APK.
- Geste de swipe isolé, seuil en dp.

#### Ajouté
- Tests Compose du swipe (droite, gauche, geste court, actions d'accessibilité).
- Tests des critères de recette 11.2 sur la file d'envoi.
- Section Recette du README : preuve de chaque critère et liste des vérifications sur téléphone.


### L11 - Signaux de recrutement

#### Ajouté
- France Travail (offres en cours, La Bonne Boîte) et La bonne alternance, avec clés facultatives
  dans Paramètres, testées avant enregistrement.
- Signaux rattachés par SIRET seulement, gardés 60 jours, donnés à la notation comme sources citées
  (prompt de notation v2).
- Adresse publiée dans une offre France Travail proposée comme contact, avec la règle de domaine.
- Nouvelle étape de recherche "Signaux de recrutement". Base v11.


### L10 - Formulaires, export, tableau de bord, widget

#### Ajouté
- Formulaire du site dans l'app, prérempli, envoyé par l'utilisateur lui-même, statut
  "Formulaire envoyé".
- Export du suivi en XLSX et CSV.
- Tableau de bord : envois, réponses, taux, entretiens, par campagne, par ton et par secteur, ton
  suggéré quand les données suffisent.
- Widget d'écran d'accueil : envois du jour, réponses, prochaine relance.


### L9 - Suivi des réponses, relances, appels entrants

#### Ajouté
- Relève IMAP périodique, rattachement des réponses par Message-ID, classement (règles puis IA),
  résumé en une ligne, extraction des entretiens, brouillon de réponse.
- Retours en erreur : adresse invalidée. STOP : exclusion permanente. Notifications des réponses
  positives et entretiens, rappel la veille.
- Relance unique à J+10 ouvrés dans le même fil, réglable et désactivable.
- Reconnaissance des appels des entreprises contactées (optionnelle, sans blocage).
- Onglet Suivi : candidatures, réponses, ajout à l'agenda, liste à rappeler, réglages du suivi.
- Mode entretien : briefing, pitch de 30 secondes, 3 points forts appuyés sur le profil.
- Base v10 : réponses, numéros publiés, relève IMAP, préparation d'entretien.


### L8 - Boîtes mail, file d'envoi, validation des lettres

#### Ajouté
- Boîtes mail multi-fournisseurs (Yahoo, Gmail, iCloud, Orange, Free, SFR, La Poste, personnalisé),
  test SMTP et IMAP obligatoire, guide du mot de passe d'application, copie dans "Envoyés".
- Onglet Envoi : validation des lettres une par une (envoyer, écarter, modifier, dossier seulement),
  file d'envoi, historique, pause globale.
- File d'envoi : jours ouvrés 8 h 30 - 18 h, espacement aléatoire de 3 à 9 minutes, quota par boîte,
  rotation, contrôle final avant envoi, 3 tentatives, mention STOP, `mail_envoye.eml`.
- Carte "Pour bien démarrer" sur l'écran des campagnes.
- Base v9 : boîtes mail et candidatures.


### L7 - Contacts et niveaux de confiance

#### Ajouté
- Recherche des contacts sur le site officiel validé : e-mails RH (A) et génériques (B), adresses
  masquées, recruteurs nommés avec leur rôle.
- Adresses déduites sur le domaine du site avec vérification MX (niveau C, option désactivée par défaut).
- Règle de domaine : adresse d'un autre domaine jamais utilisée pour un envoi automatique.
- Formule d'appel et destinataire personnalisés quand un recruteur est publié et que le genre est certain.
- Contacts affichés dans l'onglet Lettres et dans `fiche_entreprise.md`.
- Base v8 : contacts.


### L6 - Lettres, contrôles, documents, dossiers, briefing

#### Ajouté
- Onglet Lettres : lettre par entreprise retenue et par ton (comparaison possible), lettre et mail
  lisibles, statut prête ou bloquée avec motifs.
- Contrôles bloquants de la section 5.3 (raison sociale, autre entreprise citée, formule d'appel, faits
  sourcés, longueurs, liste noire, tiret cadratin, contrat / poste / date), relecture IA, 2 régénérations
  au plus.
- Lettre en PDF et en DOCX, dossier de candidature dans le répertoire choisi (lettre, CV, fiche
  entreprise, briefing).
- Briefing entreprise (section 7.8) lisible dans l'app et exporté en Markdown et PDF.
- Base v7 : lettres et briefings.


### L5 - Notation, contre-vérification, tri en swipe

#### Ajouté
- Notation IA des entreprises retenues, raisons obligatoirement sourcées, contre-vérification par
  un second modèle, seuil de la campagne.
- Estimation du coût avant lancement, budget IA par campagne, arrêt au budget.
- Onglet Tri : cartes par campagne (note, raisons avec liens, points d'alerte, distance, taille,
  secteur), glisser ou boutons, annulation, raison de refus, exclusion définitive.
- Alerte avant de retenir une deuxième entreprise d'un même groupe.
- Suggestions de critères tirées des refus, appliquées seulement après validation.
- Notification "X entreprises prêtes à swiper".
- Base v6 : notes, état du tri, groupes, budget IA.


### L4 - Site officiel, crawl, extraits

#### Ajouté
- Identification du site officiel des entreprises retenues : domaines dérivés du nom, puis
  propositions de l'IA, chaque candidat validé uniquement par les mentions légales (SIREN, ou
  raison sociale exacte avec la ville ou le code postal de l'établissement).
- Crawl respectueux (robots.txt, 1 requête par seconde et par site, User-Agent identifiable) des
  pages utiles, extraits stockés avec leur URL source.
- Fiche entreprise : identité, site et preuve de validation, extraits du site.
- Nouvelle étape "Recherche des sites officiels" à la fin de chaque recherche.
- Base v5 : statut et preuve du site, table des extraits.


### L3 - Sources, filtres durs, recherche en tâche de fond

#### Ajouté
- Recherche d'entreprises depuis une campagne prête : API Recherche d'entreprises (par NAF, zone,
  taille), puis géocodage BAN si nécessaire, vérification BODACC, vérification Sirene facultative.
- Filtres durs (section 3.2) : entreprise et établissement actifs, pas de procédure collective,
  NAF autorisé et non exclu, taille, type de structure, zone sur l'établissement, historique de
  candidature, exclusions (entreprise, groupe, mot-clé, ville, opt-out).
- Recherche en tâche de fond reprenable après arrêt de l'app, notification de progression puis de
  résultat.
- Écran des résultats : avancement, entreprises retenues triées par distance, motifs de rejet.
- Paramètres : clé INSEE Sirene facultative.
- Base v4 : entreprises, résultats par campagne, état des recherches, historique anti-doublon.

#### Corrigé
- Permission Internet manquante dans le manifeste.


### L2 - Campagnes et critères

#### Ajouté
- Campagnes : liste, création, édition, suppression, statut brouillon / prête.
- Critères complets (section 2.3) : contrats, rythme d'alternance, date de début, durée, postes
  (fiches ROME et intitulés libres), secteurs NAF (section, division ou sous-classe), zones (ville +
  rayon, département, région, France entière, combinables), tailles INSEE, public / privé /
  associatif, exclusions, signaux bonus.
- Secteurs décrits en texte libre : codes NAF proposés par l'IA dans la liste officielle, ajoutés
  seulement si l'utilisateur les coche.
- Pondérations du score (curseurs), seuil, tons de lettre, CV utilisé, délai avant nouvelle
  candidature.
- Référentiels officiels embarqués (NAF rév. 2, ROME octobre 2026, régions et départements).
- Recherche de communes via geo.api.gouv.fr.
- Base v3 (table `campaign`) avec migration testée.


### L1 - Profil, CV, couche IA

#### Ajouté
- Profil candidat (identité, permis, liens, points forts, sujets à éviter, signature), brouillon
  conservé après arrêt de l'app.
- Import de CV PDF (copie privée, plusieurs CV, un par défaut), extraction du texte (PDFBox).
- Analyse du CV par l'IA en JSON strict (prompt versionné `cv_parse` v1), écran de vérification
  éditable, signalement des éléments introuvables dans le CV, validation explicite.
- Couche IA multi-fournisseurs : Anthropic (SDK officiel), OpenAI, Gemini, Mistral, Groq,
  OpenRouter, Ollama. Modèle et secours choisis par tâche, tentatives avec délai, une relance
  corrective sur JSON invalide, journal des coûts.
- Paramètres : clés API testées avant enregistrement et chiffrées (Tink + Keystore), choix du
  modèle par tâche parmi ceux du fournisseur, alerte si la contre-vérification utilise le même
  modèle que la notation.
- Base v2 (profil, CV, CV structuré, journal IA) avec migration automatique testée.


### L0 - Squelette

#### Ajouté
- Projet multi-module (`app`, 7 modules `core`, 7 modules `feature`) avec plugins de convention
  dans `build-logic` et catalogue de versions.
- Hilt, Navigation Compose typée, barre de navigation (Recherche, Tri, Lettres, Envoi, Suivi) et
  accès Profil / Paramètres.
- Thème Target Material 3 clair / sombre, Material You sur Android 12+, icône adaptative.
- Composants d'état partagés : vide, chargement, erreur.
- Base Room chiffrée SQLCipher, passphrase protégée par l'Android Keystore, table `exclusion`.
- Modèle `Siren` avec validation de la clé de Luhn.
- Sauvegarde Android désactivée, StrictMode et Timber en debug uniquement, R8 en release.
- CI GitHub Actions : ktlint, tests unitaires, Android lint, build release.
