# Sources et exposition aux radiations

Section 1.1 de la feuille de route. Branche : `wip`.

## Règle pour les commentaires et javadocs (validée le 29/12/2026)

Le code doit se comprendre sans ce document. Ce fichier change et finira par disparaître.

- Pas de numéro de tâche, d'étape ou de partie (`task 4`, `step 3b`), ni de nom de ce fichier, dans le code. Écrire ce que le renvoi voulait dire : `(task 4)` devient « cache of stable clouds ».
- Pas de date de décision ou de test (`decided 29/12/2026`). Donner la raison à la place.
- Une mesure qui justifie une valeur peut rester, sans date et avec son contexte (« about 160 packets/s per nearby player with one source of strength 15 »).
- Travail futur : `TODO` avec ce qui reste à faire, pas « in task 3 ». Si c'est fait ou abandonné, supprimer.
- Gametests : décrire ce que le test vérifie ; si un tableau de référence sert, recopier les valeurs attendues dans la javadoc.
- Javadoc : rôle de la classe ou de la fonction, entrées, sorties, limites. Commentaire : le « pourquoi » qui ne se voit pas dans le code.
- Les dates, numéros de tâche et décisions restent ici, dans ce fichier.

## Objectif

- Un nouveau bloc Radiation Source émet des radiations autour de lui.
- Chaque bloc de la zone reçoit une dose qui dépend de sa distance à la source : plus on est proche, plus la dose est élevée. La décroissance n'est **pas linéaire** : elle monte très vite près de la source.
- L'effet Irradié **monte avec le temps passé près d'une source** : plus la source est forte et proche, plus le niveau monte vite.
- Une entité irradiée **devient elle-même une source**, comme un bloc. Sa force est proportionnelle à son niveau de Radiation et baisse avec la distance. Elle ne transmet plus instantanément une dose fixe à ses voisins.

## État d'avancement

| Tâche | État | Prochaine étape |
|---|---|---|
| 1. Dose selon la distance (gaz) | **Fait** | Courbe remplacée à la tâche 2 |
| 2. Effet Irradié : accumulation et contagion | **Parties 1, 2 et 3 faites** : courbe sigmoïde, débits, dose accumulée, rémanence, paquets de dose, nouvelle résistance, entités sources avec plafond de contagion, mutants adaptés ; murs faits avec la tâche 4 | Tester l'équilibrage en jeu |
| 3. Équilibrage | **Télémétrie étapes 1 à 5 faites et adaptées à la tâche 2** (dose accumulée, débits, plafond de contagion, conséquences), 2 bugs corrigés ; étape 6 (notes de réglage, 5 clés de config) faite le 29/12/2026 | Codés le 29/12/2026 : coup de radiation toutes les 10 ticks, armure et Protection ignorées, seuil « sans effet » (`radiation_level_0`, 0,5 par défaut). Vérifiés en jeu le 29/12/2026 : frames, armure ignorée, seuil. Reste : réglages (dont la valeur du seuil) ; ouvert : effet Résistance, bordure du nuage sûre ou non |
| 4. Blocage par les blocs | **Fait le 11-12/12/2026** : data map, gaz en Dijkstra, cache des nuages stables, murs des entités sources, télémétrie (cache, invalidations, `blocked`) | Tests faits. Zones après explosion décidé le 29/12/2026 (N derniers blocs). Blocs non pleins à 0 par défaut, bloc plein jugé par la collision, formule de la datagen (décidés le 29/12/2026). Valeur de base gardée en constante (V4). Question à trancher : carte fusionnée |
| 5. Émetteurs (registre, réacteur, zones d'explosion) | **Commencé le 18/12/2026** : registre `RadiationEmitters`, `RadiationSourceBlock` déclaré dedans, force lue par le gestionnaire à chaque mise à jour | Zones après explosion : première étape faite (débit selon la distance), reste l'évolution dans le temps (principe décidé le 29/12/2026 : la force baisse, le rayon reste fixe ; durée et valeur finale encore ouvertes), le blocage par les murs et l'explosion sur un sol déjà irradié (décidés le 29/12/2026) ; réacteur en fonctionnement reporté |
| 6. Affichage et commandes | **Fait le 28/12/2026** (sauf le retrait des alias) : commandes rangées sous `/cn radiation ...` (anciens noms en alias), `/cn radiation info` complété (position, options d'affichage `irradiated` / `rate` / `source` / `effect` / `place` / `all`, débit total et tendance, porteur, origine du contact, effet appliqué et dégâts, détail des zones et du biome) ; mode invisible (particules regroupées par cubes, taille choisie en config client `gas_particle_group`, 8×8×8 par défaut, ~1,7 à 3,2 Ko/s par joueur proche) ; mode visible (`/cn radiation gas visible on\|off`, faux blocs, testé) ; nettoyage du gaz du prototype retiré ; tout testé | Retrait des alias plus tard ; valeur de blocage des blocs en tooltip ou JEI (ajouté le 29/12/2026, après les valeurs générées de la tâche 4) |
| 7. Geiger | **Fait** (PR #76) : clic Poisson côté client, paliers en config, entendu par les joueurs proches, lecture adaptée au débit (tâche 2), zones d'explosion lues, emplacement Curios (19/12/2026) | Revoir les seuils en jeu, recette, crépitement des entités irradiées (décidé le 29/12/2026) |
| 8. API publique | Pas commencé | En dernier, une fois 2, 3 et 5 stables |

Ordre retenu :

1. **Tâche 2, partie 1** : courbe sigmoïde et remplacement de la courbe du gaz. Base de tout le reste, testable seule avec `/cn radiationGas profile`.
2. **Tâche 2, partie 2** : accumulation (débits, impulsions, rémanence puis linéaire) et nouvelle résistance. Corriger en même temps le bug du fluide d'uranium (tâche 3), puisque le fluide devient une source de débit.
3. **Tâche 3, adaptation de la télémétrie** à la dose accumulée, pour mesurer avant d'aller plus loin.
4. **Tâche 2, partie 3** : entités sources, d'abord sans murs.
5. **Tâche 4** : blocage par les blocs (data map, valeurs de départ), appliqué au gaz puis aux entités sources.
6. **Tâche 3, suite** : étape 5 (conséquences), réglages, passage en config. Le coût du gaz est à remesurer ici, puisque la tâche 4 alourdit le BFS.
7. **Tâche 5** : émetteurs, réacteur, zones après explosion.
8. **Tâche 6** (affichage, commandes), puis **adaptation de la tâche 7** (Geiger, déjà fait) au débit.
9. **Tâche 8** : API publique, en dernier.

## État actuel du code

Prototype de départ : commit `94c21e5`. État après les commits jusqu'à `8789b4a`, dans `content/radiation/` :

| Classe | Rôle aujourd'hui |
|---|---|
| `gas/RadiationSourceBlock` | Bloc de debug, force 1–15 au clic droit. S'inscrit auprès du gestionnaire (`onPlace`, `onRemove`) ; sa force est déclarée dans `RadiationEmitters` (tâche 5) |
| `gas/RadiationCloud` | BFS dans l'air depuis la source, portée = force × `rangePerStrength`, expansion d'1 bloc par mise à jour. Distance effective = vol d'oiseau + détour par les murs (nuage sphérique). Concentration = `force × edgeFade / (1 + falloff × d)`. Tout bloc non air bloque à 100 % |
| `gas/RadiationGasManager` | Un par dimension, `SavedData` (sources : position, force, `reach`). Carte `position → concentration` en mémoire, recalculée toutes les 20 ticks, combinaison `max` / `sum`. Appelle les particules et les faux blocs |
| `gas/RadiationGasExposure` | Concentration → exposition (courbe exponentielle, `curve`, `SATURATION = 15`) → dose (`MAX_DOSE = 60`) |
| `gas/GasTuning` | Préréglages dev : `rangePerStrength`, `falloff`, `curve` |
| `gas/RadiationGasBlock` | Rendu uniquement (faux blocs du mode visible, côté client). Plus de `randomTick` |
| `gas/GasParticles` | Mode invisible : particules regroupées par cubes (4×4×4 à 16×16×16, choisi par chaque joueur, 8×8×8 par défaut), un paquet par groupe et par seconde (tâche 6) |
| `gas/GasParticleGroupPacket`, `gas/GasParticlesClient` | Config client `gas_particle_group` envoyée au serveur à la connexion et à chaque changement (tâche 6) |
| `gas/GasFakeBlocks` | Mode visible : faux blocs envoyés au seul joueur qui a lancé `/cn radiation gas visible on` (tâche 6) |
| `capability/RadiationCapability` | Chaque tick : débits (items, biome, gaz, contacts, contagion plafonnée) → gain `× gain_speed × (1 − résistance)` → dose accumulée (rémanence puis perte linéaire) → palier → effet de 100 ticks. Paquets de dose pour les apports ponctuels |
| `RadiationEffect` | Malus d'attributs, dégâts `2^niveau × (1 − résistance)` toutes les 5 ticks, aucun effet à résistance 1 ni pour les mutants. Ne porte plus la contagion |
| `EntityRadiationSource` | Toute entité avec une dose émet : force `2 × niveau`, portée `3 × niveau` blocs, débit chez le voisin `force × proximité(d)` (courbe du gaz), toutes les 10 ticks, plafonné à `contagion_coefficient × dose du porteur` |
| `telemetry/*` | Module `radiation` : exposition, gaz, contagion |

## Décisions

| Sujet | Décision |
|---|---|
| Gaz visible ou invisible | **Les deux.** Invisible par défaut, avec des particules visibles. Une commande admin bascule en mode visible **uniquement pour le joueur qui l'exécute**. Le calcul (dose, propagation, effet) fonctionne de la même façon que le gaz soit visible ou non. |
| Où vit la concentration | Dans une carte `position → concentration` gardée en mémoire par le gestionnaire. **Aucun bloc posé dans le monde**, ni gaz ni bloc air custom : un bloc `air()` n'est pas rendu de façon fiable, et un vrai bloc coûte des paquets réseau, des mises à jour de blocs et des sauvegardes de chunk à chaque changement. |
| Persistance | `SavedData`. Il ne stocke **que les sources** (liées à un bloc et libres). Les nuages sont recalculés au chargement. Les entités sources ne sont pas sauvegardées. |
| Qui émet en jeu | Déclaration « à la Create », dans `CNBlocks`, comme `.transform(displaySource(...))` ou `BlockStressValues.CAPACITIES.register(...)`. L'inscription auprès du gestionnaire se fait par `getTicker` (blocs avec block entity) ou par `onPlace` / `onRemove` (blocs sans block entity ; révisé le 18/12/2026, le scheduled tick est inutile puisque le gestionnaire relit la force). |
| Réacteur | Épicentre au centre du multibloc, émission vers l'extérieur avec un blindage. En temps normal : un peu de radiation à ~1 bloc autour, configurable. Vraie fuite uniquement quand il est proche de l'explosion. |
| Bloc Radiation Source | Bloc de debug, peut-être pas conservé. Pendant le dev : bloc avec item. À terme : accessible uniquement par commande, sans recette ni texture définitive. |
| Recette | Aucune recette prévue pour Radiation Source. |
| Textures | Gaz (et peut-être source) : faites par d'autres membres de l'équipe, pas dans cette tâche. On garde les textures provisoires en attendant. |
| Plusieurs sources sur une même zone | Deux modes, au choix dans la config : **la plus forte l'emporte** (pas d'addition) ou **cumul** (les contributions de chaque source s'additionnent en chaque point). |
| Mobs | **Affectés par le gaz par défaut**, comme les joueurs. L'option `gas_affects_mobs` réserve le gaz aux joueurs ; `entity_blacklist` exclut des mobs au cas par cas. Le tag `createnuclear:irradiated_immune` (mutants du mod) ne les exclut plus : ils accumulent de la dose sans dégâts ni effet, et émettent selon leur dose (décidé le 10/12/2026, voir « Mobs irradiés du mod »). |
| Particules (mode invisible) | Envoyées par le serveur au client (StoC), choix à confirmer avec la télémétrie. |
| Geiger | Réagit au gaz et aux biomes ou zones irradiés. Les items irradiés de l'inventaire ne le font pas crépiter par défaut (option de config pour l'activer). Ça ne change rien à l'effet Irradié des items. |
| Zones après explosion | Zone calculée (centre, rayon, force, date) sauvegardée, sans bloc posé. Le biome reste pour l'ambiance. |
| Montée de l'effet | **Accumulation dans le temps** : la dose reçue à chaque tick alimente une valeur accumulée, et c'est elle qui donne le niveau de Radiation. Le modèle actuel, où le niveau suit la dose instantanée, n'est qu'une étape intermédiaire. |
| Courbe de distance | **Sigmoïde paramétrable** (taille de zone, raideur, centre, plancher en bordure), commune à toutes les sources spatiales. **Elle remplace la courbe actuelle du gaz** (`falloff`, `edgeFade`, courbe d'exposition, `MAX_DOSE`). |
| Sources accumulées | **Toutes** : items portés, biome, gaz, entités sources, zones, sources de contact deviennent un débit qui remplit la dose accumulée. Les apports ponctuels (potions, yellowcake…) ajoutent un **paquet de dose** d'un coup. |
| Plafond de dose | **`max_dose` (75 par défaut)**, au-dessus du seuil de Radiation IV : même une source faible finit par donner Radiation IV, simplement plus lentement, mais le temps de récupération reste borné (sous IV en ~50 s, à 0 en ~150 s après la rémanence). La contagion entre entités a en plus son propre plafond (voir « Contagion entre entités »). (Révisé le 10/12/2026 : sans plafond, un long séjour en zone irradiée imposait une attente interminable ; préféré à une redescente qui accélère, plus difficile à régler et sans borne.) |
| Redescente | **Rémanence puis linéaire** : aucune perte pendant un délai après la dernière exposition, puis perte constante. |
| Résistance | **Ralentit le gain et réduit les dégâts**, même quand on est déjà irradié : `gain × (1 − résistance)` et `dégâts × (1 − résistance)`. À 1 (combinaison complète, iode) : aucun gain et **aucun effet** (ni dégâts ni ralentissement) ; la dose reste et redescend normalement, l'effet revient si on retire la protection avant 0. Ne réduit pas la dose déjà accumulée. (Révisé le 10/12/2026 : la version « ralentit uniquement le gain » rendait la combinaison inutile une fois irradié.) |
| Contagion entre entités | **L'entité irradiée est une source** : force et rayon qui dépendent de son niveau, même courbe de distance. Elle remplace la contagion actuelle (dose fixe de 15 pendant 300 ticks à toute entité dans un rayon de 10 blocs). **Plafond de contagion** : une entité ne peut pas faire monter un voisin au-delà de `coefficient_contagion × sa propre dose accumulée` (coefficient < 1). |
| Murs | **Blocage soustractif** : chaque bloc a une valeur de blocage (ex. feuilles 1, plomb 100) qui se soustrait à la force de la source. Force 40 derrière une planche à 10 → 30. La taille de la zone derrière le mur est recalculée avec la force restante. Les blocs non listés ont une valeur de base. |

## Tâches

Chaque tâche est découpée en trois parties : **Fait** (avec les décisions et les tests déjà validés), **Reste à faire** (dont les questions à trancher) et **Tests à faire**.

### 1. Calcul de la dose reçue selon la distance à la source — fait

#### Fait

- [x] La concentration est sortie des blocs : le gestionnaire garde une carte `position → concentration` (décimale, sans plafond) qui fait foi, et ne pose plus aucun bloc de gaz. Ramenée à 1–15 uniquement pour l'affichage.
- [x] `SavedData` par dimension : le gestionnaire sauvegarde ses sources (position, force, `reach`), les nuages sont recalculés au chargement sans repartir de zéro. Nuage en pause quand le chunk de la source est déchargé ; source retirée si son bloc a disparu (provisoire, remplacé par le registre de la tâche 5).
- [x] `RadiationGasExposure` lit la carte (valeur max entre pieds et yeux).
- [x] Nuage sphérique : distance effective = vol d'oiseau + détour imposé par les murs. `MAX_CELLS` passé à 32 768.
- [x] Portée qui dépend de la force (`force × rangePerStrength`), expansion d'1 bloc par mise à jour, fondu au bord. La dilution en pièce fermée est abandonnée.
- [x] Combinaison des sources par la config `gas_overlap_mode` (`max` / `sum`).
- [x] Commandes de debug `/cn radiationGas [pos]` et `/cn radiationGas profile <force>` ; `RadiationCapability.getAmplifier` partagé entre l'effet et la commande.
- [x] Réglages regroupés dans l'enum `GasTuning` (préréglages dev).

#### Reste à faire

Rien dans cette tâche. La courbe `falloff` + exposition est remplacée à la tâche 2.

#### Tests à faire

Aucun.

### 2. Effet Irradié : accumulation selon la durée et la distance — prioritaire

#### Fait

##### Modèle instantané (étape intermédiaire)

- [x] Dose du gaz ajoutée à `totalRaw` (`RadiationCapability.getGasDose`) : la résistance et les paliers `radiation_level_1..3` s'appliquent. `enabled_item_radiation` coupe aussi le gaz (interrupteur général).
- [x] Mobs affectés par défaut, option `gas_affects_mobs` ; exclusions par `createnuclear:irradiated_immune` et `entity_blacklist` (vérifiées par `canBeIrradiated` pour toutes les sources).
- [x] Commentaires de config alignés sur le code (décalage d'un cran sur les paliers), maximum des seuils passé à 1000, commentaire de `enabled_item_radiation` corrigé.

##### Décisions prises

- **Courbe de proximité : sigmoïde.**
- **Résistance : elle ralentit le gain et réduit les dégâts.** `gain × (1 − résistance)` : 0 = aucun ralentissement, 0,5 = gain deux fois plus lent, 1 = aucun gain. Les dégâts sont réduits de la même façon, **même quand on est déjà irradié** : la combinaison doit rester utile une fois contaminé (décision du 10/12/2026, retour de gameplay ; la première version « gain uniquement » laissait un joueur en combinaison complète prendre tous les dégâts). À résistance 1, l'effet n'est pas posé du tout. La dose déjà accumulée n'est **pas** réduite par la résistance : elle reste et redescend normalement. La résistance ne réduit plus le palier (fin de la double application sur `totalRaw`).
- **Portée d'une entité source : dépend de son niveau de Radiation.** Proposition : `rayon_par_niveau × (niveau + 1)`, par exemple 3 blocs par niveau → I : 3, II : 6, III : 9, IV : 12. En config.
- **Murs : blocage soustractif**, zone recalculée avec la force restante, valeur de base pour les blocs non listés (voir la tâche 4).
- **Toutes les sources s'accumulent** :
  - **débit** pour ce qui agit dans la durée : items portés, biome, gaz, entités sources, zones d'explosion, et les sources de contact (fluide d'uranium, feu de camp, ventilateur, fuite de tuyau) tant que dure le contact, à la place de `applyContagion(dose, durée)`. Un seul modèle : la résistance s'applique partout de la même façon, la télémétrie et le Geiger ne lisent qu'une valeur ;
  - **paquet de dose** ajouté d'un coup pour les apports ponctuels : potions de radiation, yellowcake mangé, et l'API pour les addons. Règle au passage le bug des potions annulées ;
  - les items ont leur propre facteur de débit (une barre d'uranium vaut 100 aujourd'hui, ce serait énorme en débit). Transporter de l'uranium irradie lentement, ce qui pousse à le stocker.
- **Plafond de dose `max_dose`** (révisé le 10/12/2026, d'abord « pas de plafond ») : placé au-dessus du seuil de Radiation IV, il garde la règle « même une source faible finit par donner Radiation IV, simplement plus lentement » et borne le temps de récupération. Le temps pour atteindre un palier vaut `seuil / (débit × vitesse_gain × (1 − résistance))`.
- **Redescente : rémanence puis linéaire.** Aucune perte pendant `délai_rémanence` ticks après le dernier gain, puis perte constante de `perte_par_tick`. Le délai repart de zéro dès qu'on regagne de la dose.
- **Plafond de contagion entre entités** (décidé le 10/12/2026). Problème : sans plafond de dose, avec une rémanence qui repart à chaque gain et des entités sources, deux mobs irradiés côte à côte se renverraient de la dose sans fin. Chacun gagne un peu à chaque tick, la redescente ne démarre jamais, et les deux finissent en Radiation IV loin de toute source. Un coefficient < 1 sur la **force** ralentit la montée sans l'arrêter, et en mode `sum` les contributions d'un groupe s'additionnent.
  - Règle : le gain venu d'une entité source n'est appliqué que tant que la dose du voisin est sous `coefficient_contagion × dose accumulée du porteur`, et il est rogné pour ne pas dépasser ce plafond. Avec plusieurs porteurs, le plafond est celui du porteur le plus irradié (le plus haut, pas la somme).
  - Au plafond, le gain venu des entités vaut 0 : il ne relance pas la rémanence, la dose du voisin redescend normalement, puis remonte jusqu'au plafond tant que le porteur reste proche.
  - La chaîne s'éteint d'elle-même : A à la dose D fait monter B au plus à `k × D`, B fait monter A au plus à `k² × D < D` (aucun gain pour A), C au plus à `k² × D`, etc. Le mode `sum` ne peut pas la relancer, puisque le plafond ne dépend que du porteur le plus irradié.
  - Le plafond ne concerne que la contagion entre entités : les autres sources (gaz, biome, items, zones, contacts) gardent l'accumulation sans plafond.

##### Courbe de proximité sigmoïde (commune à toutes les sources spatiales)

Débit reçu = force de la source × `proximité(d)`. La courbe reste basse sur la majeure partie de la zone et monte très vite près de la source. Référence visée, pour une zone de rayon 10 : `1/10` du débit maximal en bordure, `3/10` au milieu (5 blocs), `8/10` à 3 blocs.

Avec `x = d / R` (0 à la source, 1 en bordure), `plancher` = valeur en bordure, et 0 au-delà de `R` :

`proximité = plancher + (1 − plancher) / (1 + e^(raideur × (x − centre)))`

| Distance (R = 10) | 0 | 3 | 5 | 8 | 10 |
|---|---|---|---|---|---|
| `plancher = 0,1`, `centre = 0,4`, `raideur = 12,5` | 0,99 | 0,80 | 0,30 | 0,11 | 0,10 |

- [x] Implémenter la courbe (fonction statique, utilisable par la commande `profile` sans monde) : record `RadiationProximity` (`content/radiation/`), méthode `at(distance, R)`, préréglage `RadiationProximity.DEFAULT` = valeurs du tableau.
- [x] **Paramètres réglables** (plancher, raideur, centre dans `RadiationProximity` ; `R` du gaz par `rangePerStrength`) :
  - **taille de la zone** `R` : pour le gaz, portée par point de force (`rangePerStrength`) ; pour une entité, rayon par niveau ;
  - **coefficient d'augmentation** : `raideur` (plus elle est grande, plus la montée près de la source est brutale) et `centre` (position de la montée dans la zone) ;
  - `plancher` en bordure.

  Pendant le dev dans `GasTuning` (préréglages comparables, champ `proximity`), puis en config serveur `CRadiation` (tâche 3).
- [x] Avec un mur : `force restante = force − blocage traversé`, zone recalculée `R' = taille de zone pour la force restante`, contribution = `force restante × proximité(d / R')`. Fait avec la tâche 4 (`concentrationBehind`, `remainingRange`).

##### Remplacement de la courbe du gaz

- [x] `RadiationCloud.concentrationAt` : `force × proximité(d)`, avec `d` la distance effective du BFS (murs compris) et `R` la portée de la source. Disparaissent : `GasTuning.falloff` et `edgeFade`.
  - Force 15 (portée 15) : débit 14,8 à 1 bloc, 10,9 à 5 blocs, 3,6 à 8 blocs, 1,5 en bordure, 0 au-delà.
- [x] `RadiationGasExposure` : `exposurePercent` (`GasTuning.curve`, `SATURATION`) et `MAX_DOSE` disparaissent. La concentration combinée (`max` / `sum`) devient directement le **débit** (`getRate`) qui alimente la dose accumulée.
  - **Provisoire jusqu'à la partie 2** : l'effet suit encore la dose instantanée, donc `getDose` = débit × `TEMP_DOSE_PER_RATE` (2,5). Valeur choisie pour garder le point le plus fort au même niveau qu'avant (force 15 à 1 bloc : ~37, Radiation III). À retirer avec l'accumulation.
  - Conséquence en jeu : la zone forte est plus large qu'avec l'ancienne courbe (force 15 : ~27 à 5 blocs, Radiation III, contre ~8 avant), et la bordure donne Radiation I. C'est l'effet voulu de la sigmoïde.
- [x] Exposition en pourcentage (Geiger, debug) = `débit / débit maximal`, plafonnée à 100 % en mode `sum`.
  - Débit maximal de référence : `REFERENCE_MAX_RATE` = 15 (force 15 au pied de la source, la plus forte du bloc de debug).
  - Le Geiger additionne encore des doses instantanées (gaz, biome, items) : elles sont ramenées sur la même échelle par `toExposurePercent` (dose / (15 × 2,5)). Effet de bord : le biome `Irradiated Land` (25) se lit maintenant ~67 % au lieu de ~42 % (palier haut). Provisoire, comme `TEMP_DOSE_PER_RATE` (remplacé depuis, voir la tâche 7).
- [x] Mettre à jour `/cn radiationGas [pos]` et `/cn radiationGas profile <force>` : proximité, débit, exposition, gain par seconde et temps pour atteindre Radiation II / III / IV par distance (`profile`) ; débit, exposition, dose accumulée, délai avant la redescente et résistance du joueur (`/cn radiationGas`).
- [x] Mettre à jour la télémétrie du gaz et de l'exposition : `Dose` contient les débits et `total` la dose accumulée ; métrique `gas_dose` renommée `gas_rate`. Gain, redescente et temps passé au plafond de contagion faits ensuite avec la tâche 3 (« Adapter la télémétrie à la tâche 2 »).

##### Accumulation dans le temps (partie 2)

Avant : `tickRadiation` recalculait `totalRaw` à chaque tick et en déduisait directement le palier.

- [x] **Dose accumulée** dans l'attachment `RADIATION` (`dose`, `decayDelay`), sauvegardée et synchronisée. Le stream codec ne contient plus que ce qui sert au client (dose, délai, radiation des items, lecture du Geiger).
- [x] **Gain** par tick : `débit total × gain_speed / 20 × (1 − résistance)`, dose plafonnée à `max_dose` (paquets compris ; ramenée au plafond si la config baisse). Débit total = items (`× item_rate_factor`) + biome (`× biome_rate_factor`) + gaz + contacts + entités sources (partie 3) + zones (tâche 5).
- [x] **Paquets de dose** : `RadiationCapability.addDosePacket(entité, quantité)`, multiplié par `(1 − résistance)`, relance le délai de rémanence.
  - Tout effet Radiation posé de l'extérieur (potions, yellowcake, `/effect`, autres mods) est intercepté (`MobEffectEvent.Applicable`) et converti en paquet : la dose monte au moins au `seuil du niveau de l'effet` (0 pour Radiation I, puis `radiation_level_1..3`), puis reçoit `secondes × effect_dose_per_second`. Le seuil ne s'additionne jamais à la dose existante : plusieurs potions, ou un nuage persistant qui réapplique l'effet chaque seconde, n'ajoutent que leur marge. Potion jetable : règle vanilla, la durée (donc la marge) diminue avec la distance à l'impact (100 % en touche directe, 0 à 4 blocs). L'effet donne exactement son niveau, sa durée ajoute une marge. L'effet lui-même n'est pas posé. Un effet infini compte pour 60 s.
  - Première version `(amplificateur + 1) × secondes × 0,25` abandonnée : une potion forte dure moitié moins longtemps, donc les potions I et II donnaient presque la même dose (11,25 et 10).
  - Valeurs par défaut (0,1) : potion de Radiation I (45 s) → 4,5 ; longue (90 s) → 9 (Radiation I) ; forte (20 s, niveau II) → 12 (Radiation II) ; yellowcake (30 s, niveau III) → 28 (Radiation III).
  - Conséquence : le lait ne soigne plus la radiation (l'effet revient au tick suivant tant que la dose est là). La décontamination reste une idée pour plus tard.
- [x] **Redescente** quand le gain est nul : rémanence pendant `decay_delay` secondes, puis `− decay_per_second` par seconde jusqu'à 0. Tout gain relance le délai.
- [x] Le palier est calculé à partir de la dose accumulée (`getAmplifier`).
- [x] **Résistance** retirée du total (le palier suit la dose accumulée) ; appliquée au gain et aux dégâts (`RadiationEffect.applyEffectTick` : `2^niveau × (1 − résistance)`). À résistance 1, pas d'effet (`amp = -1`).
- [x] **Entités à résistance 1** : `isImmune` (spectateur, `entity_blacklist`, interrupteur général) saute tout le tick (le tag `irradiated_immune` en est sorti avec la partie 3 : voir « Mobs irradiés du mod ») ; `canBeIrradiated` = pas immunisé et résistance < 1 (peut encore gagner de la dose). Une entité à résistance 1 redescend normalement, sans effet ; l'effet revient si la protection est retirée avant que la dose soit à 0.
- [x] `applyEffects` : l'effet suit la dose accumulée ; les potions et le yellowcake passent par les paquets (voir plus haut), ils ne sont plus annulés.
- [x] Les mobs n'ont plus d'attachment tant que rien ne les irradie (`getExistingData`) : avant, `getData` en créait un sur toutes les entités vivantes du monde.
- [x] Paramètres réglables en config serveur (`CRadiation`) :

  | Clé | Défaut | Effet |
  |---|---|---|
  | `gain_speed` | 0,25 | dose gagnée par seconde et par point de débit |
  | `item_rate_factor` | 0,02 | débit par point de radiation d'item (barre d'uranium 100 → 2) |
  | `biome_rate_factor` | 0,1 | débit par point de radiation de biome (`Irradiated Land` 25 → 2,5) |
  | `decay_delay` | 10 s | rémanence |
  | `decay_per_second` | 0,5 | perte par seconde après la rémanence (Radiation IV, 50 → 0 en 100 s) |
  | `effect_dose_per_second` | 0,1 | marge par seconde d'effet, ajoutée au seuil du niveau de l'effet |
  | `max_dose` | 75 | dose accumulée maximale (au-dessus du seuil de Radiation IV, 50) |
  | `contagion_coefficient` | 0,5 | plafond de contagion entre entités |

  Débits des contacts (constantes dans le code, à régler avec la télémétrie) : fluide d'uranium 10, tuyau qui fuit 20, ventilateur d'enrichissement 6, feu de camp 4. Exemples de temps avec ces valeurs (`/cn radiationGas profile 15`) : à 1 bloc d'une source de force 15, Radiation IV en ~14 s ; en bordure, ~2 min 15 s. Une barre d'uranium en poche : Radiation II en 20 s, IV en 100 s.

##### Contagion : l'entité irradiée devient une source (partie 3)

Avant (`RadiationEffect.onContaminate`, via `VicinityEffect`) : tous les 5 ticks, un porteur applique une contagion fixe de **15 pendant 300 ticks** à toute entité irradiable à moins de 10 blocs, quel que soit son niveau. Un porteur en Radiation I transmet donc du Radiation II, et la distance ne compte pas. Mesures : voir la tâche 3.

- [x] Remplacer `onContaminate` par une **source d'entité** (`EntityRadiationSource`) : niveau `n` = palier de la dose accumulée (I = 1 … IV = 4), force = `entity_source_strength_per_level × n` (2 par défaut), portée = `entity_source_range_per_level × n` blocs (3 par défaut : 3 blocs en Radiation I, 12 en IV), contribution chez le voisin = `force × proximité(d, portée)`, même courbe que le gaz. Le niveau vient de la dose, pas de l'effet : un porteur protégé (combinaison, iode) et les mutants émettent aussi.
- [x] **Murs** : raycast de la source vers la cible, somme des blocages des blocs traversés, contribution calculée avec la force restante et le rayon recalculé pour cette force. Fait avec la tâche 4 (`EntityRadiationSource.blockingBetween`, `rateAt`), remplace la boîte de ±10 blocs qui traversait les murs.
- [x] **Plafond de contagion** (voir « Décisions prises ») : gain venu d'une entité appliqué seulement sous `coefficient_contagion × dose du porteur`, rogné au plafond ; avec plusieurs porteurs, plafond du plus irradié. C'est ce plafond, et non la force, qui garantit que la contagion s'éteint loin de la source d'origine. `applyEntityContagion` garde le plafond du porteur le plus irradié, en même temps que la combinaison des contributions. `contagion_coefficient` (< 1) en config.
- [x] **Pas de BFS de gaz pour une entité** (la source bouge à chaque tick) : calcul direct à partir de la distance, toutes les 10 ticks (`EMISSION_INTERVAL`), porteurs répartis sur l'intervalle selon leur id.
- [x] La contribution des entités s'ajoute aux autres débits et alimente la dose accumulée. Plusieurs porteurs sont combinés selon `gas_overlap_mode` (`max` / `sum`), par fenêtre de 10 ticks : débit utilisé = max(fenêtre terminée, fenêtre en cours), sans retard à la montée, une fenêtre de retard à la descente.
- [x] Sources d'entités non sauvegardées : elles vivent et disparaissent avec la dose de l'entité. La contagion reçue n'est plus sauvegardée non plus (champs `entityRate`, `entityCap`, `entityTicks` retirés du codec) : elle se reconstruit en une fenêtre.
- [x] Retirer `VicinityEffect` : supprimé, `RadiationEffect` hérite directement de `MobEffect`.
- [x] Remplacer `applyContagion` pour les sources non-entités (fluide, feu de camp, ventilateur, tuyau) par un débit pendant le contact : `applyContactRate(entité, débit, origine)`, valable 10 ticks après le dernier appel (le tuyau rafraîchit toutes les 5 ticks), le plus fort l'emporte. L'origine est gardée pour la télémétrie.
- [x] **Seuls les êtres vivants portent la radiation** (`RadiationCapability.isAlive` : joueurs et `Mob`). Plainte sur la version publiée : toutes les entités pouvaient être irradiées. Les tableaux, cadres et objets au sol ne sont pas des `LivingEntity` et n'entrent jamais dans le code de radiation ; le porte-armure en est une, il est maintenant immunisé (pas de dose, pas d'émission, pas d'effet). Une donnée laissée sur une entité immunisée (ancienne version, blacklist modifiée) est supprimée à son tick.
- [x] **Mobs irradiés du mod (mutants) : accumulent sans dégâts, émettent selon leur dose** (décidé le 10/12/2026, croisé avec `PROTOTYPE_EVOLUTION_MOBS_IRRADIES.md`). Le tag `irradiated_immune` garde son nom mais change de sens :
  - une entité taguée **accumule de la dose** (biome, gaz, contacts, contagion) mais ne reçoit **ni dégâts ni effet** (même rendu qu'à résistance 1, sans bloquer le gain) ;
  - elle **émet selon sa dose** comme toute entité irradiée : pas d'émission permanente ni de dose de référence fixe, le plafond de contagion `coefficient × dose` s'applique normalement ;
  - un mutant apprivoisé ramené loin de toute source redescend à 0 en quelques minutes et arrête d'émettre : pas de source permanente à côté de la base ;
  - `isImmune` ne teste plus ce tag (nouveau `isAdapted`) ; la vraie immunité totale reste pour le spectateur, `entity_blacklist` et l'interrupteur général. L'explosion nucléaire garde sa réduction de dégâts pour ce tag ;
  - la mutation (prototype) progresse tant que la dose accumulée est > 0 ;
  - écarté : émission réservée aux mobs agressifs (aucun des 4 mutants n'est agressif, et ils ne le deviendront pas : l'agressivité générale a été retirée du prototype de mutation).

##### Tests validés

- [x] `RadiationProximityGameTest` : tableau de référence de la courbe, bornes, décroissance, débit du gaz.
- [x] **`/cn radiationGas profile 15`** (26/12/2026, lu dans `run/logs/latest.log`) : force 15, portée 15, en plein air, une seule source, sans résistance.

  | d | prox | débit | exp. | gain/s | II / III / IV |
  |---|---|---|---|---|---|
  | 1 | 0,99 | 14,79 | 99 % | 3,70 | 3 s / 7 s / 14 s |
  | 3 | 0,93 | 13,98 | 93 % | 3,49 | 3 s / 7 s / 14 s |
  | 4 | 0,86 | 12,86 | 86 % | 3,21 | 3 s / 8 s / 16 s |
  | 5 | 0,73 | 10,91 | 73 % | 2,73 | 4 s / 9 s / 18 s |
  | 6 | 0,55 | 8,25 | 55 % | 2,06 | 5 s / 12 s / 24 s |
  | 7 | 0,37 | 5,59 | 37 % | 1,40 | 7 s / 18 s / 36 s |
  | 8 | 0,24 | 3,64 | 24 % | 0,91 | 11 s / 27 s / 55 s |
  | 9 | 0,17 | 2,52 | 17 % | 0,63 | 16 s / 40 s / 1 min 19 s |
  | 10 | 0,13 | 1,97 | 13 % | 0,49 | 20 s / 51 s / 1 min 42 s |
  | 12 | 0,11 | 1,59 | 11 % | 0,40 | 25 s / 1 min 03 s / 2 min 06 s |
  | 15 | 0,10 | 1,51 | 10 % | 0,38 | 27 s / 1 min 06 s / 2 min 13 s |

  - Courbe conforme : zone forte large (86 % ou plus jusqu'à 4 blocs), chute entre 5 et 8 blocs, plancher de 0,1 atteint à partir de 13 blocs. Mêmes valeurs que celles notées pour le Geiger (tâche 7).
  - L'ancienne attente (« ~Radiation III à 5 blocs, Radiation I en bordure ») venait du modèle instantané. Avec la dose accumulée, le palier dépend du **temps passé** sur place, pas de la distance : le gain ne s'arrête pas tant qu'on est exposé, donc **Radiation IV est atteinte partout dans la portée** avec une seule source (14 s près de la source, 2 min 13 s en bordure). C'est voulu (commentaire de `gain_speed` : « There is no cap »). Radiation I apparaît dès la première seconde, à toute distance : voir le constat « Radiation I sur toute la portée » de la tâche 3.

#### Reste à faire

- [ ] Régler `contagion_coefficient` avec la télémétrie (longueur des chaînes, dose atteinte par génération) : voir les réglages de la tâche 3.
- [ ] Idée pour plus tard, compatible avec ce modèle : une **décontamination** qui accélère la redescente (objet, potion, douche, eau…). L'iode, qui donne une résistance de 1, bloque le gain mais ne nettoie pas : la décontamination comblerait ce manque.
- [ ] Piste pour plus tard : force d'émission des mutants qui augmente avec leur niveau de mutation.

#### Tests à faire

- [ ] **Équilibrage en jeu** de l'accumulation (gain, rémanence, redescente, paquets de dose).

### 3. Équilibrer l'effet de radiation

But : **collecter** les informations utiles à l'équilibrage avec la télémétrie, puis régler et exposer les valeurs en config.

- Pendant la collecte, un problème de gameplay vu dans les sessions (par exemple une contagion qui s'entretient toute seule) est noté dans ce fichier, pas corrigé : on ajoute plutôt des mesures si elles manquent.
- Le rapport final n'est fait qu'à la demande, une fois la collecte finie.

#### Fait

##### Télémétrie

- [x] **Étape 1 – Module** `radiation` dans `content/radiation/telemetry/` (catégories `exposure` et `gas`), sur le modèle du réacteur. Aucune option ne modifie le gameplay.
- [x] **Étape 2 – Exposition des entités** (`RadiationTelemetry`, appelé par `tickRadiation`) :
  - détail par entité avec libellé anonyme (`player_1`, `mob_1`, propre à la session, jamais écrit avec l'UUID) tant que le nombre reste petit, puis compteurs agrégés (`all_players`, `all_mobs`) ;
  - `ticks_radiation_N`, répartition de la dose de gaz, détail de la dose (items, biome, contagion, gaz, résistance) ;
  - événement `radiation level changed` (INFO pour une entité suivie, DEBUG sinon) ;
  - limites séparées `detail_limit_players` / `detail_limit_mobs` (10) : au premier test, 10 chauves-souris avaient pris toutes les places et le joueur n'était jamais suivi.
- [x] **Étape 3 – Sources de gaz** (`GasTelemetry`) :
  - événements : sources déjà présentes au démarrage de la session (`source present`), ajout, changement de force, retrait (`block_removed` ou `block_missing`), état du nuage (`GROWING`, `FULL`, `ENCLOSED`, `CAPPED` en WARN, `PAUSED`, `OFF`) ;
  - métriques par source (`strength`, `range`, `reach`, `cells`, `update_ms`) et par dimension (`sources`, `cells`, `max_concentration`, `update_ms`) ;
  - jauges écrites à chaque mise à jour du gaz : les mises à jour suivent l'heure de jeu (`gameTime % 20`), les relevés suivent le début de session, les deux ne tombent presque jamais sur le même tick.
- [x] **Étape 4 – Contagion** (`ContagionTelemetry`, appelé par `applyContagion`) :
  - origine de chaque contagion (`ContagionOrigin` : entité, fluide d'uranium, feu de camp, ventilateur, fuite de tuyau), passée par les 5 appelants ; `VicinityEffect.onContaminate` reçoit aussi le porteur ;
  - épisodes `contagion started` / `contagion ended` (dose, durée, porteur, nombre d'applications) ; les rafraîchissements sont seulement comptés (le feu de camp applique la contagion à chaque tick) ;
  - chaîne : une contagion transmise par une entité irradiée **uniquement** par sa contagion est `chained`, et sa génération vaut celle du porteur + 1 ;
  - métriques `contagion` : `applied_<origine>`, `started_<origine>`, `chained`, `generation`, `max_generation`, `episode_ticks` ;
  - ignorée côté client (le ventilateur et le feu de camp tournent aussi côté client) ;
  - entités protégées (porteurs qui ne meurent pas) : `invulnerable=true` (`isInvulnerable`) et `affected_by_potions=false` (`isAffectedByPotions`, hors entité en train de mourir) sur les événements d'exposition et de contagion (préfixe `carrier_` pour le porteur), événement `protected entity irradiated` une fois par entité et par session, compteurs `ticks_invulnerable` / `ticks_not_affected_by_potions`. **Observé seulement** : ces entités ne sont pas exclues.
- [x] **Adapter la télémétrie à la tâche 2** (11/12/2026) :
  - `RadiationTelemetry.Dose` remplacé par `Exposure` : débits séparés (items, biome, gaz, contact, entités), plafond de contagion, résistance, gain réellement ajouté (dont la part venue des entités), dose avant et après le tick, délai de rémanence. Une entité est suivie dès qu'elle a une dose, même sans effet (résistance 1, mutant).
  - Agrégés (`all_players`, `all_mobs`) : `ticks_dose_no_effect` ; phase de la dose `ticks_gaining` / `ticks_holding` (rémanence) / `ticks_decaying`, `ticks_at_max_dose` ; répartitions `total_rate`, `gas_rate`, `gain`, `dose` ; `dose_avoided` (dose évitée par la résistance depuis le début de la session, paquets compris).
  - **Épisodes d'irradiation** (dose de 0 à 0) : événement `irradiation ended` et métriques `irradiation_ticks`, `recovery_ticks` (de la dernière hausse à 0), `peak_dose`. Mesure directe du temps de récupération à régler.
  - **Paquets de dose** : événement `dose packet` (quantité, dose ajoutée, dose finale), métriques `packets`, `packet_dose`.
  - Contagion : un épisode = ticks consécutifs avec un débit de contact ou d'entité (au lieu de dose/durée). `contagion started` donne le débit, et pour une entité : porteur, niveau, dose, distance, plafond, génération. `contagion ended` donne la durée, le débit max, `ticks_capped`, la dose reçue des entités.
  - Contribution de chaque entité source : `entity_rate`, `entity_distance`, `carrier_level`, `carrier_strength`. Plafond : `ticks_entity_gaining`, `ticks_entity_capped`.
  - **Chaînes** redéfinies : génération 0 dès qu'une entité gagne de la dose par ses propres sources (items, biome, gaz, contact, paquet) ; une entité dont la dose ne monte que par contagion prend la génération de son porteur le plus irradié (celui qui fixe le plafond) + 1. Le plafond doit borner `max_generation`.
  - La télémétrie du gaz n'a pas changé : la concentration est déjà le débit (`max_concentration` = débit maximal).
- [x] **Étape 5 – Conséquences** : dégâts de radiation, morts par radiation, dose évitée grâce à la résistance. Fait et testé le 11/12/2026 (session `2026-12-11_20-27-29`).
  - Dégâts (`RadiationEffect` → `onRadiationDamage`) : `damage_hits`, `damage_hits_ignored` (coup refusé par `hurt` : frames d'invulnérabilité, créatif), `damage_lost`, `damage_reduced` (le type `radiation` n'ignore pas l'armure : armure, enchantements et effet Résistance réduisent aussi les dégâts), totaux `damage_taken` et `damage_avoided` (résistance aux radiations).
  - Morts (`RadiationTelemetryEvents`, `LivingDeathEvent` en priorité basse) : catégorie `consequence`, événement `irradiated entity died` (cause `radiation` / `fan_radiation` / `other`, dose, niveau, durée d'irradiation, génération) ; métriques `deaths_<cause>`, `death_irradiation_ticks`, et par type dans le sujet `deaths`.
  - Fin d'épisode avec `reason` : `recovered` / `stopped` (seules fins comptées dans les répartitions de durée), `death`, `discarded`, `unloaded_to_chunk`, `unloaded_with_player` (`EntityLeaveLevelEvent`, changement de dimension ignoré), `immune`. Entités en train de mourir ignorées, pour ne pas rouvrir un épisode pendant l'animation de mort.
  - Corrigé après le test : une entité qui devient immunisée (spectateur, liste noire, radiation coupée) perdait sa dose dans `tickRadiation` sans prévenir la télémétrie. Ses épisodes restaient ouverts puis se mélangeaient à l'irradiation suivante (contagion de 1 678 ticks au test). Ils sont maintenant fermés avec `reason=immune`. Vérifié en jeu (session `2026-12-11_20-41-18`) : 3 passages en spectateur, 3 `irradiation ended reason=immune`, sans `recovery_ticks`.

##### Bugs corrigés

- [x] **Contagion à retardement.** Le fluide d'uranium, le feu de camp et le ventilateur appliquaient la contagion sans vérifier `canBeIrradiated`. Sur une entité protégée (tag `irradiated_immune`, `entity_blacklist`, résistance 100 %), elle restait stockée et figée (ses ticks ne baissent que dans `tickRadiation`), puis s'appliquait plus tard : armure retirée, liste noire modifiée. `applyContagion` vérifie maintenant pour les 5 appelants, avant `getData`.
- [x] **Faute de frappe dans `entity_blacklist`.** Le registre des types d'entités a une valeur par défaut : `get()` renvoyait `minecraft:pig` pour un identifiant inconnu, donc une faute de frappe blacklistait les cochons sans message d'erreur. `getOptional` est utilisé à la place, et l'erreur « Unknown value in config » s'affiche.
- [x] **Contagion du fluide d'uranium aléatoire.** Corrigé avec la tâche 2 : `handleFluidEffect` écoute `EntityTickEvent.Post` (chaque tick), le fluide donne un débit de contact. Le gel de l'azote et la brûlure du thorium s'appliquent aussi à chaque tick désormais.

##### Constats résolus

- [x] **Contagion auto-entretenue dans un groupe de mobs** : ~50 mobs irradiés en moyenne avec `contagion=15`, joueur en Radiation II loin de la source, Radiation IV atteignable par gaz 37 + contagion 15 (7 ticks-mob en IV). La télémétrie du 06/12 montre surtout un renouvellement continu (923 débuts d'épisode sur 923, 5 `chained`, génération max 2) ; les 10 chauves-souris suivies disparaissent du log ~60 ticks après leur contamination, sans `contagion ended`. **Confirmé le 11/12/2026** (étape 5) : les chauves-souris meurent de radiation, 413 en ~3 400 ticks, toutes en Radiation I, chacune exactement 50 ticks après sa première dose (6 PV, 1 dégât effectif toutes les 10 ticks). Avec le plafond de contagion de la tâche 2 (`coefficient_contagion × dose du porteur`), la génération maximale reste à 2 et `ticks_entity_capped` dépasse largement `ticks_entity_gaining` (10 991 contre 5 155) : pas de boucle.
- Tranchés (référence pour les réglages) :
  - **Pente très raide** (62 % à 1 bloc, 14 % à 5 blocs) : réglée par la nouvelle courbe de proximité (tâche 2).
  - **Radiation IV hors d'atteinte avec une seule source** (max 37 à 1 bloc, seul `sum` atteint 60) : réglé par l'accumulation (tâche 2), avec un plafond `max_dose` au-dessus du seuil de Radiation IV. Radiation IV devient atteignable avec n'importe quelle source, en un temps qui dépend du débit (à vérifier avec `profile`, voir les tests de la tâche 2).

#### Reste à faire

- [x] **Étape 6 – Notes de réglage** (terminée le 29/12/2026, avec la validation de P1, devenu V8) : ce qui reste en constante (`GasTuning`) et ce qui passe en config serveur. Journal de conception ci-dessous (28/12/2026). Les 5 nouvelles clés sont codées (28/12/2026) : elles apparaissent dans `createnuclear-server.toml`, et `contact_rate_campfire = 40` donne « Contact: campfire, rate 40.00 » dans `/cn radiation info` (solo). Ventilateur et fuite de tuyau considérés bons sans test (même code que le feu de camp). `explosion_zone_strength` testé le 28/12/2026 : avec 50, la nouvelle zone (4e de la dimension, rayon 91) affiche « strength 50.00 », débit 25,83 à 37,5 blocs. Un premier essai à 25 (valeur par défaut) ne prouvait rien. Les anciennes zones gardent 25 par construction (force sauvegardée avec chaque zone, une zone à 25 vue au premier essai), mais elles ne sont pas affichées à côté de la nouvelle dans ce test.
- [ ] **Régler** à partir des mesures : courbe sigmoïde (taille de zone, raideur, centre, plancher), vitesse de gain, débits (items, biome, contacts), paquets de dose, rémanence et perte par tick, coefficient et rayon des entités sources, valeurs de blocage des blocs (et valeur de base), vitesse d'expansion du gaz, **seuil « sans effet »** (dose minimale avant Radiation I, voir le constat « Radiation I sur toute la portée » ; déplacé ici le 28/12/2026, c'est de l'équilibrage et non de l'optimisation ; décidé le 29/12/2026 : il en faut un, valeur à trouver par des tests).

##### Étape 6 – Journal de conception (28/12/2026)

Règle de tri : en **config serveur**, l'équilibrage qu'un admin peut vouloir changer et dont l'effet se comprend seul. En **constante**, les réglages de dev, ceux internes à un algorithme (qui n'ont de sens qu'ensemble), les garde-fous de performance et ce que le jeu ne peut pas lire depuis la config (valeurs fixées au démarrage). Les valeurs par bloc, item ou biome restent dans les datapacks (data map de blocage, registre des radiations).

**Validé**

- V1. Contacts : une clé de config par contact : `contact_rate_uranium_fluid` (10), `contact_rate_campfire` (4), `contact_rate_fan` (6), `contact_rate_pipe_leak` (20). Remplacent `CNFluids.URANIUM_FLUID_RATE`, `EnrichingCampfireBlock.CAMPFIRE_RATE`, `CNFanProcessingTypes.FAN_ENRICHING_RATE`, `RadiationEffectHandler.PIPE_LEAK_RATE`.
- V2. `explosion_zone_strength` (25) en config dès maintenant (remplace `IrradiatedZone.DEFAULT_STRENGTH`).
- V3. Les clés déjà dans `CRadiation` restent telles quelles, aucune retirée.
- V4. Restent en constantes : courbe de proximité (`RadiationProximity.DEFAULT` via `GasTuning`), `rangePerStrength`, `EXPANSION_PER_UPDATE`, `MAX_CELLS`, `UPDATE_INTERVAL`, `RadiationBlocking.BASE` (valeur par bloc déjà réglable par la data map), `EMISSION_INTERVAL`, `CONTACT_HOLD_TICKS`, `INFINITE_EFFECT_SECONDS`, dégâts `2^niveau` toutes les 10 ticks (5 avant le 29/12/2026, voir le constat des frames d'invulnérabilité), malus d'attributs de l'effet (−20 %, fixés à la construction de l'effet : impossibles en config serveur), `REFERENCE_MAX_RATE`, vitesses de clic du Geiger, rayon des zones `size × 30` (même zone que le changement de biome), réglages de debug et de télémétrie. Pourra changer plus tard.
- V5. Pas d'exposition de ces constantes par l'API (tâche 8) ni par KubeJS : chaque valeur exposée deviendrait un engagement de l'API, plusieurs addons sur une valeur globale s'écraseraient, et un changement à chaud invaliderait tous les nuages en cache. Les besoins des addons passeront par les événements prévus (par exemple dégâts de radiation au montant modifiable).
- V6. Le seuil « sans effet » est déplacé dans « Régler » (ci-dessus).
- V7. Rien pour l'API dans cette étape : le code de l'étape 6 se limite aux 5 nouvelles clés.
- V8 (ancien P1, validé par l'équipe le 29/12/2026, « le plus simple ») : `explosion_zone_strength` ne s'applique qu'aux **nouvelles** explosions : une zone garde sa force dans la sauvegarde (`IrradiatedZone.strength`), et l'évolution dans le temps (tâche 5) partira de cette force. Option écartée : lire la config en direct, qui changerait aussi les anciennes zones.

**Hypothèse**

- H1. Le ventilateur et le feu de camp appellent aussi `applyContactRate` côté client : lire la config serveur à cet endroit ne pose pas de problème, NeoForge la synchronise au client à la connexion. Confirmé en partie le 28/12/2026 : le feu de camp en solo, sans erreur. Client sur serveur dédié et ventilateur considérés bons sans test (décision du 28/12/2026).

**Ouvert**

- O2 (sans objet pour l'instant) : paramètres de gaz par émetteur (`RadiationEmitter` qui fournit sa courbe et sa portée) plutôt que valeurs globales. Ne se pose plus puisque rien n'est exposé (V5) ; à rouvrir avec la tâche 8 si un addon en a besoin.
- [ ] **Exposer en config** `CRadiation` ce qui doit être réglable par les admins de serveur.
- [ ] **Rapport** généré depuis les sessions de télémétrie, à la fin de la tâche. À garder en tête : depuis le 29/12/2026 l'armure et Protection sont ignorées, donc `damage_reduced` ne compte plus que les frames d'invulnérabilité (coups juste après un changement de niveau), l'effet Résistance et les réductions d'autres mods. Les sessions d'avant cette date mélangent encore armure et frames (voir le constat plus bas).

##### Rapport – Journal de conception (29/12/2026)

Le rapport sert à la liste « Régler » : chaque réglage doit avoir au moins un scénario qui le mesure.

**Validé**

- V9 (29/12/2026). Les gametests qui ont besoin d'un joueur créent leur propre `ServerPlayer` à la main (en survie, `doTick()` appelé à chaque tick par le test, joueur retiré à la fin), pas `makeMockServerPlayerInLevel()` (voir V17).
- V10 (29/12/2026, tranche O3). Le rapport est produit par un outil : un seul code de calcul en Java simple (aucune classe Minecraft), qui lit les `telemetry.log`, lancé par une **tâche Gradle** et testé par **JUnit** sur de petits faux logs. Il lit n'importe quel dossier de sessions (gametests ou manuelles). Pas de commande Minecraft pour l'instant ; elle pourra se brancher plus tard sur le même code. Écartés : JUnit comme générateur (un test réussit ou échoue, il ne sort pas de rapport) et un sink de télémétrie (une seule session à la fois, alors que le rapport en compare plusieurs).
  - **Fait le 30/12/2026** : package `foundation/telemetry/report` (`TelemetryReport` et une classe par section), lancé par `./gradlew telemetryReport` (options `-PtelemetryDir`, `-PtelemetryOut`, `-PtelemetrySince`, `-PtelemetrySessions`), rapport écrit dans `build/reports/telemetry/report.md`. Les métriques inconnues (nouvelle mesure, nouveau module) s'affichent sans changer le code. Test JUnit `TelemetryReportTest` (10 tests, faux logs) ; lancé sur les 36 sessions, toutes les sections écrites.
- V11 (29/12/2026). Le code reste dans `src/main` pour l'instant : quelques Ko de plus dans un jar de 8,15 Mo, d'autres réductions de taille passent avant, et il sera facile à déplacer dans un source set à part.
- V12 (29/12/2026, tranche O5). `TelemetryFormat` (sans dépendance Minecraft) ne fait qu'écrire : un lecteur est ajouté à côté de lui et fait l'inverse (guillemets, `\` et sauts de ligne échappés). Test JUnit aller-retour : une ligne écrite par `TelemetryFormat`, relue, redonne les mêmes valeurs, pour qu'un changement de format casse le test.
  - **Fait le 30/12/2026** : `TelemetryLineReader`, à côté de `TelemetryFormat` dans `foundation/telemetry/sink`. Test JUnit `TelemetryLineReaderTest` (12 tests aller-retour).
- V13 (30/12/2026). Section « Time to each Radiation level » : deux tableaux séparés, à ne pas mélanger.
  - **Montées normales** : du début de l'épisode à Radiation I, puis d'un niveau au suivant quand la dose monte. C'est le temps prévu par la formule, comparable au tableau calculé.
  - **Remontées après une baisse** (« Rises after a fall ») : le niveau redescend puis remonte dans le même épisode, ou la dose reste sous le seuil sans effet puis remonte à I. La dose repart de juste sous le seuil, donc ce temps ne dit rien de la formule. Il mesure en revanche l'**oscillation autour d'un seuil** (effet, icône, particules qui apparaissent et disparaissent), utile pour la question de la bordure du nuage (O4). Par type d'entité et par changement : nombre de remontées, médiane et max du temps passé sous le seuil avant de remonter.
  - Seules les entités suivies sont comptées : les événements des autres sont en DEBUG.
  - **Fait le 30/12/2026** : `LevelTimesSection`, tableaux « Rises » et « Rises after a fall », puis le détail par épisode. Les changements de niveau des sessions d'avant le modèle d'accumulation (sans dose) sont écartés et comptés.
- V14 (30/12/2026, ex-P1). Scénarios :

  | # | Scénario | Mesure | Réglages concernés |
  |---|---|---|---|
  | 1 | Entité immobile à plusieurs distances d'une source (pied, milieu, bord) | temps jusqu'à Radiation I à IV, dose max, temps de récupération | courbe, vitesse de gain, seuil, rémanence |
  | 2 | Chaque source seule : items, biome, zone d'explosion, 4 contacts | débit, temps jusqu'à chaque niveau | débits items, biome, contacts |
  | 3 | Combinaison de 0 à 4 pièces | `dose_avoided`, dégâts reçus | résistance |
  | 4 | Morts par type de mob (chauve-souris, villageois, zombie, joueur) et par niveau | temps jusqu'à la mort | dégâts `2^niveau`, seuil |
  | 5 | Groupe de mobs irradiés sans source | `max_generation`, `ticks_entity_capped` | coefficient et rayon de contagion |
  | 6 | Source derrière des murs de plusieurs matériaux | `blocked`, débit restant | valeurs de blocage |
  | 7 | Coût du gaz : 1, 3, 18 sources ; croissance, stable, blocs modifiés | `update_ms`, mspt | étalement, délai |
  | 8 | Fins d'épisode `discarded` et `unloaded_to_chunk` | épisode bien fermé | fiabilité des données |
  | 9 | Paquets de dose (potion, yellowcake) | dose ajoutée | `effect_dose_per_second` |

- V15 (30/12/2026, ex-P2). Trois niveaux :
  - **Tableau calculé**, automatique, sans monde (JUnit dans `src/test` ou gametest de calcul pur) : temps jusqu'à chaque palier et temps de récupération, par débit et par résistance (scénarios 1, 2, 3, 9). La télémétrie sert ensuite à vérifier que le jeu suit le calcul.
  - **Lot de gametests avec télémétrie** (scénarios 4, 5, 6, `discarded`) : `TelemetrySession.start(server, …)` est public, un gametest peut ouvrir une session, poser les sources, attendre N ticks et fermer. Lot dédié lancé seul, une session par scénario, structures espacées : un nuage de force 15 dépasse une structure de test, et une session enregistre tout le serveur. À relancer après chaque réglage (remplace « rejouer des sessions » des tests à faire).
  - **Sessions manuelles** : vrai joueur, `unloaded_to_chunk` (la zone de gametest reste chargée), réseau, particules, Geiger, ressenti.
- V16 (30/12/2026). Lot de gametests avec télémétrie :
  - **Lancé à part** : une run Gradle `gameTestTelemetry` passe une propriété système ; sans elle, ces tests ne sont pas enregistrés (`runGameTestServer` reste rapide et ne remplit pas `run/debug`).
    - **Précisé le 30/12/2026 : par un namespace à part**, `createnuclear_telemetry`. `neoforge.enabledGameTestNamespaces` filtre les tests par namespace de leur structure : `runGameTestServer` (`createnuclear`) ne lance jamais ces tests, `runGameTestTelemetry` (`createnuclear_telemetry`) ne lance qu'eux. Aucune propriété maison. Demande une copie de `empty_platform.nbt` dans `data/createnuclear_telemetry/structure/`. La structure fait 5 × 3 × 5 : la ligne de cochons du scénario 5 (15 blocs) est posée sans IA ni gravité, et le test retire lui-même ses entités après la fermeture de la session. Un lot par scénario : les lots s'enchaînent, donc une session par scénario, sans mélange avec les autres tests. La session est fermée avant `succeed()` (le framework fait `discard()` des entités restantes en fin de test).
  - **Nom du scénario dans le log** : attribut `scenario=` sur `session started` (nouvelle surcharge de `TelemetrySession.start`), affiché par `SessionsSection` du rapport.
  - **Test H2 avec les gametests normaux** (sans session) : c'est un test du mécanisme, il peut échouer. Les tests du lot de télémétrie ne vérifient pas le gameplay, seulement que la session a démarré et que le montage est en place.
  - **Gaz derrière les murs écarté pour l'instant** : le scénario 6 ne teste que l'entité-source (force 8 au niveau IV : la pierre, la terre et le sable la bloquent entièrement). Le nuage de force 15 dépasse la structure et pousse pendant plusieurs centaines de ticks.
  - **Les tests** :

    | Lot | Contenu | Durée |
    |---|---|---|
    | H2 (gametest normal, sans session) | Joueur en survie dans le gaz, 100 ticks d'attente, puis dose > 0, effet présent, PV en baisse | ~200 ticks |
    | Scénario 4, un lot par niveau (I à IV) | Chauve-souris, villageois, zombie (casque contre le soleil, l'armure est ignorée par la radiation), joueur ; même niveau pour tous, par un paquet de dose après les 100 ticks | 600 ticks |
    | Scénario 5 | Ligne de 8 cochons espacés de 2 blocs, le premier au niveau IV, aucune source | 1 200 ticks |
    | Scénario 6, un lot par matériau | Porteur au niveau IV, 1 bloc de matériau, cible à 3 blocs : rien, verre, eau, planches, bûches, pierre | 400 ticks |
    | Scénario 8 | Porteur et cible, `discard()` de la cible au milieu de la session | 100 ticks |

    Un seul niveau par test : un porteur au niveau IV monterait ses voisins jusqu'à la moitié de sa dose (12 blocs de portée). Le joueur garde sa faim pleine, donc sa régénération : au niveau I il peut ne jamais mourir, c'est une donnée de jeu, pas un défaut du test.

- V17 (30/12/2026, ex-H2, vérifié dans le code de Minecraft / NeoForge 21.1.247 puis confirmé en jeu). Faux joueur de gametest :
  - `helper.makeMockServerPlayerInLevel()` (marqué à supprimer) crée un `ServerPlayer` **toujours en créatif** (`isCreative()` forcé à `true`) : la dose monte, mais `hurt` refuse les dégâts.
  - `EntityTickEvent.Pre` est envoyé par `ServerLevel.tickNonPassenger` pour toutes les entités, joueurs compris : `tickRadiation` tourne pour le faux joueur.
  - `ServerPlayer.tick()` n'appelle pas `LivingEntity.tick()` : c'est `doTick()`, appelé par la connexion (`ServerGamePacketListenerImpl.tick`), qui le fait. La connexion du faux joueur n'est pas mise à jour par le serveur, donc les effets ne tournent pas : pas de coup de radiation, durée de l'effet figée.
  - Contournement possible : un `ServerPlayer` créé par le test (même code que le helper, `isCreative()` à `false`), et `player.doTick()` appelé à chaque tick par le test, puis le joueur retiré à la fin. À confirmer par un gametest dans le gaz (dose, effet, dégâts).
  - Revérifié dans le code le 30/12/2026. Un `ServerPlayer` neuf est **invulnérable pendant 60 ticks** : `spawnInvulnerableTime` part de 60 et baisse de 1 par tick dans `ServerPlayer.tick()`. Tant qu'il est au-dessus de 0, `hurt` refuse les dégâts qui ne sont pas dans `BYPASSES_INVULNERABILITY`, et `radiation` n'y est pas. **Décidé le 30/12/2026** : les gametests avec un joueur attendent **100 ticks** avant de mesurer les dégâts, pour garder de la marge. Le gametest de confirmation dure donc 100 ticks, plus le temps de mesure. Dans le scénario 4 (morts), le temps jusqu'à la mort est compté à partir de la fin de cette attente.
  - **Confirmé en jeu le 30/12/2026** par `RadiationSurvivalPlayerGameTest` (gametests normaux) : joueur à 1 bloc d'une source de gaz de force 3, faim à 10 et saturation à 0 ; après les 100 ticks, dose, effet et PV en baisse. Deux pièges trouvés en le lançant :
    - **le monde de test est en créatif** : `placeNewPlayer` donne ce mode au joueur, et en créatif `abilities.invulnerable` fait refuser tous les dégâts par `hurt`, même avec `isCreative()` à `false`. Le test met le joueur en survie ;
    - **la connexion doit jeter les paquets** : NeoForge refuse d'envoyer un paquet de mod à une connexion qui n'a pas négocié les canaux, et lève une exception. Avec une `EmbeddedChannel` (le code du helper), Jade échoue à la connexion, puis la synchronisation de la pièce jointe `RADIATION` **fait planter tout le serveur de test**. Le test utilise une connexion dont `send` ne fait rien (comme le `FakePlayer` de NeoForge, inutilisable lui-même : invulnérable, `tick()` vide) et ajoute le joueur au niveau par `addNewPlayer`, sans `placeNewPlayer`. Les méthodes `spawnSurvivalPlayer` et `remove` servent aux autres gametests avec un joueur.
- V18 (31/12/2026). Lot de gametests avec télémétrie, précisions après le premier lancement (`RadiationTelemetryGameTest`, 12 tests, tous passés, une session par scénario avec `scenario=`) :
  - **Porteurs mutants** (`IrradiatedCow`) : au premier lancement, le cochon porteur au niveau IV (10 PV, coups de 8) mourait en 10 ticks, après une ou deux émissions ; les scénarios 5 et 6 ne mesuraient presque rien. Un mutant accumule la dose et émet sans jamais avoir l'effet, donc il ne meurt pas. Scénario 5 : les 8 bêtes sont des mutants (la chaîne n'est plus coupée par les morts). Scénario 6 : porteur et cible mutants (400 ticks de débit derrière le mur). Scénario 8 : porteur mutant, la cible reste un cochon. Écarté : `setInvulnerable(true)`, compté à part par la télémétrie (`protected entity irradiated`).
  - **Dose de chaque niveau** : juste sous le seuil suivant (`max_dose` pour IV), un seul paquet. Avec les réglages par défaut, la baisse après `decay_delay` ne fait pas descendre d'un niveau en 600 ticks (niveau I : de 9 à ~1,5). Le test vérifie au départ que la dose donne le niveau voulu.
  - **Eau immobile** (scénario 6) : le premier tick d'écoulement est annulé (`getFluidTicks().clearArea`), et le bloc est retiré après l'arrêt de la session, pour qu'il ne coule pas plus tard sur un autre test.
  - **Noms des scénarios** : `deaths_level_1` à `deaths_level_4`, `contagion_chain`, `blocking_none`, `blocking_glass`, `blocking_water`, `blocking_planks`, `blocking_logs`, `blocking_stone`, `episode_discarded` ; lot `telemetry_<scénario>`. Planches et bûches en chêne.
  - **Constat du premier lancement** : au niveau I, les 4 cibles du scénario 4 meurent, joueur compris malgré sa faim pleine. Donnée d'équilibrage, pas un défaut du test.
  - **Constats du deuxième lancement** (porteurs mutants) : plus aucune mort dans les scénarios 5, 6 et 8 ; `blocked` vaut exactement la data map (verre 2, eau 4, planches 5, bûches 6 ; la pierre arrête toute contagion) ; l'eau n'a pas coulé ; `episode_discarded` a bien une fin `reason=discarded`.
    - **La contagion revient vers le porteur** : avec 2 bêtes seulement (`blocking_none`, `blocking_glass`, `episode_discarded`), `max_generation = 2`. La cible contaminée recontamine son porteur ; le plafond (0,5 × dose du porteur) empêche la dose de monter, mais la génération compte l'aller-retour comme un relais de plus. **Ouvert** : est-ce voulu, ou une entité ne doit-elle pas recevoir de contagion de celle qu'elle a contaminée ?
    - **La chaîne ne se mesure pas encore** (corrigé le 31/12/2026, après le rapport du troisième lancement) : `max_generation` vaut 3 au deuxième lancement, 2 au troisième, donc pas de résultat stable. Le scénario lui-même ne mesure pas une chaîne : la ligne (14 blocs) dépasse la plateforme et traverse les tests voisins (1207 rayons arrêtés, blocage médian ~14, sans aucun mur dans le scénario), et au niveau IV (portée 12) le premier mutant touche directement 6 des 7 autres. Voir P5.

**Proposé** (rien de décidé)

- P3. Coût du gaz (scénario 7) gardé en manuel tant que l'étalement n'est pas codé : les ms dépendent de la machine et ne se comparent qu'avant / après sur la même machine.
- P4. Ne prendre que les sessions faites avec le modèle actuel (après le 29/12/2026 pour les dégâts, l'armure et le seuil). 36 sessions (2,5 Mo) existent, la plupart avec d'anciennes valeurs.
- P5 (31/12/2026). Scénario 5 refait pour mesurer une vraie chaîne. Cause probable de la partie bloquée, non vérifiée en jeu : les marques que le framework pose sur les tests finis (beacon sur blocs de fer, vitre colorée ; le message « Bring Home the Beacon » va dans ce sens). Pistes : une structure à part assez longue pour la ligne (à enregistrer en jeu avec un bloc de structure), ou une ligne plus courte avec des écarts calés sur les portées (3 blocs par niveau : 12 au niveau IV, 9 au III).
- P6 (31/12/2026). Rapport, tableau « Rises » : mettre à part les montées qui ont lieu au tick d'un événement `dose packet` de la même entité. Les paquets du scénario 4 donnent des montées en 0 tick (start → II, III ou IV d'un coup), mélangées aux temps de la formule, alors que V13 les veut comparables au tableau calculé.
- P7 (31/12/2026). Télémétrie des dégâts (`RadiationTelemetry.onRadiationDamage`), deux erreurs de comptage :
  - l'excédent du coup fatal (dégâts au-delà des PV restants) est compté dans `damage_reduced`, que le rapport attribue à la Résistance, aux frames ou à d'autres mods (au niveau IV, 3 coups « réduits » sur des mobs sans protection). Proposé : une métrique à part pour cet excédent ;
  - les coups pendant l'animation de mort (20 ticks) sont refusés par `hurt` et comptés comme ignorés par les frames (1 par joueur, 1 par mob et par session). Proposé : ne pas compter les coups sur une entité déjà mourante.

**Ouvert**

- O3. ~~Produire le rapport : lecture des logs ou outil~~ : tranché par V10.
- O4. Le tableau calculé dépend de la question de la bordure du nuage (piste B : le plancher change, tous les chiffres aussi).
- O5. ~~Lecture des lignes~~ : tranché par V12.

##### Constats ouverts

- [ ] **Coût du gaz pour le serveur.** Tests du 06/12 : un nuage de force 15 en plein air fait **8 599 cellules** une fois `FULL`, 6,5 à 14 ms par mise à jour. Avec deux sources, p95 de la dimension à **28–33 ms en un seul tick** (budget : 50 ms), un tick sur 20. **Cache fait avec la tâche 4** (11/12/2026, voir « Cache des nuages stables »). Remesuré avec 3 sources le 12/12/2026 (tâche 4, « Coût » dans les tests validés) : une fois stables, 1,0 ms par mise à jour pour la dimension (fusion seule) ; pendant la croissance, **18,7 ms en p95** dans un seul tick. Le coût restant est la croissance simultanée de plusieurs sources. **Pire cas mesuré** (session `2026-12-12_11-07-52`) : un joueur qui pose ou casse des blocs dans des nuages qui se recouvrent les invalide tous à chaque mise à jour, soit **17 ms en p50 et 35 ms en p95** pour la dimension avec 3 sources.
  - **Remesuré avec 18 sources** (session `2026-12-12_11-54-17`, grille 6 × 3 de force 15, mode `SUM`, `max_concentration` 259) :
    - croissance (15 recherches par source, ~7 500 cases chacune) : dimension à **33 ms en p50 et 83 ms en p95** ;
    - stable (tout en cache, 10 552 cases) : **3,8 ms en p50**, soit ~0,2 ms de fusion par source ;
    - blocs modifiés dans les nuages : chaque bloc posé invalide les 18 nuages (jusqu'à 24 `invalidated_block` par source en 200 ticks), dimension à **101–106 ms en p95** et **64,6 ms en p50** sur une fenêtre de 200 ticks. **Nouveau pire cas** : au-delà de 50 ms, le serveur perd des ticks.
  - À faire : l'étalement sur plusieurs ticks ou le délai après un changement de bloc devient nécessaire dès qu'il y a beaucoup de sources proches. Pistes : étalement des sources sur plusieurs ticks, délai avant de relancer la recherche après un changement de bloc (le gaz réagirait un peu plus tard), mise à jour partielle du nuage.
- [x] **Radiation I sur toute la portée** : toute dose > 0 donne Radiation I (confirmé en jeu dès 0,05 de gaz). À revoir avec l'accumulation : les paliers s'appliquent à la dose accumulée, et le plancher de la courbe fixe la dose en bordure. Faut-il un seuil « sans effet » ? **Décidé le 29/12/2026 : oui**, une dose minimale avant Radiation I, réglable en config ; la valeur reste à trouver par des tests (voir « Régler »).
  - **Codé le 29/12/2026** : clé `radiation_level_0` (float, 0 à 1, **0,5 par défaut**, première valeur à tester, décidé le 29/12/2026 ; 0 = comportement d'avant). Une dose jusqu'au seuil inclus ne donne aucun effet (`RadiationCapability.getAmplifier`, donc aussi les entités sources et `/cn radiation gas profile`). Une potion de Radiation I donne au moins le seuil plus sa marge. Le minimum de `radiation_level_1..3` passe à 1, ce qui garde le seuil sous Radiation II sans vérification d'ordre. `/cn radiation info` : tendance « Radiation 1 » sous le seuil, raison « below threshold » sans effet. Gametests : 70 sur 72, les 2 échecs (`ReactorInputFluidManagerGameTest`) ne concernent pas la radiation.
- [x] **Les frames d'invulnérabilité divisent les dégâts de radiation par deux** (test du 11/12/2026). Le coup tombe toutes les 5 ticks, mais un coup sur deux est refusé par `hurt` (3 426 sur 6 052 chez les mobs) : `2^niveau toutes les 5 ticks` donne en réalité `2^niveau toutes les 10 ticks`. À trancher : ajouter le type `radiation` au tag `BYPASSES_COOLDOWN` (les dégâts prévus s'appliquent, et ils doublent), ou garder ce comportement et réécrire la formule et les commentaires.
  - **Décidé le 29/12/2026 : à corriger, au moins 10 ticks entre deux coups** (choix C du message à l'équipe) : le coup de radiation tombe toutes les 10 ticks au lieu de 5, avec les mêmes dégâts par coup (`2^niveau`). Les dégâts réels restent ceux d'aujourd'hui, plus aucun coup n'est refusé par les frames, et le code dit ce qu'il fait. À coder ; ensuite, `damage_hits_ignored` doit tomber à ~0 dans la télémétrie (sauf un coup juste après des dégâts d'une autre source).
  - **Codé le 29/12/2026** : `RadiationEffect.shouldApplyEffectTickThisTick` passe à `% 10`. Le rafraîchissement de la fuite de tuyau (`RadiationEffectHandler`, `% 5`) ne change pas : il doit rester sous `CONTACT_HOLD_TICKS` (10). Texte de `/cn radiation info effect` mis à jour. À vérifier dans une session de télémétrie : `damage_hits_ignored` à ~0.
  - Cas vu au niveau 2 (session `2026-12-11_20-41-18`) : un coup plus fort pendant les frames n'est pas refusé, Minecraft n'applique que la **différence** avec le coup précédent (0,5 − 0,25 = 0,25, puis l'armure : 0,1912 PV perdus). La télémétrie le compte dans `damage_reduced` (0,3088) et non dans `damage_hits_ignored`. Disparaît si `BYPASSES_COOLDOWN` est ajouté.
- [x] **L'armure normale réduit les dégâts de radiation d'environ 79 %** (test du 11/12/2026 : un coup de 1 fait perdre 0,208 PV). Le type `radiation` n'est pas dans `BYPASSES_ARMOR`, donc l'armure, les enchantements et l'effet Résistance s'ajoutent à la résistance aux radiations (avec la combinaison à 0,75, son armure retire encore 23 % du reste). Une armure en diamant ou en netherite protège donc presque autant que la combinaison contre les dégâts, mais pas contre la montée de la dose. À trancher : ajouter `BYPASSES_ARMOR` (seule la combinaison protège), ou garder.
  - **Décidé le 29/12/2026** : les armures normales ne protègent pas de la radiation ; seules la combinaison anti-radiation et l'attribut de résistance aux radiations protègent. Ajouter le type `radiation` aux tags `BYPASSES_ARMOR` (points d'armure) et `BYPASSES_ENCHANTMENTS` (Protection). La combinaison n'en dépend pas : elle agit par `IRRADIATED_RESISTANCE` (0,25 par pièce, 1 avec les 4 pièces = aucune dose ni dégât), appliqué directement par `RadiationEffect`, pas par l'armure. Une combinaison incomplète ne sera plus complétée par ses points d'armure (le « −23 % du reste » disparaît).
  - **Codé le 29/12/2026** : le type `radiation` est ajouté à `minecraft:bypasses_armor` et `minecraft:bypasses_enchantments` (`CNDamageTypeTagsProvider`, runData relancé). `fan_radiation` (coup direct du ventilateur) n'y est **pas** : ce coup ne passe pas par la résistance aux radiations, donc l'armure (celle de la combinaison comprise) reste sa seule protection. Texte de `/cn radiation info effect` mis à jour (l'armure n'y est plus affichée).
  - **Ouvert** : l'effet Résistance (potion, tag `BYPASSES_RESISTANCE`) doit-il lui aussi ne plus réduire les dégâts de radiation ?
- [ ] **Un villageois meurt en 190 ticks dès Radiation I, quel que soit le débit** (sessions `2026-12-11_23-33-29`, `2026-12-12_09-53-52` et `2026-12-12_09-56-01`). Avec un débit de 0,31 (derrière un mur) comme de 4,40 (sans mur), la première application suffit à passer au niveau 1 (`dose=0.0039`), puis les dégâts du niveau 1 (1 PV effectif toutes les 10 ticks, frames comprises) tuent les 20 PV du villageois en 190 ticks. Même si l'entité source s'éloigne (`reason=stopped` après 45 ticks), la rémanence garde le niveau 1 jusqu'à la mort. Le blocage réduit la dose mais pas l'issue. Lié aux constats « Radiation I sur toute la portée » et frames d'invulnérabilité, et aux chauves-souris (50 ticks pour 6 PV).
  - Revu par le gaz (session `2026-12-12_11-57-38`) : un villageois (œuf d'apparition) dans le gaz à un débit de 2,4 à 4,8 meurt aussi en **190 ticks** en Radiation I. Un second (`/summon`), à un débit de 30, passe en Radiation III et meurt en 81 ticks. Le joueur était en spectateur (`reason=immune`) : les dégâts venaient du gaz seul, comportement attendu.
- [x] Effet de jeu relevé, non corrigé : passer en spectateur puis revenir remet la dose d'un joueur à 0 (réservé aux admins). **Décidé le 29/12/2026 : on laisse.** Un joueur qui peut passer en spectateur ne joue pas en survie, et être irradié en spectateur serait pénible.

#### Tests à faire

- [x] **Seuil « sans effet » à 0,5** (`radiation_level_0`, ajouté le 29/12/2026) : rester en bordure d'un nuage avec une session de télémétrie, et noter le temps jusqu'à Radiation I. Attendu : `0,5 / (débit × gain_speed 0,25)`. Le débit en bordure n'est pas ~0,05 (erreur corrigée le 29/12/2026) : la courbe garde un plancher de 0,1 (`RadiationProximity`), donc débit en bordure = 0,1 × force, soit 1,5 pour une force 15, et ~1,3 s attendues (~20 / force secondes en général). À noter : la dose s'accumule tant qu'il y a un gain, donc le seuil retarde Radiation I sans rendre un faible débit sans danger.
  - **Testé le 29/12/2026** (sessions `2026-12-29_19-49-10` et `2026-12-29_20-03-32`, survie, `radiation_level_0 = 0.5` dans le toml) : Radiation I commence toujours entre 0,503 et 0,509 de dose. Délais mesurés conformes à la formule : biome (débit 2,51) 0,75 s, bordure de gaz à 1 bloc du bord (débit 1,51) ~1,3 s. Dans l'autre sens, l'effet s'arrête quand la dose redescend sous 0,5 (0,4759), avant la fin de l'épisode. Conclusion : avec une source de force 15, aucun point du nuage ne laisse plus de 1,3 s ; le seuil n'ignore que les passages très brefs (voir la question ouverte ci-dessous).
  - Attention : une clé déjà écrite dans `createnuclear-server.toml` garde sa valeur. Le toml de dev avait `radiation_level_0 = 0.0` (écrit avec l'ancienne valeur par défaut), d'où une première session (`2026-12-29_19-39-24`) faussée.
  - **Ouvert** : la bordure d'un nuage doit-elle être sûre ? Aujourd'hui elle donne Radiation I en ~1,3 s (force 15). Pistes, rien de décidé :
    - A. Garder : le gaz est dangereux partout, le seuil n'ignore que les passages brefs. Rien à coder.
    - B. Baisser le plancher de la courbe (0,1 → 0,02 ou 0) : la bordure devient presque inoffensive. Touche aussi les biomes irradiés, les entités sources et les zones d'explosion (même courbe) ; profils à refaire.
    - C. Débit minimal sous lequel une source ne compte pas : ciblé, mais un réglage de plus, qui dépend de la force de la source.
- [x] **Frames et armure vérifiées en jeu le 29/12/2026.** Session `2026-12-29_19-49-10` (survie, sans armure, Régénération 255) : 314 coups, aucun refusé (`damage_hits_ignored` absent), 20 coups par fenêtre de 200 ticks, PV perdus = `2^niveau` (1, 2, 4). Seulement 4 coups réduits (`damage_reduced` de 1 ou 2), chacun juste après un changement de niveau : le nouvel effet repart de zéro et son coup tombe dans les frames du précédent (seule la différence est appliquée). Session `2026-12-29_20-03-32` (armure en diamant sans enchantement) : PV perdus toujours 1 puis 2, contre 0,208 pour un coup de 1 le 11/12/2026 : l'armure est bien ignorée.
- [ ] Vérifier dans les sessions les raisons de fin `unloaded_to_chunk` et `discarded` (jamais vues en test) : un épisode fermé au déchargement d'un chunk, et pas laissé ouvert. À faire avant le rapport.
- [ ] Remesurer le coût du gaz (3 et 18 sources, croissance et blocs modifiés) une fois l'étalement ou le délai après un changement de bloc en place.
- [ ] Après les réglages : rejouer des sessions de télémétrie pour confirmer les nouvelles valeurs (temps de récupération, `max_generation`, morts par radiation).

### 4. Blocage des radiations par les blocs — fait et testé, questions laissées à l'équipe

**Faite par l'utilisateur** (11-12/12/2026). Code et tests terminés le 12/12/2026 ; il ne reste que les « Questions à trancher », laissées à d'autres membres de l'équipe. Avant la tâche 4, `RadiationCloud.visit()` traitait tout bloc autre que l'air ou le gaz comme un mur à 100 % (y compris le verre, les torches, l'eau).

#### Fait

##### Modèle (décidé)

- **Blocage soustractif.** Chaque bloc a une valeur de blocage, dans la même unité que la force des sources (air 0). Ce qui passe derrière un bloc = force − blocage ; les blocs traversés s'additionnent (source de 40 derrière deux planches à 10 : 40 − 20 = 20) ; la radiation s'arrête quand la force restante tombe à 0.
- **Contribution derrière un mur** : `force restante = force − blocage cumulé`, et la taille de la zone est **recalculée avec la force restante** (`R'`, pour le gaz `force restante × rangePerStrength`). Contribution = `force restante × proximité(d / R')`, `d` restant la distance à la source. Le mur affaiblit la radiation **et** raccourcit la zone : une force restante faible peut ne plus rien atteindre si le mur est déjà loin de la source. Courbe : `RadiationProximity` (tâche 2, partie 1), via `GasTuning.ACTIVE.proximity` pour le gaz.
- **« Meilleur chemin »** (décidé le 11/12/2026). Un chemin peut garder plus de force mais faire un détour, un autre être plus court mais traverser un mur ; aucun n'est meilleur dans tous les cas, alors qu'un parcours de type Dijkstra a besoin d'un critère unique. Choix : Dijkstra (file de priorité), priorité = **blocage cumulé** (coût d'un pas = blocage du bloc où l'on entre), à égalité le **nombre de pas**. `d` = distance effective du chemin retenu (vol d'oiseau + détour) : le gaz contourne toujours mal les murs, sans coût par pas en plus. En plein air (blocage 0 partout), parcours identique à l'ancien BFS. Limite acceptée : un long détour sans mur l'emporte sur un mur fin traversé, même si sa contribution finale est un peu plus faible.
  - Écartés : A* (utile pour une seule cible, sans cible c'est un Dijkstra), Dijkstra par seaux (Dial, plus rapide mais blocages entiers ; à reprendre si la file de priorité coûte trop), propagation façon lumière (incrémentale, mais nuage en losange et autre modèle de contribution ; en réserve si le cache est trop compliqué), raycast par case (ne contourne pas, O(n × r)).
- **Stockage : data map** `createnuclear:radiation_blocking` (`RadiationBlocking`). Forme courte `"bloc": valeur` ou `{"value": …}`, par bloc ou par tag, modifiable par datapack ou KubeJS. Fluides (eau, lave) : valeur par bloc de fluide, dans la même data map. Les blocs légers (fleurs, herbes, torches) sont listés dans les données à 0 plutôt que traités par une exception dans le code.
  - Options écartées : tags de blocs (seulement en paliers, peu adapté à des valeurs comme 1, 10 ou 100) ; `RadiationRegistry` étendu aux blocs.
- **Valeur de base** : tout bloc non listé (hors air) bloque `RadiationBlocking.BASE` (15). Constante ou config serveur : voir « Questions à trancher ».

##### Implémentation

- [x] **Data map** (11/12/2026) : `RadiationBlocking`, valeurs de départ dans `CNRadiationBlockingProvider` (généré par `runData`). Le verre renforcé (80 en direct) est aussi dans `c:glass_blocks` (2) : vérifié en jeu, la valeur directe l'emporte.
  - Valeurs : 0 fleurs, pousses, cultures, rails, herbes, fougères, buisson mort, torches, lianes, neige ; 1 feuilles, laine, vitres, barrières, portillons, portes et trappes en bois ; 2 blocs de verre ; 3 dalles et escaliers en bois ; 4 eau ; 5 planches ; 6 bûches ; 8 terre (dont `grass_block`) et sable ; 10 lave ; 25 obsidienne ; 30 bloc de fer. Blocs du mod : acier 40, verre renforcé 80, plomb et casing du réacteur 100. Pierre, béton et autres blocs non listés : valeur de base (15).
- [x] **Gaz** (fait et testé le 11/12/2026, session `2026-12-11_22-22-22` : `RadiationCloud`, `concentrationBehind`, `remainingRange`) : la recherche traverse les blocs tant que la force restante est > 0 et garde pour chaque case le meilleur chemin (une case déjà visitée est revue si un chemin meilleur l'atteint).
  - Test (cubes fermés sol compris, source de force 15) : **planches** (5) → le gaz sort avec une force de 10 et une portée de 10 (joueur à ~10 blocs : `gas=1.0053`, soit `10 × plancher 0,1`) ; **pierre** (15) et **verre renforcé** (80) → nuage identique, limité à l'intérieur (242 cases, portée 6), rien dehors. Coût : ~2,2 ms pour ~3 700 cases, environ 2 fois plus cher par case que l'ancien BFS (file de priorité, cases revues).
  - Effet relevé : `grass_block` est dans `#minecraft:dirt` (8), donc une source posée sur l'herbe envoie du gaz dans la couche d'herbe (force 7, portée 7) ; la terre dessous arrête tout. Plus de cases qu'avant en plein air et sur terrain naturel, et une source souterraine visite toute la pierre à sa portée : d'où le cache.
- [x] **Cache des nuages stables** (fait et testé le 11/12/2026, session `2026-12-11_23-07-22`) : un nuage `FULL` ou `ENCLOSED` garde son résultat et ses cases visitées. Il recherche à nouveau si un bloc visité ou voisin change de valeur de blocage (`ServerLevelMixin` sur `onBlockStateChange` : joueurs, pistons, fluides, explosions, contraptions ; changement sans effet sur le blocage ignoré), si la force change, si un chunk se charge dans sa portée, ou si les data maps sont rechargées (`DataMapsUpdatedEvent`).
  - Test (cube de verre renforcé, 242 cases) : 0,13 ms par mise à jour en calcul, **0,02–0,03 ms** en cache ; pics de 0,6 à 1,4 ms aux modifications du cube, puis retour au cache. Cube ouvert : le nuage repousse de 6 à 15 (2 372 cases), 0,6 ms en p50 une fois `FULL` (la fusion, voir la télémétrie).
- [x] **Entités sources** (code fait le 11/12/2026, testé le 12/12/2026, sessions `2026-12-11_23-33-29`, `2026-12-12_09-53-52` et `2026-12-12_09-56-01`) : raycast de la source vers la cible, somme des blocages traversés. `EntityRadiationSource.blockingBetween` (`BlockGetter.traverseBlocks`, bloc du porteur ignoré, arrêt dès que la force est atteinte, chunk non chargé = mur plein) et `rateAt(niveau, distance, bloqué)` avec `R' = portée × restante / force`. Distance mesurée pieds à pieds, rayon entre les centres des boîtes. Pas de particules (seul le gaz en a).
  - Sans mur : débits identiques à la formule (porteur en Radiation IV, force 8 : 3,13 à 5,51 blocs, 4,88 à 4,54, 2,78 à 5,73).
  - Montage : villageois enfermé dans des planches de chêne (ouverture : un bloc vide et une dalle), mur de planches 1 × 2 à 4 blocs, joueur en Radiation IV. Rien ne passe tant que le mur est là et que le villageois est à plus de 4,5 blocs (une planche laisse une force de 3, portée 4,5). Mur cassé : la contagion arrive par l'ouverture, aux débits sans mur.
  - Mesuré le 12/12/2026 : avec mur, `rate=0.31` à 3,81 blocs (X = -76), stable sur 20 applications (pas de fuite par l'ouverture ni la dalle) ; sans mur, `rate=4.3986` à 4,80 blocs (X = -75). Le mur divise le débit par ~15 alors que le joueur était plus près. « 6 blocs » comptés du bloc du villageois au bloc du joueur font ~4,8 en distance pieds à pieds.
  - Relevé pendant ce test : les dalles, escaliers, barrières, portes et trappes en bois n'étaient pas dans la data map et bloquaient 15, plus qu'une planche pleine (5). Valeurs du bois ajoutées (voir la data map).
- [x] **Télémétrie** (code fait le 12/12/2026, session `2026-12-12_10-26-30`) :
  - gaz, par source : `updates_cached` / `updates_searched` (`RadiationCloud.isLastFromCache`), `search_ms` (recherche ou lecture du cache seule) à côté de `update_ms` (recherche + fusion), et `invalidated_block` / `invalidated_chunk` / `invalidated_strength` / `invalidated_data_map` (`RadiationCloud.Invalidation` : première cause avant chaque mise à jour, seulement si un cache existait) ;
  - contagion des entités : attribut `blocked` dans `contagion started`, métrique `entity_blocked` ; rayons entièrement bloqués (cible à portée, plus aucun débit) : `entity_blocked_out`, `entity_blocked_out_value`.
  - Vérifié : cube de verre renforcé (242 cases) servi 68 fois sur 68 par le cache (`update_ms` 0,01) ; nuage `ENCLOSED` de 2 267 cases : `search_ms` < 0,001 en cache mais `update_ms` 0,5, donc **les 0,5 ms restantes sont la fusion** dans la carte du gestionnaire ; en recherche : 1,55 ms + 0,5 de fusion. `blocked=0.0` vu sans mur.

##### Tests validés

Tous les tests sont faits (12/12/2026). Mode `SUM` dans la config du monde de test : les concentrations des sources s'additionnent.

**Blocage (gaz et contagion)**

- [x] **`runData`** : les valeurs du bois sont dans `radiation_blocking.json` (`wooden_slabs` et `wooden_stairs` 3 ; `wooden_fences`, `fence_gates`, `wooden_doors`, `wooden_trapdoors` 1).
- [x] **Rayon entièrement bloqué par des planches** (session `2026-12-12_11-57-38`) : joueur en Radiation IV (dose 75, montée par le gaz), villageois derrière des planches. `entity_blocked_out` = 19, valeur bloquée 5 ou 10 (une ou deux planches sur la ligne), **aucun `contagion started`**, `entity=0` chez les villageois : la contagion ne passe jamais le mur.
  - Limites : le villageois était aussi dans le gaz des sources (il en est mort, voir le constat des 190 ticks à la tâche 3) ; l'événement de rayon bloqué n'enregistre pas la distance, donc les ~4,8 blocs ne sont pas confirmés par le log.
- [x] **Verre renforcé contre gaz et contagion** (session `2026-12-12_12-05-34`, 18 sources) : un villageois enfermé dans un cube de verre renforcé (80), un autre dans un cube de planches (5).
  - Verre renforcé : le villageois n'apparaît **jamais** dans le log (aucun gaz, aucune dose). Le joueur, en Radiation IV (dose 75) de +447 à +605, émettait vers lui : 7 `entity_blocked_out`, tous à **80**. Test propre, sans gaz autour de la cible.
  - Planches : deux villageois à la suite reçoivent **30 de gaz** (force 10 par source après une planche, additionnée sur les 18 sources), passent en Radiation III et meurent en 81 et 86 ticks, avec `entity=0` : morts du gaz, pas de la contagion.
  - Le joueur en spectateur (`immune` à +605) perd sa dose et n'émet plus. Les 5 rayons bloqués suivants (valeur 5 ou 10) viennent du villageois des planches, devenu source à son tour (Radiation II–III) : ils s'arrêtent dans une ou deux planches. Aucun `contagion started` sur toute la session.

**Cache**

- [x] **Invalidations du cache** : les 4 causes vues, chacune suivie d'une seule recherche puis du retour au cache.

  | Cause | Session | Résultat |
  |---|---|---|
  | Aucune (blocs intacts, joueur déplacé jusqu'à ~25 blocs) | `2026-12-12_11-01-38` | aucun `invalidated_*`, 63 mises à jour sur 63 en cache |
  | `invalidated_block` | `2026-12-12_11-07-52` | à presque chaque mise à jour tant que des blocs changent dans les nuages (30 à 40 par source en ~1 200 ticks) |
  | `invalidated_strength` | `2026-12-12_11-07-52` | une fois par série de changements de force (les suivants tombent sur un nuage en croissance, sans cache : voulu) |
  | `invalidated_data_map` | `2026-12-12_11-14-38` | après `/reload` : 1 par source, 7,3 à 10,7 ms par source, **25,6 ms** pour la dimension dans ce tick |
  | `invalidated_chunk` | `2026-12-12_11-21-43` | pendant l'absence, nuages en pause (`cells=0`, aucune mise à jour comptée) ; au retour, 1 par source, 6 à 8,2 ms par source, **21,3 ms** pour la dimension |

  - À la session `2026-12-12_11-14-38`, la téléportation à 3 000 blocs n'avait rien déchargé : les sources étaient dans les chunks de spawn, toujours chargés.

**Coût** (sources de force 15 ; budget d'un tick : 50 ms)

- [x] **3 sources** à 2 blocs d'écart, en plein air (session `2026-12-12_11-01-38`, `max_concentration` 43,7) :
  - croissance (recherche à chaque mise à jour, ~7 560 cases par nuage) : 1,6 à 2,2 ms par source en p50, jusqu'à 7 ms ; dimension à **5,5 ms en p50 et 18,7 ms en p95** dans un seul tick, pendant les ~15 mises à jour de croissance. Le cache n'aide pas pendant cette phase ;
  - stable (63 mises à jour sur 63 en cache pour chaque source) : `search_ms` < 0,001 ; fusion seule : **0,6 ms pour la première source** (carte vide, insertions et agrandissements), **0,19 ms pour les suivantes** (cases déjà présentes) ; dimension à **1,0 ms en p50** (9 088 cases combinées) ;
  - blocs modifiés (session `2026-12-12_11-07-52`) : un bloc posé dans des nuages qui se recouvrent invalide **les 3 à la fois** ; 5,2 à 5,7 ms de recherche par source, dimension à **17 ms en p50 et 35 ms en p95**, une seconde sur une, tant que le joueur construit.
- [x] **18 sources** en grille 6 × 3 (session `2026-12-12_11-54-17`, `max_concentration` 259) :
  - croissance : dimension à **33 ms en p50 et 83 ms en p95** ;
  - stable : **3,8 ms en p50** (10 552 cases), ~0,2 ms de fusion par source ;
  - blocs modifiés : les 18 nuages invalidés ensemble, dimension à **101–106 ms en p95** et 64,6 ms en p50 ; revu à **100,7 ms** en p95 à la session `2026-12-12_12-05-34`. **Pire cas mesuré** : le serveur perd des ticks.

#### Reste à faire

Le coût du gaz reste un constat ouvert de la tâche 3 (pistes : étalement sur plusieurs ticks, délai après un changement de bloc, mise à jour partielle).

##### Questions à trancher

Laissées à d'autres membres de l'équipe (12/12/2026). Les recommandations ci-dessous sont des propositions, pas des décisions.

- [x] **Zones après explosion** (code avec la tâche 5) : la zone a un rayon de `size × 30` blocs ; un raycast depuis le centre coûterait cher, et le relief bloquerait toute la zone derrière une colline alors que les retombées se déposent partout. Options :
  - A. aucun blocage : simple, mais un bunker ne protège de rien ;
  - B. blocage limité aux **N derniers blocs** autour de la cible, sur la ligne vers le centre (N en constante, par exemple 8) : au plus N blocs lus par entité et par calcul, un abri protège, une colline lointaine non, même modèle soustractif ;
  - C. raycast complet depuis le centre : écarté (coût, relief).
  - **Décidé le 29/12/2026 : B** (« sinon on s'embarque dans des trucs beaucoup trop compliqués »). N en **config serveur**, borné de 0 à 16 (décidé le 29/12/2026 ; 0 = les murs ne bloquent pas les retombées ; la borne protège la performance : N blocs lus par entité et par calcul). Valeur par défaut proposée : 8. À coder avec la tâche 5.
- [x] **Valeur de base : constante ou config serveur ?** Le document prévoyait « réglable en config serveur » ; elle est codée en constante (`RadiationBlocking.BASE` = 15). **Décidé : elle reste une constante** (V4 de l'étape 6 de la tâche 3 ; les admins règlent déjà n'importe quel bloc par la data map).
- [ ] **Valeurs de départ restantes** : blocs partiels de pierre (dalles, escaliers, murets) et tapis, qui bloquent aujourd'hui la valeur de base (15) comme un bloc plein. Attention : les tags `minecraft:slabs` / `stairs` recouvrent ceux du bois (la valeur directe ou le tag le plus précis doit l'emporter). À régler avec la tâche 3.
  - **Décidé le 29/12/2026** : un bloc **non plein** bloque **0** par défaut (dalles, escaliers, murets, vitres, barreaux, portes, trappes, barrières, tapis… ; une dalle double reste un bloc plein). La data map peut quand même donner une valeur à un bloc non plein (par exemple une porte blindée d'un addon), et une constante dans le code permet de couper cette possibilité. Conséquence : les blocs non pleins qui ont déjà une valeur dans la data map la gardent (dalles et escaliers en bois à 3, vitres, portes, barrières… à 1) ; les autres (dalles et escaliers de pierre, murets, tapis…) valent 0. Il n'y a plus besoin d'ajouter `minecraft:slabs` / `stairs`, donc le problème de ces tags qui recouvrent ceux du bois disparaît.
  - **Décidé le 29/12/2026 : choix C, data map générée + règle au lancement pour les autres mods.**
    - **Datagen** : une valeur explicite pour **chaque bloc** vanilla et Create Nuclear (~1 100 entrées dans `radiation_blocking.json`), calculée par une formule qui ne vit que dans la datagen. Valeurs visibles, relues avant le commit, modifiables par datapack ou KubeJS.
    - **Au lancement** (`RadiationBlocking.of`) : data map d'abord ; un bloc **absent** de la data map (bloc d'un autre mod, inconnu de la datagen) prend 0 s'il n'est pas plein, sinon la valeur de base (15). Les blocs vanilla ont tous une entrée : la règle ne sert que pour les autres mods.
    - La question « collision ou forme visuelle » n'est plus posée à l'équipe : c'est un réglage du générateur et de la règle au lancement. **Décidé le 29/12/2026 : la collision** (`isCollisionShapeFullBlock`, en cache par état de bloc), pas l'opacité. Verre, feuilles, slime et glace comptent alors comme pleins, la neige poudreuse non ; la data map corrige. Un bloc plein mais transparent d'un autre mod (son verre, par exemple) bloque donc 15 : en cas de doute, le bloc protège.
    - Principe de la formule de la datagen (décidé le 29/12/2026, détail ci-dessous) : la famille de matière vient du tag d'outil (`mineable/pickaxe` pierre et métal, `mineable/axe` bois, `mineable/shovel` terre et sable, `mineable/hoe` végétal), qui fixe une plage de valeurs ; la dureté (`destroyTime`) place le bloc dans la plage, avec un plafond (obsidienne). La dureté seule ne suffit pas : le bois (2,0) est plus dur que la pierre (1,5), la terre et le sable (0,5) sont tendres mais bons écrans, les fluides valent 100, les blocs incassables −1.
    - **Décidé le 29/12/2026 : formule de la datagen** (pour les blocs pleins sans valeur écrite à la main) : `min(plancher + pente × dureté, plafond)` selon le tag d'outil ; un bloc avec plusieurs tags prend la plus haute valeur.

      | Tag d'outil | Plancher | Pente | Plafond |
      |---|---|---|---|
      | `mineable/pickaxe` | 10 | 2,5 | 30 |
      | `mineable/shovel` | 6 | 4 | 10 |
      | `mineable/axe` | 2 | 2 | 8 |
      | `mineable/hoe` ou aucun outil | 1 | 2 | 4 |

      Exemples : stone 13,8 ; cobblestone 15 ; deepslate 17,5 ; dirt et sable 8 ; bûches et planches 6 ; laine 2,6 ; verre 1,6. Les valeurs écrites à la main l'emportent sur la formule. Les cas où la formule se trompe (glace, bloc de neige, crying obsidian, blocs de métal, farmland, dirt path, coffres) seront corrigés plus tard par des valeurs à la main : risque faible, une valeur se change dans la data map sans toucher au code.
    - **Décidé le 29/12/2026** : les blocs de dureté −1 (bedrock, barrier, end portal frame, command blocks…) reçoivent une valeur écrite **à la main** dans la datagen, la formule ne s'y applique pas.
    - **Décidé le 29/12/2026** : la règle au lancement pour les blocs des autres mods reste « 15 si plein, sinon 0 » ; la formule n'y est pas utilisée.
- [ ] **Garder la carte fusionnée quand aucun nuage n'a changé** : piste d'optimisation. Mesuré avec 3 sources stables : ~1 ms par seconde, uniquement pour la fusion (voir « Coût » dans les tests validés). Elle supprimerait ce coût (3,8 ms avec 18 sources), mais pas les pics de croissance et de blocs modifiés, qui sont les vrais points lourds.
  - **Reste en question** (29/12/2026). Sans risque à reporter : optimisation pure, aucun changement de comportement, coût actuel faible. Piste de l'équipe : pendant ou après la tâche 8. Proposé : la ranger avec l'étalement du gaz sur plusieurs ticks (même code, `RadiationGasManager`).

#### Tests à faire

Aucun sur le code actuel. Quand les questions ci-dessus seront tranchées :

- [ ] Valeurs de départ restantes : vérifier que les dalles et escaliers en bois gardent leur valeur de la data map (3), et que les blocs non pleins sans valeur (dalles et escaliers de pierre, murets, tapis) valent 0.
- [ ] Carte fusionnée gardée (si faite) : remesurer le coût stable avec 3 et 18 sources.

### 5. Déclaration des émetteurs (« qui émet quoi ») — en cours

Aujourd'hui, seul `RadiationSourceBlock` émet. Même principe que `ItemRodTypesValue` ou `BlockStressValues`, avec le `SimpleRegistry` de Create déjà utilisé dans le projet. Choix confirmé le 18/12/2026 : la force du réacteur se calcule, il faut donc du code. Une data map seule ne contient que des valeurs fixes ; elle pourra compléter le registre si les admins doivent régler des forces par datapack. Ce registre ne concerne que les **blocs** : les entités irradiées sont gérées à part (tâche 2).

#### Fait

##### Registre des émetteurs

- [x] **Registre** (18/12/2026) : `api/radiation/RadiationEmitters`, `SimpleRegistry<Block, RadiationEmitter>`.
- [x] **Interface `RadiationEmitter`** (18/12/2026) : `int getStrength(ServerLevel, BlockPos, BlockState)`, force actuelle, 0 = n'émet pas. Une seule instance par type de bloc, donc aucun état par position.
  - Pas d'atténuation (blindage) à part : l'émetteur renvoie directement la force qui sort de son blindage.
- [x] **Transform pour `CNBlocks`** (18/12/2026) : `.transform(radiationEmitter(15))` (force fixe) ou `.transform(radiationEmitter(new MonEmetteur()))` (force calculée, lambda possible).
- [x] **`RadiationSourceBlock` passe par ce registre** (18/12/2026) : sa force vient de sa propriété `STRENGTH`. Scheduled tick de réinscription retiré. Conséquence : une source d'un monde du prototype, jamais enregistrée, doit être cassée et reposée.
- [x] **Repérage des émetteurs dans le monde** :
  - le gestionnaire garde la liste dans le `SavedData`, vérifie à chaque mise à jour que le bloc est toujours déclaré dans `RadiationEmitters` (sinon retrait avec `block_missing`) et relit sa force (18/12/2026) ;
  - bloc sans block entity : inscription dans `onPlace`, retrait dans `onRemove`, comme `RadiationSourceBlock`.

##### Zones irradiées après une explosion — première étape (18/12/2026)

But : une radiation qui varie dans la zone, et une zone qui évolue avec le temps. Avant, la radiation venait seulement du biome `Irradiated Land` : un débit de 2,5 (25 × `biome_rate_factor` 0,1), le même partout. Décidé : zone calculée, aucun bloc posé. Piste écartée : un bloc air custom posé dans le biome (des millions de blocs, envoyés à tous les joueurs).

- [x] **Zone sauvegardée** : `IrradiatedZone` (centre, rayon, force, date de l'explosion), dans `PersistentIrradiatedZones`. Créée par `ReactorMeltdownExecutor.triggerExplosion`, en plus du changement de biome, avec le même rayon (`size × 30`).
- [x] **Débit selon la distance** : force × `proximité(d / rayon)`, même courbe que le gaz, sans propagation. Force 25 (`IrradiatedZone.DEFAULT_STRENGTH`, constante de dev) : ~25 au centre, 7,5 à mi-rayon, 2,5 au bord (comme le biome seul). Distance horizontale : la zone couvre toute la hauteur, comme le biome, donc aussi les mines sous le cratère.
- [x] **Pas de double comptage** : `BiomeRadiation.getRate` donne le débit de la zone, ou celui du biome s'il n'y a pas de zone, jamais les deux. Lu par la dose accumulée et par le compteur Geiger. `biome_rate_factor` ne s'applique pas aux zones.
- [x] **Plusieurs zones** : combinées entre elles selon `gas_overlap_mode` (`max` / `sum`). Leur débit s'ajoute aux autres sources et alimente la dose accumulée.
- [x] **Chunk restauré** : la zone n'agit que sur les chunks encore irradiés, donc elle s'arrête dans un chunk restauré.

##### Tests validés

- [x] **`RadiationSourceBlock` par le registre** (sessions `2026-12-18_19-53-08` et `2026-12-18_19-53-55`) : un seul `source added` à la pose ; 6 changements de force au clic droit, un `strength changed` chacun ; cache conservé entre les changements ; après relance du monde, source retrouvée avec la même force et la même portée (6) ; `block_removed` à la casse.
- [x] **Zones** (sessions `2026-12-18_20-47-51` et `2026-12-18_20-49-42`) :
  - du bord au centre : `biome` passe de 2,5 à 18,2 puis 24,8, sans saut à la jonction entre la zone et le biome seul ;
  - relance du monde : même débit au même endroit (18,6681 avant et après) ;
  - chunk restauré près du centre : 24,6 avant, aucun gain après ;
  - mobs : ils reçoivent aussi la zone (2,5 à 3,4 près du bord) ;
  - compteur Geiger : vérifié en jeu.

#### Reste à faire

##### Registre et repérage

- [ ] **Épicentre et points de départ**, à ajouter à `RadiationEmitter` en méthodes `default` avec le réacteur, seul à en avoir besoin :
  - `BlockPos getEpicenter(...)` : point qui sert au calcul des distances, par défaut la position du bloc ;
  - points de départ du nuage : par défaut les voisins du bloc ; pour un multibloc, les blocs d'air collés à l'extérieur de la structure.
- [ ] La recherche de `RadiationCloud` part des points de départ, avec comme distance initiale leur distance à l'épicentre.
- [ ] Bloc avec block entity : inscription dans le tick (`getTicker`). Cas du réacteur : le tick du contrôleur existe déjà. À éviter pour des blocs très nombreux (minerais) : les minerais ne sont probablement pas des sources de gaz.
- [ ] Avant la sortie : retirer `RADIATION_SOURCE` de l'onglet créatif ; il reste utilisable par `/setblock` et `/give`.

##### Cas du réacteur multibloc

**Reporté** (18/12/2026) : le réacteur en fonctionnement n'émet pas pour l'instant, les zones après explosion passent avant. Attendent avec lui : l'inscription des blocs avec block entity, l'épicentre et les points de départ du nuage.

- [ ] **Seul `REACTOR_CONTROLLER` est déclaré émetteur** : il représente tout le réacteur.
- [ ] **Épicentre** : le centre du multibloc. **Points de départ** : les blocs d'air collés à l'extérieur de la structure (cf. `multiblockBounds` dans `ReactorMeltdownExecutor`).
- [ ] Son `RadiationEmitter` lit `ReactorControllerBlockEntity` :
  - `isAssembled() == false` → force 0 ;
  - **fonctionnement normal** → faible radiation, portée ~1 bloc autour de la structure ;
  - **proche de l'explosion** → vraie fuite, force et portée qui montent avec la surchauffe (`DefaultOverheatController.getOverHeat()`).
- [ ] Config serveur (`CRadiation`) : dose et portée en fonctionnement normal, seuil de surchauffe de la fuite, force maximale de la fuite.
- Le réacteur **ne dépend pas** de la tâche 4 : son blindage est défini par son émetteur. Limite acceptée : casser un casing ne crée pas de fuite localisée (ça désassemble le réacteur).

##### Zones après explosion

- [ ] **Évolution dans le temps**, calculée à partir de l'heure de jeu et de la date de l'explosion, donc juste même après un déchargement des chunks. Principe décidé le 29/12/2026 (choix A ci-dessous) : la force baisse, le rayon reste fixe. Attend encore la durée et la valeur finale.
- [ ] **Nettoyage des zones restaurées** : une zone reste dans la sauvegarde même quand tous ses chunks sont restaurés. Si une autre explosion irradie à nouveau un de ces chunks, l'ancienne zone y redevient active (débit doublé en mode `sum`).
- [ ] **Explosion sur un sol déjà irradié** : `BiomeIrradiationService.circularArea` s'arrête tout de suite si le biome au centre est déjà irradié, donc aucun chunk n'est ajouté. La zone est quand même créée, mais elle n'agit que sur les chunks déjà enregistrés :
  - une deuxième explosion ne change rien au-delà des chunks de la première (ni biome, ni débit) ;
  - dans un biome irradié sans chunk enregistré (`/fillbiome`, par exemple), la zone n'a aucun effet : le débit reste celui du biome (2,5).
  - Piste : retirer cet arrêt, pour que les chunks du rayon soient toujours convertis et enregistrés. À faire avec le nettoyage des zones restaurées.
  - **Décidé le 29/12/2026** : une explosion dans une zone déjà irradiée **augmente le débit** dans la zone, et les **nouveaux chunks touchés deviennent irradiés**. Les chunks du rayon sont donc toujours convertis et enregistrés (première partie de la piste).
- [ ] **Débit de zone sur un sol qui n'a pas l'air irradié** (vu le 27/12/2026 avec `/cn radiation info @s place`) : joueur en Plains (valeur 0), chunk marqué irradié, la zone 1 donne 2,73 (distance 85,6 pour un rayon de 112). Deux causes possibles, d'après `BiomeIrradiationService.circularArea` :
  - **chunk restauré puis réinscrit** : `circularArea` enregistre tous les chunks du carré qui entoure le cercle ; une deuxième explosion a pu réinscrire ce chunk sans reconvertir son biome à cet endroit, et l'ancienne zone y redevient active (lien avec le nettoyage des zones restaurées) ;
  - **coins du carré** : un chunk en bordure est enregistré alors qu'une partie de son biome est hors du cercle.
  - Dans les deux cas, on reçoit le débit d'une zone dans un biome qui n'a pas l'air irradié. Piste : n'enregistrer que les chunks qui touchent le cercle, et lier chaque chunk à la zone qui l'a converti. À traiter avec les deux points précédents, qui touchent aussi la liste des chunks. `/cn radiation info place` permet de vérifier (chunk, zones, biome).
  - **Reste en question** (29/12/2026) : cette partie de la piste n'est pas encore validée par l'équipe.

##### Questions à trancher

Les recommandations sont des propositions, pas des décisions.

- [x] **Comment la zone évolue-t-elle avec le temps ?**
  - A. la force baisse, le rayon reste fixe : simple, et le biome affiché correspond toujours à la zone ;
  - B. le rayon rétrécit aussi : plus visible, mais il faut restaurer le biome petit à petit, y compris dans les chunks déchargés ;
  - **Décidé le 29/12/2026 : A**. Avec B, le biome ne serait plus en phase avec l'endroit où l'on reçoit vraiment la radiation. La puissance baisse juste au fur et à mesure du temps.
- [ ] **En combien de temps, et jusqu'où ?** Durée de la baisse, et valeur finale : 0, ou un minimum qui oblige à restaurer le biome. Attention : `BiomeRadiation` reprend la valeur du biome (2,5) quand la zone donne 0. À mettre dans la config serveur.
- [x] **Blocage par les murs** : décidé le 29/12/2026, choix B (les N derniers blocs autour de l'entité), voir « Zones après explosion » dans les questions de la tâche 4.
  - **Validé le 01/01/2027** :
    - **ligne en 3D** vers le vrai centre de l'explosion (le `center` de la zone garde son Y) : un bunker fermé protège quel que soit le côté de l'explosion, puisqu'une de ses faces est toujours sur la ligne. Conséquences acceptées : une butte dans les N derniers blocs protège aussi ; près du centre, la ligne est presque verticale et c'est surtout le plafond qui compte. La distance du débit reste horizontale : seul le blocage passe en 3D ;
    - **modèle proportionnel** : `débit × (force − bloqué) / force`, sans rétrécir le rayon (le même mur retire la même part partout dans la zone). Une constante dans le code, sur le modèle de `GasTuning`, permet de passer au modèle du gaz (rayon qui rétrécit) : enum `FalloutBlocking { PROPORTIONAL, SHRINK }` dans `content/radiation/`, qui implémente l'interface `IFalloutBlocking` de `api/radiation/` (comme `ContagionOrigin` et `IContagionOrigin`), avec `ACTIVE = PROPORTIONAL` typé par l'interface. **Ouvert** (tâche 8) : comment un addon choisit ou ajoute un modèle, puisqu'un seul est actif (clé de config, registre, ou modèle enregistré dans chaque zone) ;
    - **une ligne par zone** : chaque zone calcule son propre blocage, sur sa ligne vers son centre, puis les débits sont combinés par `gas_overlap_mode`. Un mur du côté d'une zone ne protège pas d'une autre zone placée de l'autre côté ;
    - le **Geiger et `/cn radiation info place`** lisent le débit après les murs. La commande affiche le détail : débit avant les murs, blocage traversé, débit après ;
    - clé de config serveur **`explosion_zone_wall_depth`** (0..16, 8 par défaut). Calcul à chaque tick sans cache, seulement quand une zone donne un débit ; coût à mesurer ensuite avec la télémétrie ;
    - la profondeur est une **longueur** : le segment part de l'entité (centre de sa boîte) et s'arrête à N blocs vers le centre, ou au centre s'il est plus près. Sur une diagonale, il traverse plus de N cases (jusqu'à environ N × √3, soit ~14 pour 8 et ~28 pour 16) ; l'épaisseur protectrice reste la même dans toutes les directions. Le bloc de l'entité ne compte pas (`EntityRadiationSource.blockingBetween`) ;
    - résultat détaillé **`IrradiatedZone.Exposure(open, blocked, rate)`** : débit sans murs, blocage traversé, débit après les murs. Le tick et le Geiger ne lisent que `rate`, la commande lit les trois. `rateAt(pos)` reste le débit sans murs. Le débit renvoyé par le modèle est borné entre 0 et le débit sans murs (NaN compris), contre un modèle d'addon mal écrit ;
    - **derrière un abri, le débit du lieu est 0** : dans une zone, même entièrement bloquée, la valeur du biome (2,5) ne prend pas le relais (`PersistentIrradiatedZones.isInZone`). Avant, `BiomeRadiation` reprenait la valeur du biome dès que la zone donnait 0 ;
    - `BiomeRadiation.getRate` reçoit l'**entité**, comme `RadiationGasExposure.getRate` : le point d'exposition (centre de la boîte) n'est calculé qu'à un endroit, `BiomeRadiation.exposurePoint`.
  - [x] **Codé le 01/01/2027** : clé `explosion_zone_wall_depth` (`CRadiation`), `api/radiation/IFalloutBlocking`, `FalloutBlocking` (`PROPORTIONAL`, `SHRINK`, `ACTIVE`), `IrradiatedZone.exposureAt` et `Exposure`, `PersistentIrradiatedZones.getRate(level, from)`, `exposuresAt` et `isInZone` (l'ancienne `zonesAt` est retirée), `BiomeRadiation.getRate(level, entity, biome)` et `exposurePoint`, appelants (`RadiationCapability`, `GeigerExposure`, `RadiationInfoCommand`). `/cn radiation info place` affiche pour chaque zone le débit après les murs, sans murs et le blocage (traduction mise à jour). Le Geiger garde sa condition sur le biome connu : biome non enregistré = rien lu, pas même la zone (contrairement à la dose). Test unitaire `FalloutBlockingTest` (7 tests, `./gradlew test`).
- [ ] **Biomes irradiés sans zone** (explosions d'avant les zones, `/fillbiome`) : ils n'ont pas de centre, donc pas de ligne pour le blocage. **Validé le 01/01/2027** : une commande qui les convertit en zones.
  - Détection, par défaut : les chunks enregistrés dans `PersistentIrradiatedZones` qu'aucune zone ne couvre (les explosions d'avant les zones les y ont déjà inscrits), regroupés en groupes de chunks voisins. Si cette liste est vide : recherche dans les biomes des chunks chargés, en prévenant le joueur. Une option lance directement la recherche dans les biomes chargés, sans passer par `PersistentIrradiatedZones`. Les chunks trouvés ainsi doivent être enregistrés, sinon la zone n'y agit pas.
  - Par groupe : centre au milieu de l'étendue (`(min + max) / 2` en X et en Z), Y à la hauteur du sol au centre, rayon = moitié de la plus grande étendue, force = celle d'une explosion de réacteur (`explosion_zone_strength`).
  - La commande affiche le centre et le rayon trouvés avant de créer la zone : une zone en partie restaurée n'est plus un cercle, et son centre peut être décalé.
  - En plus : une commande pour ajouter une zone à la main (par exemple `/cn radiation zone add <pos> <rayon> [force]`), utile aussi pour les tests. Elle ne remplace pas la détection.
  - **Validé le 02/01/2027** :
    - classe `RadiationZoneCommand`, sous `RadiationCommand` comme `info` et `gas` (permission 2, admins) : `/cn radiation zone add <pos> <rayon> [force]` et `/cn radiation zone detect [loaded]` ;
    - pas d'état gardé côté serveur : `detect` liste chaque groupe (centre, rayon, nombre de chunks) avec un lien cliquable **[créer]** qui pré-remplit `/cn radiation zone add x y z r` ; le joueur relit, corrige au besoin et valide ;
    - `zone add` enregistre les chunks **chargés** du cercle dont le biome est irradié (choix B) : couvre les deux sources de détection sans irradier un sol qui a l'air sain, et évite les coins du carré. Écartés : n'enregistrer aucun chunk (ne règle pas `/fillbiome`), enregistrer tous les chunks du cercle (recrée le débit sur un sol non converti) ;
    - recherche dans les biomes : **tous les chunks chargés du monde**, pas seulement autour du joueur. Biome lu au centre du chunk, à la hauteur du sol, une lecture par chunk ;
    - un chunk enregistré est **déjà couvert** quand son centre est dans le rayon d'une zone existante ; les autres sont regroupés par voisinage (4 directions), un groupe = une zone ;
    - Y du centre : le sol (heightmap) si le chunk du centre est chargé, sinon le Y du joueur : jamais de chunk chargé par la commande.
  - **Ouvert** (02/01/2027) :
    - **drapeau `force`** pour `zone add` : enregistrer tous les chunks du cercle (choix C), pour tester sur un sol normal. À garder, ou B seul ?
    - **biome irradié, par tag ou par id** : à confirmer. Proposé : un nouveau tag de biome `createnuclear:irradiated` (généré par la datagen, contient `createnuclear:irradiated_land` ; un tag peut lister des ids et d'autres tags, donc un admin ou un addon y ajoute les siens), utilisé par défaut ; et en argument optionnel de `detect`, un id ou un `#tag` comme `/locate biome` (`ResourceOrTagKeyArgument`). `zone add` utiliserait le tag par défaut. Il n'existe pas encore de tag de biome dans le mod ;
    - **accès aux chunks chargés** : `ChunkMap.visibleChunkMap` est privé en 1.21.1 et il n'y a pas de `getChunks()` public. Proposé : une ligne dans `accesstransformer.cfg` (`public net.minecraft.server.level.ChunkMap visibleChunkMap`), en ne gardant que les chunks entièrement chargés. Alternative sans access transformer : les chunks autour de chaque joueur connecté, mais elle oublie les chunks forcés et ceux du spawn.
- [x] **Force des zones et config** : décidé le 29/12/2026, choix A. `explosion_zone_strength` est enregistrée dans chaque zone à sa création et ne touche que les nouvelles explosions (P1 de l'étape 6 de la tâche 3, validé).

#### Tests à faire

- [ ] **Ancien monde déjà irradié** (explosion d'avant les zones) : le monde se charge sans erreur, et `biome` vaut 2,5 partout dans la zone irradiée. Vérifiable avec `/cn radiation info @s place` : « explosion zones in this dimension: 0 », aucune ligne de zone, biome à 25 → 2,5.
- [ ] **Blocage des retombées en jeu**, avec `/cn radiation info @s place` dans une zone d'explosion (zone de centre 277 -52 77, rayon 91, force 25) :
  - [x] à découvert : `walls 0.00`, débit après = sans murs (2,54 à 82 blocs, 2,70 à 71 blocs), et `place` égal au débit de la zone. Vu le 02/01/2027 ;
  - [x] derrière un bloc plein à 15 (valeur par défaut) côté centre : `walls 15.00`, 1,05 au lieu de 2,64, soit 2,64 × 10 / 25 comme prévu par le modèle proportionnel ; la dose suit (+0,26/s = 1,05 × `gain_speed`). Vu le 02/01/2027 ;
  - [x] derrière deux blocs à 15 : `walls 30.00`, débit 0, et `place 0.00` dans `rate` : la valeur du biome (2,50) ne prend pas le relais, la dose se maintient puis décroît. Vu le 02/01/2027 ;
  - [x] mur du côté opposé au centre : aucun effet (`walls 0.00`, 2,70 = débit sans murs, à 218 -60 116). Vu le 02/01/2027.
- [ ] **Geiger derrière les murs** : les clics baissent comme le débit du lieu.
- [ ] Quand ils seront faits : évolution des zones dans le temps (y compris après déchargement des chunks), nettoyage des zones restaurées, deuxième explosion sur un sol déjà irradié, plus de débit de zone sur un sol non converti (coins du carré, chunk réinscrit), réacteur en fonctionnement et proche de l'explosion.

### 6. Affichage et commandes — fait (sauf le retrait des alias et l'affichage du blocage des blocs)

#### Fait

- [x] Particules de debug : `RadiationGasManager.DEBUG_PARTICLES` (particules envoyées par `sendParticles` à chaque mise à jour, densité selon la concentration).
- [x] **`/cn radiationInfo <cibles>`**, avec la tâche 2 :
  - bug corrigé : `target.getData(...)` créait l'attachement `RADIATION` sur chaque entité ciblée (tableaux, cadres, porte-armures, objets au sol), qui était ensuite sauvegardé. `getExistingData` / `hasData` utilisés, « aucune donnée » affiché ;
  - affiche la dose accumulée et le palier, le délai avant la redescente, la radiation des items, le débit de contact, le débit et le plafond de la contagion reçue (valeurs en `%s`, `%d` n'étant pas supporté par les traductions).
- [x] **Commandes rangées sous `/cn radiation ...`** (26/12/2026) : `/cn radiation gas [pos]`, `/cn radiation gas profile <force>`, `/cn radiation info <cibles>`, regroupées dans `RadiationCommand`, admins seulement. `gas visible on|off` s'y est ajouté ensuite (étape 4).
  - **Anciens noms gardés en alias** (`/cn radiationGas`, `/cn radiationInfo`), à retirer plus tard. Le même arbre est construit une deuxième fois (`register(String literal)` dans `RadiationGasCommand` et `RadiationInfoCommand`), et non par un `redirect` de Brigadier : une redirection ne lance pas l'`executes` de la cible quand la commande s'arrête sur l'alias, donc `/cn radiationGas` sans argument ne ferait rien.
  - Les sections plus haut gardent les anciens noms : elles décrivent ce qui a été fait à l'époque.
  - Testé en jeu : nouvelles commandes (`gas`, `gas ~ ~ ~`, `gas profile 15`, `info @s`), anciens noms, autocomplétion de `/cn radiation` (`gas`, `info`).
- [x] **`/cn radiation info` complété** (26/12/2026), outil pour retrouver l'entité qui contamine un joueur (par exemple `@e[distance=..12]`) :
  - **toute entité** : position et dimension ;
  - **entité vivante**, même sans donnée : débit du gaz, débit du lieu (zone d'explosion ou biome, lu comme `tickRadiation`), résistance, protections (immunisé, adapté, invulnérable, sensible aux potions). Un mob irradié par le gaz ou le biome n'affiche donc plus seulement des zéros ;
  - **filtre** `/cn radiation info <cibles> irradiated` : seulement les cibles avec une dose > 0 (ce sont aussi celles qui émettent) ; « No irradiated entity among N targets » si aucune ne reste.
  - Bug trouvé à la vérification : `.executes(..., true)` placé hors du `then(literal("irradiated"))` remplaçait celui de l'argument, donc le filtre était toujours actif et `... irradiated` donnait « incomplete command ». Corrigé.
  - Testé en jeu (logs du 26/12/2026) :
    - `@e[distance=..12] irradiated` à côté d'un joueur en Radiation IV : seules les entités contaminées s'affichent (2 cochons, bibliothécaire, joueur), avec un plafond de contagion de 28,15 = 0,5 × la dose du joueur. La commande montre bien qui contamine qui. L'émission suit la redescente de la dose (force 8, portée 12 en IV ; 6 et 9 en III) ;
    - `@e[distance=..12]` sans filtre : mobs et joueur à dose 0 affichés avec débits et protections, tableaux et objets au sol avec la position et « No radiation data » seulement ; avec `irradiated`, aucune ne reste (« among 8 targets ») ;
    - `@e[type=minecraft:item]` avec et sans filtre, alias `/cn radiationInfo ... irradiated`.
- [x] **Options d'affichage de `/cn radiation info`** (26/12/2026, sous-étape 2a) : sans option, affichage minimal (nom, position, dose et palier) ; des mots après les cibles ajoutent des groupes de lignes, dans n'importe quel ordre et combinables :

  | Option | Contenu |
  |---|---|
  | `irradiated` | filtre : dose > 0 seulement |
  | `rate` | débits par source (gaz, lieu, items × `item_rate_factor`, contact s'il est encore actif, entités), délai avant la redescente |
  | `source` | contagion reçue (débit, plafond), contact (débit, ticks restants), émission |
  | `effect` | résistance, protections |
  | `place` | dernier biome |
  | `all` | tous les groupes, sans le filtre |

  - Lues dans un seul argument de texte (`greedyString`), avec autocomplétion du mot en cours (les mots déjà tapés ne sont plus proposés) : Brigadier ne sait pas enchaîner des littéraux optionnels dans n'importe quel ordre sans déclarer toutes les combinaisons. Mot inconnu : « Unknown option: … (valid: …) ».
  - Les groupes s'affichent toujours dans le même ordre (`rate`, `source`, `effect`, `place`), quel que soit l'ordre tapé. Les détails ne concernent que les êtres vivants ; `rate` et `effect` s'affichent même sans donnée de radiation.
  - Clé de langue `info.radiation` (radiation brute des items) retirée : la valeur est dans `rates`, déjà multipliée par `item_rate_factor`.
  - Testé en jeu : affichage minimal, chaque option seule, `all`, deux options dans le désordre, mot inconnu, autocomplétion.
- [x] **Débit total, tendance, porteur et origine du contact** (26/12/2026, sous-étape 2b) :
  - `rate` ajoute le débit total (avant résistance), la variation de la dose par seconde et la tendance : palier suivant et temps pour l'atteindre (montée), temps avant 0 (baisse), temps avant le début de la baisse puis avant 0 (rémanence), « At max dose » au plafond avec un débit ;
  - `source` ajoute le porteur qui fixe le plafond de contagion (nom et position, « none », « not loaded » s'il est dans une autre dimension ou un chunk déchargé) et l'origine du dernier contact le plus fort (`uranium_fluid`, `campfire`, `fan`, `pipe_leak`, « - » si inconnue) ;
  - la commande ne recalcule rien : `tickRadiation` garde le débit total et la variation de la dose, `applyEntityContagion` l'UUID du porteur (mêmes fenêtres que le plafond), `applyContactRate` l'origine. Champs de debug, jamais sauvegardés ni synchronisés ; l'origine vaut « - » pendant au plus 10 ticks après une relance du monde. Un paquet de dose (potion, yellowcake) arrive hors du tick : il n'entre pas dans la variation par seconde.
  - Testé en jeu (logs du 26/12/2026) :
    - porteur : deux villageois contaminés affichent « Carrier: Dev at … », plafonds 37,50 = 0,5 × 75 et 29,64 (dose du joueur déjà en baisse) ; les autres « none » ou « No radiation data » ;
    - origine : `uranium_fluid` (débit 10) dans le fluide, `campfire` (débit 4) sur le feu de camp ;
    - tendance : montée sur le feu de camp (+1,00/s = 4 × 0,25, « Radiation 3 in 10.97 s »), rémanence (« Holding: decay in 9.40 s, 0 in 43.90 s », compte à rebours jusqu'à 0,20 s), baisse (« Decaying: 0 in 34.15 s » à −0,50/s), montée en zone d'explosion (+2,26/s = 9,04 × 0,25) ;
    - « At max dose » : logique vue à 75 avec un débit de 11,25 (ligne `trend.max` choisie), mais avant le `runData` (clé brute). Texte traduit revu le 28/12/2026 (voir les tests de la tâche 6).
- [x] **Effet appliqué et détail du lieu** (27/12/2026, sous-étape 2c) :
  - `effect` ajoute l'effet réellement appliqué (niveau, durée restante) et les dégâts par coup toutes les 5 ticks : demandés (`2^niveau`) et après résistance, avec la valeur d'armure. L'armure et les frames d'invulnérabilité s'appliquent ensuite dans `hurt` et ne sont pas comptées (constats ouverts de la tâche 3). Sans effet, la raison : `no dose`, `adapted` (mutant), `full resistance`, `not applied yet` ;
  - `place` ajoute le chunk (enregistré comme irradié ou non) et le nombre de zones de la dimension, chaque zone qui agit ici (centre, rayon, force, distance horizontale, débit ici, âge), le biome (valeur brute et débit, utilisé seulement hors zone), puis le dernier biome s'il y a des données. Le débit combiné (`max` / `sum`) reste celui de `rate` ;
  - `place` s'affiche aussi sans donnée de radiation (seul `source` en a besoin). Ajouts dans les zones : `IrradiatedZone.distanceTo` (réutilisée par `rateAt`), `PersistentIrradiatedZones.zonesAt` et `zoneCount`.
  - Testé en jeu (logs du 27/12/2026) :
    - `effect` : `no dose` ; Radiation 1 (1 demandé, 1 après) ; résistance 0,5 et armure 5 (Radiation 2 : 2 → 1, Radiation 3 : 4 → 2) ; résistance 0,25 (Radiation 4 : 8 → 6) ; `full resistance` à résistance 1 avec une dose de 18 ; `adapted` sur un loup irradié. Le niveau change bien aux seuils (Radiation 2 à 25,00, Radiation 3 à 26,18) ;
    - `place` : deux zones qui se recouvrent, chacune avec sa distance et son débit (9,28 et 2,57), âges cohérents ; biome Wasteland (25 → 2,5) ; biome normal (Plains, chunk non irradié, aucune zone, 0) ; mob sans donnée : lignes de `place` sans « Last Biome ».
- [x] **Mode invisible, première version : une particule par case** (27/12/2026, sous-étape 3a) :
  - nouvelle classe `GasParticles`, appelée à chaque tick par `RadiationGasManager.onLevelTick` (le gaz reste mis à jour toutes les 20 ticks). Chaque case tire sa chance par tick (celle par seconde de l'ancien bloc, divisée par 20), et chaque particule part dans un paquet séparé vers chaque joueur à moins de 32 blocs. Interrupteur de dev `GasParticles.ENABLED` ; les anciennes particules de debug de `RadiationGasManager` sont retirées ;
  - télémétrie (`GasTelemetry.onParticles`) : `particle_packets` et `particle_bytes` (estimation de 64 octets par paquet, compteurs cumulatifs sur la session), `particle_packets_ticks` (paquets par tick).
  - Mesuré (session `2026-12-27_16-31-14`, 1 joueur) :

    | Situation | Cases | Paquets/s | Débit estimé | Paquets par tick (p50 / p95 / max) |
    |---|---|---|---|---|
    | 1 source de force 15, stable | 7 572 | ~550 à 600 | ~37 Ko/s | 28-30 / 39 / 48 |
    | Joueur à plus de 32 blocs | 7 572 | 0 | 0 | 0 |
    | 5 sources stables | 11 060 | ~960 | ~62 Ko/s | 48 / 60 / 68 |
    | 6 sources | 11 134 | ~815 | ~52 Ko/s | 48 / 59 / 64 |

  - Le trafic suit le nombre de cases (environ 0,08 particule par case et par seconde), pas le nombre de sources. Le mspt passe d'environ 4,2 ms près du nuage à 2,8-3,4 ms loin, mais d'autres calculs changent en même temps : le coût serveur des particules ne peut pas en être isolé.
  - Conclusion : trop lourd pour un usage normal (plusieurs dizaines de Ko/s en continu par joueur proche, multipliés par le nombre de joueurs et par la taille du nuage, jusqu'à une force de 64 pour un réacteur).
- [x] **Mode invisible, particules regroupées** (27/12/2026, sous-étape 3b) :
  - `GasParticles` regroupe les cases en cubes de `2^GROUP_SHIFT` blocs (réglage de dev). Chaque groupe envoie **un paquet par seconde** avec toutes ses particules (`count`) ; son tick dans la seconde vient d'un hachage de sa position, pour répartir les groupes sur les 20 ticks. Nombre de particules = somme des chances par seconde des cases (partie fractionnaire tirée au hasard) : même densité moyenne qu'en 3a. Départ au barycentre des cases pondéré par leurs chances, écart gaussien d'un quart de la taille du groupe (`SPREAD`).
  - Télémétrie inchangée : un paquet avec `count` > 1 a la même taille estimée (64 octets).
  - Mesuré (sessions `2026-12-27_17-09-52` avec `GROUP_SHIFT = 2` et `2026-12-27_17-11-30` avec `GROUP_SHIFT = 3`, 1 joueur) :

    | Situation | 3a | Groupes 4×4×4 (`2`) | Groupes 8×8×8 (`3`) |
    |---|---|---|---|
    | 1 source de force 15, 7 572 cases | ~590 paquets/s, ~37 Ko/s | ~160 paquets/s, ~10 Ko/s (÷3,7) | ~26 paquets/s, ~1,7 Ko/s (÷22) |
    | Paquets par tick (p50 / p95 / max) | 28-30 / 39 / 48 | 8-11 / 11-15 / 13-18 | 1 / 4 / 5 |
    | Nuage d'environ 11 000 cases | ~960 paquets/s, ~62 Ko/s | non mesuré (estimé ~250/s, ~16 Ko/s) | ~50 paquets/s, ~3,2 Ko/s (÷19) |
    | Joueur à plus de 32 blocs | 0 | 0 | non mesuré |

  - **`GROUP_SHIFT = 3` gardé** : trafic faible (moins de 4 Ko/s par joueur proche, même pour un gros nuage), la génération côté client n'est plus nécessaire pour l'instant. Rendu pas encore jugé (voir les tests).
  - Vu en passant : pendant la pose des sources (session 17:11), la mise à jour du gaz prend 14 à 18 ms (p50/p95), à cause du recalcul des nuages après chaque pose. Sans lien avec les particules.
- [x] **Mode visible : `/cn radiation gas visible on|off` et faux blocs** (28/12/2026, étape 4) :
  - nouvelle classe `GasFakeBlocks`. Pour chaque joueur en mode visible, elle garde les faux blocs envoyés (rangés par chunk). Après chaque mise à jour du gaz (20 ticks), elle calcule ceux que le joueur devrait voir (cases de niveau 1 ou plus, à moins de 48 blocs, `RANGE`, là où le vrai bloc est de l'**air** : un vrai bloc n'est jamais caché), puis n'envoie que la différence (`ClientboundBlockUpdatePacket` : faux bloc pour une case nouvelle ou un niveau changé, vrai état pour une case plus voulue). Le monde du serveur n'est jamais modifié ;
  - chunk renvoyé ou oublié par le client (`ChunkWatchEvent.Sent` / `UnWatch`) : oublié aussi, ses faux blocs repartent à la mise à jour suivante. Changement de dimension : liste vidée, le mode reste actif ;
  - `off` : vrai état renvoyé pour chaque faux bloc. Déconnexion et arrêt du serveur : mode désactivé, **rien à renvoyer** (le client jette son monde ; la liste statique est vidée pour ne pas survivre au monde suivant en solo). Mode non sauvegardé ;
  - un joueur en mode visible ne reçoit plus les particules du serveur (`GasParticles`) : les faux blocs ont les leurs (`RadiationGasBlock.animateTick`). Messages traduits : `command.radiation.visible.on|off` et `command.radiation.visible.already.on|off` (`on` reçoit la portée) ;
  - testé (28/12/2026) :
    - serveur dédié avec deux clients : le joueur qui a lancé `visible on` voit les faux blocs, l'autre ne voit que les particules ;
    - reconnexion après `on` (gaz de nouveau invisible), `off`, sortie au-delà de 48 blocs puis retour, aller-retour hors de la distance de vue : les faux blocs disparaissent et reviennent comme prévu ;
    - messages traduits : « Gas visible for you (fake blocks within 48 blocks, …) », puis « Gas already visible for you » sur un deuxième `on` ;
    - télémétrie (session `2026-12-28_14-05-03`, joueur seul, 9 sources, 18 928 cases) : environ 240 paquets de particules dans les 4 s avant `on` (~55/s, cohérent avec la 3b), puis **0 paquet** pendant les 47 s en mode visible ;
    - session `2026-12-28_14-09-19` (mode visible pendant toute la session, 0 paquet de particules) : blocs posés dans le gaz (invalidations `invalidated_block` sur les nuages voisins), puis 8 sources retirées une à une (`source removed`, cases 18 794 → 7 572) : les faux blocs disparaissent avec le gaz. Textes traduits « Gas invisible for you again » et « Gas already invisible for you ».
  - Vu en passant (tâche 4, pas de correction) : chaque bloc posé dans une zone où 8 nuages se recouvrent les fait tous chercher à nouveau (environ 5 ms chacun), soit une mise à jour du gaz de 38 ms (p50) à 51 ms (max) pendant la construction, contre environ 2,7 ms au repos. Une fois par seconde seulement, mais c'est un pic de tick visible (mspt moyen 6,9 ms sur la fenêtre).
  - Ensuite (28/12/2026), `visible` déplacé sous `gas`, parce que c'est le gaz qui devient visible, pas la radiation : `/cn radiation gas visible on|off` (`setVisible` dans `RadiationGasCommand`), donc aussi `/cn radiationGas visible on|off` par l'alias. Clés de langue inchangées (`command.radiation.visible.*`). Testé en jeu : la commande fonctionne à son nouvel emplacement.
- [x] **Nettoyage du prototype retiré** (28/12/2026, étape 5) : `randomTick` de `RadiationGasBlock` et `.randomTicks()` de `CNBlocks.RADIATION_GAS` supprimés. Le bloc ne sert plus qu'au rendu des faux blocs, qui n'existent que côté client. Un vrai bloc de gaz laissé par le prototype dans un ancien monde de test n'est plus effacé : à retirer à la main (`/fill … air replace createnuclear:radiation_gas`) ; `RadiationCloud.blockingOf` le laisse toujours passer comme de l'air.
- [x] **Taille des groupes en config client** (28/12/2026, étape 6) :
  - le réglage de dev `GROUP_SHIFT` devient la config client `gas_particle_group` (`CNCClient`) : 2 = 4×4×4, 3 = 8×8×8 (défaut), 4 = 16×16×16. Le regroupement reste fait par le serveur : `GasParticlesClient` envoie la valeur (`GasParticleGroupPacket`, premier paquet de `CNPackets`) dès la phase de jeu, puis à chaque changement (comparaison à chaque tick client, donc sans reconnexion), et seulement à un serveur qui a le canal (`hasChannel`) ;
  - `GasParticles` garde le choix de chaque joueur (borné entre 2 et 4 par le serveur, même si un client modifié envoie autre chose ; 3 tant que rien n'est reçu), oublié à la déconnexion et à l'arrêt du serveur. À chaque tick, les groupes sont calculés une fois par taille utilisée par les joueurs présents (hors mode visible), donc en général une ou deux fois ;
  - testé (session `2026-12-28_15-58-08`, serveur dédié, 2 clients, 1 source de force 15, 5 989 cases) : `Dev` à 2 et `Dev2` à 4, réglés avant le lancement. Environ 142-144 paquets/s, cohérent avec ~125/s attendus pour 4×4×4 (160/s pour 7 572 cases en 3b) et quelques-uns pour 16×16×16. 78/s sur la fenêtre 400-600, `Dev` étant passé en spectateur et parti (sans doute au-delà de 32 blocs une partie du temps). Aucune erreur dans les logs du serveur et des clients. La télémétrie ne sépare pas les paquets par joueur ni par taille.

#### Reste à faire

- [ ] Si aucune taille ne rend bien (voir les tests) : taille de groupe quelconque (par exemple 6, impossible avec le décalage binaire actuel), ou synchroniser les concentrations proches du joueur et générer les particules côté client.
- [ ] Retirer les alias `/cn radiationGas` et `/cn radiationInfo` (dans `CNCommands`) quand plus personne ne les utilise.
- [ ] **Afficher la valeur de blocage des blocs** (ajouté le 29/12/2026, forme à voir pendant le dev) : tooltip sur l'item du bloc, ou page d'information JEI. À savoir : la data map `radiation_blocking` est aujourd'hui **serveur seulement** (pas synchronisée aux clients) ; un tooltip ou JEI côté client demande de la synchroniser (`DataMapType.builder(...).synced(...)`), ou d'envoyer les valeurs autrement. À faire après les valeurs générées de la tâche 4 (choix C), pour afficher les vraies valeurs.

#### Tests à faire

- [x] `/cn radiation info @s rate` en restant dans une source jusqu'à `max_dose` (75) : texte traduit « At max dose » affiché (28/12/2026, gaz 14,79, dose bloquée à 75,00, +0,00/s, Radiation 4).
- [x] Mesurer avec la télémétrie le trafic réseau des particules du mode invisible, première version (27/12/2026, voir la sous-étape 3a).
- [x] Mesurer le trafic après le regroupement (27/12/2026, voir la sous-étape 3b).
- [x] Rendu du nuage : plus à juger pour l'équipe, chaque joueur choisit sa taille de groupe (`gas_particle_group`) selon son goût et sa connexion. Défaut gardé à 3 (8×8×8) (28/12/2026).
- [x] Config client : deux clients réglés différemment (2 et 4) sur un serveur dédié, trafic cohérent (28/12/2026, voir l'étape 6).
- [x] Config client : `gas_particle_group` changé dans le fichier pendant que le client tourne, connecté au serveur dédié : le nuage change sans relancer le client ni se reconnecter (28/12/2026).
- [x] Mode visible : les faux blocs n'apparaissent que pour le joueur qui a lancé la commande (28/12/2026, serveur dédié, deux clients).
- [x] Mode visible : reconnexion, `off`, au-delà de 48 blocs puis retour, aller-retour hors de la distance de vue, pas de particules du serveur (télémétrie), `on` deux fois (28/12/2026, voir l'étape 4).
- [x] Mode visible : bloc posé dans le gaz, sources retirées, textes traduits de `off` et de « already invisible » (28/12/2026, voir l'étape 4).

### 7. Son du compteur Geiger — fait

Fait sur la branche `wipcompteurgeiger` (PR #76), fusionnée dans `wip`, puis emplacement Curios (commit `19aa692`, 19/12/2026).

#### Fait

- [x] **Un seul son** : un clic court en mono (`geiger/click`, 3 variantes de 45 ms extraites de l'ancien `geiger/high`). Les anciens sons `GEIGER_LOW`, `GEIGER_MEDIUM` et `GEIGER_HIGH` (boucles de 80 s) sont retirés.
- [x] Le joueur entend un crépitement qui dépend de son exposition. L'exposition prend déjà en compte à la fois la distance à la source et sa force : pas besoin de calcul séparé.
  - Paliers `low` / `medium` / `high` selon le pourcentage d'exposition : ils fixent la plage de fréquence (1 → 4, 4 → 12, 12 → 25 clics/s).
  - Fréquence qui augmente en continu à l'intérieur d'un palier ; chaque clic est tiré au hasard (loi de Poisson), comme un vrai compteur.
  - Silence quand l'exposition est nulle (ou sous `geiger_threshold_low`).
- [x] Sources prises en compte (`GeigerExposure`) : le gaz, les biomes irradiés et les zones après explosion (via `BiomeRadiation.getRate`, tâche 5). Les items irradiés de l'inventaire ne font **pas** crépiter le Geiger par défaut ; l'option `geiger_counts_items` permet de l'activer. Ça ne concerne que le son : les items continuent de donner l'effet Irradié comme aujourd'hui.
  - Lecture avant résistance : le compteur mesure l'environnement, il crépite aussi en combinaison anti-radiation.
- [x] Jouer le son **côté client** (`GeigerClientHandler`), à partir de l'exposition synchronisée avec le joueur (champ `geigerExposure` de l'attachment `RADIATION`, synchronisé seulement quand il change de plus de 0,5 % ou passe à 0), plutôt qu'un paquet son envoyé par le serveur à chaque crépitement. L'attachment est aussi envoyé aux joueurs qui voient le porteur : chaque client joue donc les clics des joueurs proches (16 blocs) qui tiennent un détecteur, à leur position et atténués avec la distance.
- [x] Config serveur (`CRadiation`) :
  - `geiger_enabled` : active ou désactive le son ;
  - `geiger_requires_item` : si activé, le son n'est joué que si le joueur a un objet détecteur en main principale, en main secondaire ou dans un emplacement Curios (sinon la lecture vaut 0, rien n'est synchronisé) ;
  - `geiger_threshold_low` / `medium` / `high` : seuils d'exposition des paliers (0, 15, 40 %, alignés à peu près sur Radiation II et III).
- [x] **Objet détecteur facile à configurer** : tag d'items `createnuclear:geiger_detectors`, qui contient le Compteur Geiger. Un datapack ou KubeJS peut y mettre n'importe quel item.
  - `geiger_requires_item` est **activé par défaut**, maintenant que l'objet existe.
- [x] Config client : `geiger_volume` (0 à 1), en plus du curseur de volume Joueurs.
- [x] **Adapté à la tâche 2** : la lecture vaut `débit / débit maximal de référence` (15), plafonnée à 100 % : gaz + biome × `biome_rate_factor` (+ items × `item_rate_factor` si `geiger_counts_items`). `Irradiated Land` se lit ~17 % (palier moyen).
- [x] **Emplacement Curios** (19/12/2026, commit `19aa692`) : le compteur marche aussi porté dans un emplacement Curios. Curios reste optionnel.
  - `CuriosCompat.isEquipped` cherche un item du tag dans les curios portés ; `GeigerExposure.holdsDetector` ne l'appelle que si Curios est chargé, pour la lecture côté serveur comme pour les clics côté client.
  - `CNCuriosProvider` (datagen) : emplacement `geiger_counter` pour les joueurs (taille 1, juste après la ceinture), limité aux items tagués, avec son icône d'emplacement vide.
  - Le tag `geiger_detectors` est ajouté aux tags Curios `belt` et `geiger_counter` : le compteur rentre aussi dans un emplacement ceinture ajouté par un autre mod.
  - Build : Curios API 9.5.1 à la compilation, mod complet au lancement quand `enable_curios=true` (par défaut). La datagen marche avec ou sans Curios depuis le 29/12/2026 (voir « Reste à faire »). Dépendance optionnelle `curios [9,)` dans `neoforge.mods.toml`.
- [x] Testé : zones après explosion lues par le compteur (voir les tests de la tâche 5).
- [x] Testé à l'ajout de Curios (19/12/2026) :
  - **Curios installé** : le compteur porté dans l'emplacement `geiger_counter` fait crépiter, sans rien en main ; il rentre aussi dans un emplacement ceinture quand un autre mod en ajoute un ; en multijoueur, les joueurs proches (moins de 16 blocs) entendent le compteur porté en Curios, même sans détecteur eux-mêmes ;
  - **sans Curios** (`enable_curios=false`) : le jeu se lance sans erreur et le compteur marche en main principale et secondaire.

#### Reste à faire

- [ ] Recette du Compteur Geiger.
- [ ] Les entités irradiées (sources depuis la tâche 2) font crépiter le Geiger : **décidé le 29/12/2026**, à coder (leur débit à ajouter à la lecture de `GeigerExposure`).
- [x] Facultatif : datagen qui ne plante plus avec `enable_curios=false` (29/12/2026). Fait autrement que prévu : plutôt que de n'enregistrer `CNCuriosProvider` que si Curios est chargé (une datagen lancée sans Curios aurait supprimé les fichiers déjà générés, et le jar serait parti sans l'emplacement), la datagen n'utilise plus aucune classe de Curios.
  - `CNCuriosProvider` est un `DataProvider` simple qui écrit le JSON lui-même (`curios/slots/geiger_counter.json`, `curios/entities/player.json`), au lieu d'hériter de `CuriosDataProvider`.
  - `CreateNuclearRegistrateTags` construit les tags `curios:belt` et `curios:geiger_counter` avec `TagKey.create`, au lieu de `CuriosTags`.
  - Testé : `runData` avec `enable_curios=true` puis `false`, fichiers identiques (mêmes hash dans `.cache`, « written: 0, removed stale: 0 » sans Curios, aucune erreur).

#### Tests à faire

- [ ] Revoir les seuils par défaut des paliers (0, 15, 40 %) en jeu avec la nouvelle courbe (force 15 : 99 % à 1 bloc, 73 % à 5 blocs, 24 % à 8 blocs, 10 % en bordure).
- [x] Test unitaire de `GeigerClientHandler.clicksPerSecond` : bornes des paliers, continuité d'un palier à l'autre, seuils mal ordonnés (`medium < low`). Fait le 29/12/2026 : `GeigerClientHandlerTest` (JUnit 5, `./gradlew test`), 6 tests qui passent. Le calcul est séparé dans une surcharge `clicksPerSecond(exposure, low, medium, high)`, sans config. Seuils mal ordonnés (6 cas) : le débit peut sauter, mais il reste dans 0..25 et ne baisse jamais quand la lecture monte.
  - Build : JUnit ajouté dans `build.gradle` (dépôt Maven Central limité à JUnit, `addModdingDependenciesTo(sourceSets.test)` pour les classes de Minecraft, sans lancer le jeu). Premier test unitaire du projet.

### 8. API publique pour les autres mods et addons — en dernier

But : qu'un autre mod puisse **lire, produire et réagir** à la radiation sans mixin ni accès à `content/`. Tout ce qui est public vit dans `api/radiation/`, avec une javadoc complète.

#### Fait

Existait déjà : `IRadiationSource` et `RadiationRegistry` (items, tags d'items, biomes) ; le registre `RadiationEmitters` (tâche 5) ; l'attribut `IRRADIATED_RESISTANCE`, le tag `createnuclear:irradiated_immune` et `entity_blacklist`.

- [x] Origines de contagion ouvertes aux autres mods (01/01/2027), selon le choix retenu dans « Produire de la radiation » ci-dessous :
  - `api/radiation/IContagionOrigin` : `ResourceLocation id()`, `of(id)` qui renvoie le record imbriqué `IContagionOrigin.Simple`, javadoc « comparer avec `id()`, jamais avec `==` » ;
  - `ContagionOrigin` implémente l'interface, `id()` renvoie `createnuclear:<nom>` ; les appelants (fluide, feu de camp, ventilateur, fuite de tuyau, gametests) ne changent pas ;
  - `ContagionTelemetry` : `Map<ResourceLocation, …>` remplie au premier usage à la place des tableaux par `ordinal()` ;
  - `RadiationCapability` : `contactOrigin`, `getContactOrigin()` et `applyContactRate` prennent `IContagionOrigin` ;
  - `/cn radiation info source` affiche l'id complet de la dernière origine (`createnuclear:campfire`) ;
  - test unitaire `ContagionTelemetryTest` (5 tests, `./gradlew test`) : clés des origines, clés inchangées pour les origines de Create Nuclear, caractères remplacés, collision acceptée.

**Validé** (01/01/2027)

- Le record renvoyé par `IContagionOrigin.of(id)` est imbriqué dans l'interface : `IContagionOrigin.Simple`.
- Clé d'une origine dans les métriques (`applied_<clé>`, `started_<clé>`) et dans les attributs `origin` / `last_origin` : le chemin seul pour Create Nuclear (`campfire`, inchangé par rapport aux sessions déjà enregistrées), `<mod>_<chemin>` pour un autre mod. Les caractères autres que `a-z`, `0-9` et `_` (`/`, `.`, `-`) deviennent `_`. Limite acceptée : deux ids peuvent donner la même clé (`a:b_c` et `a_b:c`), leurs applications sont alors comptées ensemble.
- `applyContactRate` reste dans `content/` : seul le type de son paramètre change. Son équivalent public viendra avec la façade « Produire ».

#### Reste à faire

- [ ] **Découpage de `RadiationCapability`** (validé le 01/01/2027), au début de la conception des façades, dans un commit à part, sans changer le comportement. Le fichier (~650 lignes) mêle l'état et les codecs, les sources (`applyContactRate`, `applyEntityContagion`, `addDosePacket`, `onEffectApplicable`), le tick, la radiation des items, l'immunité et la résistance, le niveau et l'effet. Les façades Lecture, Produire et Protection recoupent ces blocs : c'est l'API qui décide où couper. Découpage en TDD, sauf là où un test n'apporte rien. Coût : 53 appels dans 14 fichiers (dont 26 dans `RadiationAccumulationGameTest`).
- [ ] **Lecture** : façade (par exemple `RadiationApi`) pour la concentration et le débit de gaz à une position, la dose accumulée et le débit d'une entité avec leur détail, son niveau de Radiation, `canBeIrradiated`.
- [ ] **Produire de la radiation** :
  - apporter une dose (paquet ou débit) avec une origine propre au mod appelant : `applyContagion` est dans `content/` et l'enum `ContagionOrigin` est fermé. Choix retenu pour l'origine :
    - interface `IContagionOrigin` dans `api/radiation/`, avec une seule méthode `ResourceLocation id()` (par exemple `createnuclear:campfire`) ;
    - l'enum `ContagionOrigin` reste et implémente l'interface : les appelants ne changent pas, seul le type du paramètre change ;
    - un addon peut faire son propre enum qui implémente l'interface, ou utiliser `IContagionOrigin.of(id)`, qui renvoie un `record` fourni par l'API ;
    - comparer les origines avec `id()`, jamais avec `==` (un enum et un `record` qui ont le même id ne sont pas égaux) : à écrire dans la javadoc. Seul le code interne peut tester `origin == ContagionOrigin.ENTITY`, la seule origine qui a une logique à part (porteur, `chained`, génération) ;
    - télémétrie : `ContagionTelemetry` indexe ses compteurs par `ordinal()` et parcourt `ContagionOrigin.values()`, ce qui ne marche plus avec des origines venant d'autres mods. Passer à une `Map<ResourceLocation, …>` remplie au premier usage, avec des clés de métriques construites depuis l'id (`applied_campfire`, `applied_<mod>_<origine>` pour un addon) ;
    - écartés : un `ResourceLocation` nu (on pourrait passer n'importe quel identifiant par erreur), un `record` seul (un addon ne pourrait pas faire son propre enum), un registre NeoForge (trop lourd pour une simple étiquette ; si un jour l'origine est sauvegardée avec l'entité, sauvegarder son `id()` suffit) ;
  - déclarer une entité comme source (force et portée) ;
  - fournisseurs de débit par tick (`RadiationDoseProvider`) : zones, équipements, effets d'un addon ;
  - sources de gaz : registre `RadiationEmitters` (tâche 5) pour les blocs, méthode pour une source libre (sans bloc).
- [ ] **Protection** : fournisseurs de résistance (Curios, effets, armures d'autres mods) en plus de l'attribut, et immunité par tag ou par prédicat.
- [ ] **Événements NeoForge** sur le bus du jeu, pour réagir sans mixin : changement de niveau de Radiation ; dose reçue d'une source (y compris une entité), annulable, montant modifiable ; dégâts de radiation (montant modifiable) et mort par radiation.
- [ ] **Côté client** : exposition et niveau synchronisés lisibles par un HUD ou un compteur d'un autre mod (lien avec le Geiger, tâche 7).
- [ ] **Items radioactifs** :
  - radiation calculée à partir des data components d'un item (registre de fournisseurs par `ItemStack`, pas seulement par item ou tag). Une première version existe sur la branche `feat/radiation-stack-providers` (`IRadiationStackProvider`, `RadiationRegistry.registerStackProvider`), pas encore dans `wip` : à reprendre dans cette API ;
  - base publique pour créer un item radioactif simple (aujourd'hui `RadiationItem` est dans `content/`) ;
  - préciser quels emplacements comptent (inventaire, armure portée, main secondaire, Curios…).
- [ ] **Identifiants stables** : documenter comme faisant partie de l'API, et ne plus les renommer, l'attribut `createnuclear:generic.irradiated_resistance`, l'effet Radiation, le tag `createnuclear:irradiated_immune`, les tags et fluides utiles aux addons (uranium liquide…). Ils sont utilisés directement dans les datapacks.
- [ ] **Contrat de l'API** :
  - seul le paquet `api/` est public ; tout ce qui est dans `content/` peut changer sans prévenir ;
  - interfaces plutôt que classes concrètes, pour pouvoir changer l'implémentation sans casser les addons ;
  - versionnement : un changement incompatible de `api/` = nouvelle version majeure ; marquer les parties encore expérimentales (`@ApiStatus.Experimental`) ;
  - côté serveur ou client précisé pour chaque méthode, et comportement si le système est coupé (`enabled_item_radiation`).
- [ ] **Distribution** : artefact Maven publié (déjà prévu par `feat/radiation-stack-providers`), utilisable en `compileOnly` par un addon qui veut une dépendance optionnelle ; page de documentation avec des exemples (item radioactif, machine qui émet, protection, réaction à un événement).
- [ ] **Stabilité** : à faire une fois les tâches 2, 3 et 5 stabilisées, pour ne pas publier une API qui change aussitôt. Ajouter un exemple d'utilisation dans la documentation.

#### Tests à faire

- [ ] **Validation par un addon réel** : il doit pouvoir tout faire sans importer `content/`. Cas de test : `CreateNuclearReforged`, qui utilise aujourd'hui `RadiationCapability.applyContagion` / `canBeIrradiated` et `RadiationItem` directement.
- [ ] Origines d'un addon (`IContagionOrigin.of(id)` et enum propre) : comptées à part dans la télémétrie (`applied_<mod>_<origine>`).
  - [x] Noms des clés vérifiés par `ContagionTelemetryTest` (01/01/2027).
  - [ ] Comptage en jeu : pas encore d'addon réel pour le vérifier.
- [ ] Session de télémétrie après le passage aux ids : `applied_campfire`, `started_campfire` et `origin=campfire` sortent comme avant.

## Évolution envisagée : niveau de radiation par chunk

Hors section 1.1 : à traiter comme une étape séparée de la feuille de route. Inspiré du système d'aura de Nature's Aura (niveau par chunk qui se diffuse et déclenche des effets selon des seuils). La zone de la piste B (tâche 5) resterait l'état de départ après une explosion ; le niveau par chunk prendrait ensuite le relais pour son évolution.

### Principe

- Chaque chunk a un niveau de radiation de 0 à 100 %, sauvegardé avec le chunk (data attachment NeoForge sur le chunk).
- Une explosion ne fait plus passer tout son rayon de 0 à 100 % : niveau élevé au centre, qui baisse vers les bords.
- Avec le temps, le niveau se **diffuse** vers les chunks voisins et **décroît** lentement.
- Les sources (réacteur qui fuit, gaz) font monter le niveau des chunks autour d'elles : le gaz est la radiation immédiate, le niveau du chunk sa trace durable.
- Restauration : supprimer le chunk de la zone remet son niveau à zéro. Il ne remonte qu'avec une explosion ou une source.

### Effets par seuils (valeurs dans la config)

- Au-dessus d'un premier seuil : les végétaux se transforment petit à petit en version irradiée. **En attente** : modèles et textures faits par d'autres membres de l'équipe.
- Au-dessus d'un deuxième seuil : le biome passe en `Irradiated Land`, par cellule de biome (4 × 4 × 4 blocs) avec une probabilité qui dépend du niveau, pour un bord irrégulier.
- Au-dessus d'un troisième seuil (~80 %) : effets spéciaux (particules, mobs irradiés…), à définir.

### Dose

- Le niveau du chunk s'ajoute aux autres sources (mode `max` / `sum`) et alimente la dose accumulée.
- Lissé entre les chunks voisins pour éviter une marche brutale tous les 16 blocs.
- Ne pas compter en double avec la valeur du biome `Irradiated Land` dans `RadiationRegistry`.

### Difficultés

- **Chunks déchargés** : au chargement, rattraper le temps écoulé (décroissance, diffusion) à partir de l'heure de jeu sauvegardée.
- **Diffusion vers un voisin non chargé** : l'ignorer, ou la reporter jusqu'à son chargement.
- **Coût** : mise à jour par tick aléatoire ou par intervalle, à mesurer avec la télémétrie.
