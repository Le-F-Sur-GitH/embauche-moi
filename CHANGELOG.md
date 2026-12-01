# Changelog

Format inspiré de [Keep a Changelog](https://keepachangelog.com/fr/1.1.0/).

## [Non publié]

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
