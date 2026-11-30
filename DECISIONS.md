# Décisions

Choix faits en l'absence de consigne explicite, ou écarts assumés au cahier des charges.
En cas d'ambiguïté, l'option la plus sûre est retenue (section 0).

## L0

### D-001 Identifiant d'application
`io.github.lefsurgith.target` (namespace et applicationId), dérivé du compte GitHub. Le build debug
ajoute le suffixe `.debug` pour coexister avec une version release sur le même téléphone.

### D-002 Module `core:designsystem` en plus de la liste 9.1
Le thème et les états vide / chargement / erreur (exigés par 9.4 sur chaque écran) doivent être
partagés par toutes les features sans qu'elles dépendent de `app`. D'où un module dédié.

### D-003 Room 2.8 plutôt que Room 3
Room 3 ne repose plus sur `SupportSQLiteOpenHelper`, or l'intégration officielle de SQLCipher
(`net.zetetic:sqlcipher-android`, `SupportOpenHelperFactory`) en dépend. Room 2.8 est stable et
maintenu. A réévaluer quand SQLCipher fournira un `SQLiteDriver`.

### D-004 Passphrase de la base
- 32 octets aléatoires (`SecureRandom`), chiffrés en AES-256-GCM par une clé non exportable de
  l'Android Keystore, stockés dans `noBackupFilesDir/target_db.key` (écriture atomique).
- Jamais de régénération silencieuse : si la passphrase est illisible (clé Keystore perdue), une
  `PassphraseUnavailableException` est levée. Régénérer reviendrait à perdre la base sans le dire,
  dont l'historique anti-doublon (O5). Le cas sera traité par l'UI ("Tout effacer") dans un lot ultérieur.
- Ouverture différée (`LazyOpenHelperFactory`) : la passphrase est résolue à la première requête,
  sur l'exécuteur de Room, et non pendant l'injection sur le thread principal (StrictMode, 9.4).

### D-005 ktlint seul en L0 (pas detekt)
Le plugin detekt 1.23 est en retard sur Kotlin 2.4 / AGP 9, et detekt 2 n'est pas stable.
ktlint (plus les règles Compose) tourne via sa CLI depuis une tâche Gradle, sans plugin tiers.
Avec Android lint, cela couvre l'exigence CI de 11.2 ("ktlint/detekt"). A réévaluer quand
detekt 2 sera stable.

### D-006 Sauvegarde : tout est exclu
Le cahier demande d'exclure la base et les secrets. Comme toutes les données de l'app sont
personnelles et liées au Keystore de l'appareil, tous les domaines sont exclus (cloud et transfert
d'appareil) et `allowBackup=false`. La migration de téléphone passera par l'export chiffré manuel
(13.2).

### D-007 Navigation
Barre du bas = les 5 étapes du pipeline dans l'ordre (Recherche, Tri, Lettres, Envoi, Suivi).
Profil et Paramètres sont dans la barre du haut : Material limite la barre du bas à 5 entrées.

### D-008 AGP 9 et Kotlin intégré
AGP 9 compile le Kotlin lui-même : le plugin `org.jetbrains.kotlin.android` n'est plus appliqué.
La version de Kotlin est fixée par le catalogue (`kotlin`).

### D-009 Tests Robolectric sur SDK 34
Les tests Robolectric (DAO, navigation Compose) sont épinglés sur le SDK 34 via
`robolectric.properties` : Robolectric exige Java 21 pour les SDK 35+, et le projet tourne sur
JDK 17 (poste local et CI). Le SDK 34 reste au-dessus du minSdk 29. A remonter lors d'un passage à JDK 21.
Les tests DAO utilisent une base Room en mémoire non chiffrée (SQLCipher exige un appareil) ;
le chiffrement est couvert par les tests de `DatabasePassphraseStore` et le sera par des tests
instrumentés.
