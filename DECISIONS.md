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

## L1

### D-011 Module `core:datastore`
Clés API (et plus tard mots de passe mail) chiffrées avec Tink AEAD (AES-256-GCM), le jeu de clés
Tink étant lui-même protégé par une clé de l'Android Keystore. Le nom du secret sert de donnée
associée : un chiffré recopié dans un autre emplacement ne se déchiffre pas. Préférences IA
(modèle par tâche, adresse Ollama) en DataStore. Module distinct pour être réutilisé par `core:mail`.

### D-012 Module `core:data`
Les dépôts (profil, CV, configuration IA, journal des appels) relient base, fichiers et IA. Les
features ne dépendent que de `core:data`, jamais directement de la base.

### D-013 Anthropic via le SDK Java officiel
Choix validé par l'utilisateur, malgré le poids du SDK (Jackson). Les tentatives automatiques du
SDK sont désactivées : c'est le runner de tâches qui gère tentatives, délais et secours. Le repli
côté serveur en cas de refus (`fallbacks: "default"`, beta `server-side-fallback-2026-07-01`) est
activé pour les modèles qui l'acceptent (Fable 5.x, Opus 5 / 5.5, Sonnet 5.5). Pas de température
envoyée : les modèles Anthropic récents la refusent ; la profondeur passe par `effort`.

### D-014 Sortie structurée selon le fournisseur
- Anthropic : `output_config.format` (schéma JSON imposé).
- OpenAI : `response_format` `json_schema` strict.
- Gemini : `responseMimeType` JSON + `responseJsonSchema`.
- Mistral, Groq, OpenRouter, Ollama : `json_object` seulement ; le schéma est donné dans le prompt.
Dans tous les cas la réponse est revalidée côté app. Réponse invalide : une seule relance
corrective, puis rejet (section 3.3). Jamais de "réparation" silencieuse d'une réponse.
Température basse (0,1) uniquement pour les tâches de contrôle et chez les fournisseurs qui
l'acceptent (Mistral, Groq, Ollama, Gemini).

### D-015 Prix des modèles
Seuls les tarifs publics Anthropic (novembre 2026) sont intégrés. Pour les autres fournisseurs,
le coût est affiché "inconnu" plutôt que deviné (noms de modèles et prix changent trop souvent).
Ollama est compté à 0. Le journal enregistre quand même les jetons consommés.

### D-016 Clés API
Une clé n'est enregistrée qu'après un test réussi (liste des modèles du fournisseur). Une clé
enregistrée n'est jamais réaffichée. Les identifiants de modèles ne sont pas codés en dur :
l'utilisateur choisit dans la liste renvoyée par le fournisseur, ou saisit l'identifiant.

### D-017 Politique du runner IA
3 tentatives maximum sur erreur passagère (429, 5xx, réseau), délai 2 s puis 4 s, ou la valeur
`Retry-After` (60 s au plus). Bascule sur le modèle de secours : erreur passagère persistante,
refus du modèle, ou clé manquante. Pas de bascule sur clé refusée, requête invalide ou réponse
invalide : ce sont des problèmes de configuration ou de qualité que l'utilisateur doit voir.

### D-018 Import et analyse du CV
- Copie privée du PDF dans `filesDir/cv` (jamais modifiée), contrôle de l'en-tête `%PDF-`, 10 Mo max.
- PDF sans couche texte (scan) : refusé avec explication. Pas d'OCR (hors cahier des charges).
- Texte de plus de 60 000 caractères : refusé, jamais tronqué en silence.
- L'analyse IA est lancée automatiquement après l'import ; le résultat arrive en brouillon.

### D-019 Vérification du CV
- Contrôle textuel sans IA : chaque compétence, outil, entreprise, intitulé, école absent du texte
  du CV (accents et casse ignorés) est signalé en tête de l'écran de vérification. C'est un
  avertissement, pas un blocage : l'utilisateur tranche.
- Toute modification après validation annule la validation. Seul l'état `VALIDATED` pourra
  alimenter les lettres (L6).

### D-020 Journal des appels IA
Tâche, fournisseur, modèle, jetons, coût, durée, catégorie d'erreur. Jamais le prompt ni la
réponse (données personnelles).

### D-021 Onboarding reporté
L'onboarding guidé (9.4 : profil, CV, clé IA, boîte mail, test) sera fait au lot L8, quand les
boîtes mail existeront. En L1, Profil et Paramètres sont accessibles depuis la barre du haut.

## L2

### D-022 Référentiels embarqués
NAF rév. 2 (INSEE : 21 sections, 88 divisions, 732 sous-classes), ROME (France Travail, arborescence
principale d'octobre 2026 : 1 923 fiches, 12 402 appellations), régions et départements (COG via
geo.api.gouv.fr) sont embarqués en JSON dans `core/data/src/main/assets/referential`, sous Licence
Ouverte. La recherche est locale (sans réseau, accents ignorés). Le script de reconstruction est
`tools/referential/build_referentials.py`. Les intitulés libres de poste restent libres (le cahier
ne demande pas de les rattacher à un code ROME).

### D-023 Critères stockés en JSON
La table `campaign` garde critères, pondérations et tons en JSON : ils sont toujours lus et écrits
en bloc, et pourront évoluer sans migration de schéma.

### D-024 Tailles par défaut
Par défaut, toutes les tranches d'effectif INSEE sauf "effectif inconnu" et "0 salarié" : une
candidature spontanée doit pouvoir être lue par quelqu'un. Les deux restent sélectionnables.
Type de structure par défaut : privé.

### D-025 Campagne prête
Une campagne n'est "prête" (utilisable par la recherche en L3) qu'avec : nom, contrat, poste,
secteur, zone, taille, type de structure, ton, et un CV validé. Un critère manquant est refusé
plutôt qu'interprété comme "tout" (section 0 : l'option la plus sûre). Toute modification d'une
campagne prête la repasse en brouillon.

### D-026 Secteurs en texte libre
L'IA (tâche `NAF_MAPPING`, prompt `naf_map` v1) reçoit la liste fermée des 732 sous-classes et
propose 8 codes au plus avec une raison. Un code absent de la liste invalide la réponse (une
relance, puis rejet). Rien n'est ajouté sans que l'utilisateur coche le code ; les codes acceptés
sont marqués "IA".

### D-027 Exclusions
Les exclusions propres à une campagne sont dans la campagne. Les exclusions globales (opt-out,
rebonds, exclusions définitives) restent dans la table `exclusion` et s'appliquent à toutes les
campagnes. Le filtrage (L3) combinera les deux.

### D-028 Zones
"Toute la France" remplace les autres zones, et ajouter une zone précise retire "Toute la
France". Le centre d'une ville vient de geo.api.gouv.fr (réseau requis, message clair sinon).
Rayon de 5 à 200 km dans l'écran.

### D-029 Premier onglet
L'onglet "Recherche" devient "Campagnes" : c'est ce qu'il contient. La recherche d'entreprises
(L3) se lancera depuis une campagne prête.

## L3

### D-030 Sources et accès
- Collecte : API Recherche d'entreprises (sans clé), 4 requêtes par seconde au plus (limite publiée : 7).
- Procédures collectives : BODACC (API OpenDataSoft de la DILA, sans clé), par lots de 50 SIREN.
- Géocodage de secours : BAN via la Géoplateforme de l'IGN (`data.geopf.fr/geocodage`), qui remplace
  `api-adresse.data.gouv.fr`. Un résultat de score inférieur à 0,6 est ignoré : pas de position
  plutôt qu'une position fausse.
- INSEE Sirene : facultatif, clé testée avant enregistrement ; sert à revérifier l'état
  administratif (30 requêtes par minute sur l'offre gratuite).
- Aucune donnée réelle d'entreprise ou de personne dans les tests : réponses synthétiques.

### D-031 Rayon limité à 50 km
La recherche par rayon de l'API officielle (`near_point`) est plafonnée à 50 km. Le rayon des
campagnes est donc limité à 50 km ; au-delà, utiliser des départements ou une région.

### D-032 Procédure collective
Toute annonce de procédure collective au BODACC publiée dans les 36 derniers mois exclut
l'entreprise, quelle que soit l'issue (sauvegarde, redressement, liquidation). Une entreprise dont
la vérification BODACC n'a pas pu être faite est aussi écartée. Mieux vaut zéro candidature
qu'une candidature à une entreprise en difficulté. Vérification refaite au plus tous les 7 jours.

### D-033 Établissement, pas siège
La zone et la distance se calculent sur l'établissement qui a répondu à la recherche, jamais sur
le siège par défaut (piège "homonymes dans deux villes", 11.1). Une entreprise sans établissement
dans la zone est ignorée dès la collecte.

### D-034 Information manquante = rejet
Taille inconnue, NAF inconnu, établissement impossible à localiser, BODACC non vérifié : rejet,
jamais "on garde dans le doute". Chaque rejet garde ses motifs, affichés par catégorie.

### D-035 Opposition à la prospection commerciale
L'indicateur INSEE `opposition_diffusion_commerciale` est enregistré mais n'exclut pas : une
candidature spontanée n'est pas une prospection commerciale. Il pourra servir de signal (L5).

### D-036 Volume et reprise
Jusqu'à 3 000 entreprises par recherche (objectif O4 : au moins 500). La progression (page suivante
de chaque requête, étape en cours) est enregistrée après chaque page : une recherche interrompue
reprend où elle s'est arrêtée. Tâche WorkManager en service de premier plan (`dataSync`), réseau
requis, 6 tentatives avec délai croissant. Relancer une recherche réapplique les filtres à toutes les
entreprises déjà trouvées.

### D-037 Permission Internet
Le manifeste ne déclarait pas `INTERNET` jusqu'ici : les appels IA de L1 n'auraient pas fonctionné
sur un téléphone. Corrigé en L3 (avec l'état réseau, les notifications et le service de premier plan).

## L4

### D-038 Identification du site officiel
Candidats, dans l'ordre : domaines dérivés de la raison sociale et du nom d'usage (`nom.fr`,
`nom.com`, avec et sans tirets, formes juridiques retirées), puis jusqu'à 3 adresses proposées par
l'IA (tâche `SITE_IDENTIFICATION`, prompt `site_identify` v1) si un modèle est choisi. Annuaires et
réseaux sociaux sont écartés. Aucun candidat n'est retenu sans preuve lue sur le site lui-même.

### D-039 Preuve par les mentions légales
- Le SIREN de l'entreprise (avec espaces, points ou dans un SIRET, contrôle de Luhn) dans les
  mentions légales ou le pied de la page d'accueil : site validé.
- Un autre SIREN sur ces pages : le site appartient à une autre entreprise, jamais utilisé (piège 11.1).
- Raison sociale exacte sans aucun SIREN : acceptée seulement si le code postal ou la ville de
  l'établissement figure aussi sur le site (protection contre les homonymes). Statut distinct
  "validé par la raison sociale" : l'objectif O2 exige SIREN + domaine + raison sociale pour un
  envoi, donc ces sites ne serviront jamais à un envoi automatique (L8).
- Sinon : pas de site (`NOT_FOUND`), aucune devinette.

### D-040 Crawl
User-Agent identifiable, robots.txt respecté (un robots.txt en erreur serveur interdit tout le site),
1 requête par seconde et par hôte, HTML seulement, 2 Mo par page au plus. Sur un site validé :
accueil puis 2 pages au plus par catégorie (à propos, services, carrières, actualités, contact,
mentions légales), 10 pages au total, 6 000 caractères de texte par page. Les extraits sont
remplacés à chaque nouveau crawl et gardent leur URL source. 4 sites traités en parallèle,
revérification au plus tous les 30 jours.

## L5

### D-041 Notation et contre-vérification
- Note IA (tâche `SCORING`, prompt `score_company` v1) en JSON strict : SIREN recopié, note 0 à 100,
  verdict, 1 à 5 raisons, points d'alerte, service visé. Chaque raison doit citer l'URL exacte d'une
  source fournie (extrait du site validé, ou fiche du registre sur annuaire-entreprises.data.gouv.fr
  pour les données officielles). Une raison sans source rend la réponse invalide : une relance,
  puis l'entreprise n'est pas proposée.
- Contre-vérification obligatoire par la tâche `SCORING_REVIEW` (prompt `score_review` v1), qui
  vérifie chaque raison contre le texte de sa source. Désaccord = pas proposée (section 3.2, étape 6).
- Proposée au tri seulement si : verdict KEEP, contre-vérification d'accord, note au moins égale au
  seuil de la campagne. Notes, raisons, modèles utilisés et remarques du vérificateur sont gardés.

### D-042 Coût et budget
La notation se lance à la main, après affichage du coût estimé (nombre d'entreprises × coût
maximal d'une note et de sa vérification, quand les prix sont connus). Budget IA par campagne,
5 $ par défaut : la notation s'arrête avant de le dépasser et dit combien d'entreprises restent.
Les appels à prix inconnu (hors Anthropic) ne sont pas comptés dans le budget, ce qui est affiché.

### D-043 Tri
Glisser à droite ou bouton "Retenir", à gauche ou "Écarter" (raison facultative), vers le haut ou
"Détails". Les mêmes gestes existent en actions d'accessibilité (TalkBack). "Annuler" rétablit le
dernier choix. "Exclure définitivement" ajoute une exclusion permanente, valable pour toutes les
campagnes. Pas de favicon pour l'instant : un avatar à initiales évite de charger des images de
sites tiers.

### D-044 Groupes
Les dirigeants personnes morales (holdings) renvoyés par l'API sont gardés comme SIREN de groupe ;
les dirigeants personnes physiques ne sont jamais enregistrés. Retenir une entreprise d'un groupe
déjà retenu demande confirmation. Une exclusion "Groupe" couvre aussi les filiales.

### D-045 Apprentissage des refus
À partir de 3 refus "secteur" sur un même code NAF, ou de 3 refus "trop loin", une suggestion est
affichée (exclure le code NAF, donner 5 points de plus à la distance). Rien ne change sans
"Appliquer" ; la campagne repasse alors en brouillon, comme après toute modification.

## L6

### D-046 Rédaction et contrôles
- Rédaction (tâche `LETTER_WRITE`, prompt `letter_write` v1) : corps de lettre (220 à 320 mots), mail
  d'accompagnement (80 à 150 mots) et liste des faits sur l'entreprise, chacun rattaché à l'id d'un
  extrait collecté. L'objet (`Candidature spontanée - <Contrat> <Poste> - <Prénom Nom>`) et la formule
  d'appel sont calculés par l'app, pas par l'IA.
- Contrôles bloquants sans IA (5.3) : raison sociale exacte présente, aucune autre raison sociale de la
  base citée, formule d'appel attendue, faits rattachés à un extrait existant, longueurs, liste noire,
  tiret cadratin, contrat, poste et date de début conformes à la campagne, nom du candidat dans l'objet.
- Puis relecture IA (tâche `LETTER_CHECK`, prompt `letter_check` v1) : affirmations soutenues par
  leurs extraits, rien d'inventé sur le candidat, orthographe.
- Échec : régénération avec la liste des problèmes, 2 fois au plus, puis statut BLOCKED avec les motifs.
  Une lettre bloquée ne peut pas être exportée.
- Formule d'appel "Madame, Monsieur," tant que les contacts nommés n'existent pas (L7).
- Pas de lettre sans extrait du site officiel validé.

### D-047 Liste noire
Liste par défaut de formules typiques de l'IA ("passionné", "dans un monde en constante évolution",
"n'hésitez pas", "je me permets"...), complétable par l'utilisateur (DataStore). La comparaison ignore
accents et casse.

### D-048 Documents
PDF avec `PdfDocument` (A4, mise en page de lettre française, pagination), DOCX en OOXML minimal écrit
à la main (pas de bibliothèque lourde). Dossier `Target/<Campagne>/<Raison sociale> - <SIREN>/` dans
le répertoire choisi par l'utilisateur (Storage Access Framework, permission persistante) : lettre PDF
et DOCX, CV tel quel, `fiche_entreprise.md`, et `briefing.md` + `briefing.pdf` s'il existe. Les noms de
fichiers sont nettoyés des caractères interdits. `mail_envoye.eml` viendra avec l'envoi (L8).

### D-049 Briefing
Généré avec le modèle de `LETTER_WRITE` (prompt `briefing` v1) à partir des seuls extraits ; chaque
actualité doit citer l'URL de son extrait. L'app ajoute ce qu'elle sait de façon certaine : chiffres du
registre, raisons du score avec sources, points clés de la lettre, sources. Les dirigeants (données
publiques) sont lus au moment de la génération et écrits seulement dans le briefing, jamais en base.
Chiffre d'affaires : non publié par les sources gratuites utilisées, indiqué comme tel.

## L7

### D-050 Recherche des contacts
Ordre de la section 6.1, à partir des seules pages du site officiel validé :
- e-mail RH publié (partie locale rh, recrutement, jobs, carrières, talent... ou adresse écrite juste
  après une mention de recrutement ou de candidature) : niveau A ;
- e-mail générique publié (contact@, info@...) : niveau B ;
- adresses techniques ignorées (noreply, dpo, rgpd, webmaster...) ;
- adresses masquées ("[at]", "arobase", "[dot]") lues ;
- adresses déduites (recrutement@, rh@, jobs@, carrieres@) seulement si l'option est activée
  (désactivée par défaut) et si le domaine a un enregistrement MX (DNS sur HTTPS, dns.google) : niveau C,
  jamais envoyé automatiquement. Pas de vérification SMTP (port 25 bloqué en mobile) ;
- sinon la page contact ou carrières comme formulaire, ou rien : niveau D, dossier seulement.
Les offres France Travail (étape 2) arriveront avec la clé France Travail (L11).

### D-051 Règle de domaine
Une adresse publiée sur le site mais d'un autre domaine que le site validé (piège 11.1) est gardée
pour information au niveau D : elle n'est jamais utilisée pour un envoi automatique.

### D-052 Personnes nommées
Un nom n'est retenu que s'il apparaît sur le site officiel avec un rôle RH ("Camille Martin, Chargée de
recrutement"). Aucune adresse n'est jamais construite à partir d'un nom. Le genre n'est déduit que de
la forme grammaticale du rôle (Chargée, Directrice...) ; sinon la formule reste "Madame, Monsieur,".
Le destinataire de la lettre devient "À l'attention de <nom>, <rôle>" quand un recruteur est publié.

## L8

### D-053 Boîtes mail
Jakarta Mail (Angus Mail 2.0, artefact compatible Android), SMTP et IMAP en SSL ou STARTTLS avec
vérification du certificat. Une boîte n'est enregistrée qu'après un test SMTP et IMAP réussi ; le mot
de passe d'application est chiffré (Tink) et jamais réaffiché. Guide intégré pour créer le mot de
passe d'application Yahoo, Gmail et iCloud. Copie dans "Envoyés" par IMAP APPEND pour les fournisseurs
qui ne la font pas (Yahoo, iCloud, Orange, Free, SFR, La Poste, personnalisé).

### D-054 Outlook / Hotmail
OAuth2 (MSAL) demande l'enregistrement d'une application Azure avec son identifiant client : non
disponible pour l'instant, le préréglage est affiché comme non pris en charge.

### D-055 File d'envoi
- Rien ne part sans validation explicite, lettre par lettre ; pas de "tout valider" (4.2).
- Créneaux : jours ouvrés de 8 h 30 à 18 h (heure de Paris), 3 à 9 minutes aléatoires entre deux
  envois, quota par boîte (30 par jour par défaut, 80 au plus), répartition sur la boîte qui a le plus de
  quota restant ; un jour plein reporte au jour ouvré suivant.
- Contrôle final juste avant l'envoi : doublon SIREN sur la période, exclusions, lettre READY, CV présent,
  boîte active, et site validé par le SIREN (objectif O2 : un site validé seulement par la raison sociale
  n'autorise jamais un envoi automatique).
- Adresse utilisée : niveau A ou B, niveau C seulement si l'option des adresses déduites est activée.
- Échec : 3 tentatives (5, 10 puis 20 minutes plus tard, dans la plage horaire), puis FAILED avec
  l'erreur lisible ; un refus d'identifiants passe directement en FAILED.
- Pause globale en un geste.
- Mail : formule d'appel, mail court, signature, téléphone, e-mail, puis la mention d'opposition STOP
  (section 10). Pièces jointes : lettre PDF et CV tel quel. Message-ID généré par l'app, gardé pour les
  relances dans le même fil (L9).
- Après envoi : historique anti-doublon mis à jour, `mail_envoye.eml` écrit dans le dossier de
  l'entreprise s'il existe.

### D-056 Lettres modifiées à la main
"Modifier" depuis la validation : la lettre modifiée repasse les contrôles bloquants sans IA ; si elle
échoue, elle est enregistrée BLOCKED avec les motifs et ne peut pas partir.

### D-057 Démarrage
Carte "Pour bien démarrer" en tête des campagnes tant qu'il manque : profil complet, CV validé, modèles
IA de notation et de lettres, boîte mail testée.

## L9

### D-058 Lecture des réponses
Relève IMAP de la boîte de réception en lecture seule (aucun message marqué lu ni déplacé), toutes les
30 minutes par défaut (15 à 240, minimum WorkManager 15), avec un recouvrement de 10 minutes entre deux
relèves. Une réponse est rattachée à une candidature uniquement par les Message-ID (`In-Reply-To`,
`References`, ou Message-ID cité dans un retour en erreur). Un message déjà enregistré n'est jamais
analysé deux fois (pas de dépense IA en double).

### D-059 Classement : règles avant l'IA
- Rapport de non-distribution (multipart/report, MAILER-DAEMON, postmaster) : BOUNCE, sans IA.
- "STOP" seul sur une ligne, ou demande explicite de ne plus être contacté, dans le texte écrit par
  l'expéditeur (la citation de notre propre message, qui contient la mention STOP, est retirée) :
  OPT_OUT, sans IA.
- `Auto-Submitted` ou en-têtes d'absence : AUTO_REPLY, sans IA ; ne bloque pas la relance.
- Sinon IA (tâche "Classement des réponses"). Le texte reçu est une donnée, jamais une instruction.
  En cas de doute, la classe la moins engageante. IA indisponible : OTHER, "à lire", jamais deviné.
- Entretien : seuls les éléments écrits sont gardés ; un lien de visio absent du texte reçu est retiré.

### D-060 Effets
BOUNCE : l'adresse passe au niveau D et n'est plus utilisée. OPT_OUT : exclusion permanente du SIREN.
POSITIVE et INTERVIEW : notification. Entretien daté : rappel la veille avec accès au briefing.
Brouillon de réponse : affiché, puis ouvert dans la messagerie de l'utilisateur ; l'app ne l'envoie
jamais.

### D-061 Relance
Une seule relance, à J+10 jours ouvrés par défaut (7, 10 ou 15, désactivable), dans le même fil, texte
fixe sans IA (aucun risque d'invention), avec la mention STOP. Elle respecte la pause, la plage horaire,
le quota de la boîte et les exclusions ; au plus une relance par relève, ce qui les espace. Aucune
relance après une réponse autre qu'automatique.

### D-062 Appels entrants
`CallScreeningService` avec le rôle demandé seulement quand l'utilisateur active l'option. L'appel est
toujours laissé passer, sans blocage ni silence. Correspondance avec les numéros publiés sur le site
officiel validé (relevés lors de la recherche de contacts) des entreprises candidatées : "Probablement",
ou "Possiblement" sur les 8 mêmes premiers chiffres. Aucune donnée d'appel enregistrée.

### D-063 Mode entretien et liste à rappeler
Mode entretien : briefing, pitch de 30 secondes et 3 points forts ; chaque point fort cite un élément
présent tel quel dans le profil, sinon la génération est rejetée. Liste "à rappeler" : réponse positive
sans suite depuis 7 jours, avec numéro publié et briefing ; "Fait" la retire.

## L10

### D-064 Formulaires web
Le formulaire de contact ou de carrière relevé sur le site validé s'ouvre dans une WebView. Un script
remplit les champs visibles reconnus (prénom, nom, e-mail, téléphone, objet, message) ; les valeurs
passent par un littéral JSON, aucun contenu ne peut devenir du code. Le script ne clique jamais, ne
soumet jamais, ne touche ni aux mots de passe, ni aux champs cachés, ni aux fichiers. Remplissage
automatique seulement sur le domaine validé ; ailleurs, uniquement sur "Remplir". Le sélecteur de
fichier du site reçoit le CV. L'utilisateur envoie lui-même avec le bouton du site puis déclare
"J'ai envoyé le formulaire" : statut FORM_SUBMITTED et historique anti-doublon. L'envoi étant fait
par l'utilisateur sur le site, un site validé par la raison sociale suffit ici (la règle O2 reste
stricte pour les e-mails automatiques). Pas d'accès fichiers ni contenus pour la WebView.

### D-065 Export
CSV pour Excel français (UTF-8 avec BOM, point-virgule, cellules entre guillemets) et XLSX minimal
écrit par l'app (sans bibliothèque). Les cellules commençant par = + - @ sont préfixées d'une
apostrophe (pas d'injection de formule). Fichier créé par le sélecteur système.

### D-066 Tableau de bord et tons
Taux de réponse = réponses humaines (ni automatiques ni retours en erreur) / envois. Par campagne, par
ton, par secteur (division NAF). Un ton n'est suggéré qu'avec au moins 10 envois sur au moins deux
tons et un meilleur taux de réponses positives sans égalité ; sinon "pas encore assez d'envois".

### D-067 Widget
Widget RemoteViews (sans dépendance) : envois du jour, réponses, prochaine relance. Uniquement des
nombres et une date, aucune donnée personnelle. Rafraîchi après chaque envoi et chaque relève.

## L11

### D-068 Signaux de recrutement : correspondance par SIRET uniquement
Les sources France Travail (Offres d'emploi v2, La Bonne Boîte) et La bonne alternance ne comptent
pour une entreprise que si leur réponse contient un SIRET dont le SIREN est celui d'une entreprise
retenue. Jamais de correspondance par nom : une réponse sans SIRET ne donne aucun signal. La lecture
des réponses cherche tout champ `siret` sans dépendre d'un schéma précis, ce qui protège d'un
changement de format sans jamais inventer de lien.

### D-069 Place des signaux
Un signal ne filtre jamais (section 2.3). Il est stocké à part (table `hiring_signal`, conservé
60 jours, non effacé par un nouveau crawl du site) et donné au modèle de notation comme une source
citable, avec son URL (offre France Travail, ou page de La Bonne Boîte / La bonne alternance). Le
prompt de notation passe en v2 : un signal ne vaut que pour le critère "Signal de recrutement", une
estimation La Bonne Boîte est un indice, et l'absence de signal ne fait pas rejeter. "Offres actives"
active les offres et La bonne alternance ; "Recrutements récents" active La Bonne Boîte.

### D-070 Adresse publiée dans une offre
Rang 2 de la section 6.1 : l'adresse publiée dans une offre France Travail de la même entreprise est
proposée après celles du site, avec la même règle de domaine (un autre domaine que le site validé
n'est jamais utilisé automatiquement).

### D-071 Clés et pannes
Identifiants francetravail.io testés par une demande de jeton avant d'être enregistrés (chiffrés).
La bonne alternance : pas de point de test documenté, le jeton est enregistré puis vérifié à la
première recherche. Une source sans clé n'est pas appelée ; une source en panne est ignorée pour la
recherche en cours et l'incident s'affiche dans Paramètres. Les URL des API sont des constantes
centralisées, à confirmer avec de vrais identifiants (recette L12).

## L12

### D-072 Règles R8
Les règles larges `-keep class com.anthropic.** / com.fasterxml.jackson.** / kotlin.reflect.**`
gardaient tout le SDK, Jackson et la réflexion Kotlin. Le SDK fournit ses propres règles précises
(`META-INF/proguard/anthropic-java-core.pro`) : seules restent nos `-dontwarn`. Exclus de l'APK :
configurations GraalVM `META-INF/native-image` et tables post-quantiques de BouncyCastle, inutiles sur
Android. APK release : 55 Mo et 5 fichiers dex avant, 19 Mo et 1 dex après. À valider en recette sur le
build release (une notation et une lettre réelles).

### D-073 Geste de swipe
Le geste est isolé dans `SwipeableCard` et testé en Compose : droite retient, gauche écarte, haut
ouvre les détails, un geste court ou en diagonale ne décide rien (pas de choix accidentel). Seuil
exprimé en dp (120 dp) pour être identique quelle que soit la densité de l'écran. Chaque geste a son
bouton et son action d'accessibilité.

### D-074 Accessibilité
Revue des icônes : celles sans description sont décoratives, à côté d'un texte lu par TalkBack. Titres
de section marqués comme titres, actions d'accessibilité sur la carte de swipe, cibles tactiles
Material. Les contrôles d'accessibilité d'Android Lint passent en CI.

### D-075 Recette
Critères 11.2 couverts par des tests nommés (README, section Recette). Restent manuels, faute de vrais
comptes en CI : envoi Yahoo réel, appels IA réels en build release, clés France Travail, formulaire
d'un vrai site, rôle de filtrage d'appels. Liste dans le README.
