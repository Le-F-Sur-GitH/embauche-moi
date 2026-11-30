# Changelog

Format inspiré de [Keep a Changelog](https://keepachangelog.com/fr/1.1.0/).

## [Non publié]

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
