# Sources et exposition aux radiations

Section 1.1 de la feuille de route. Branche : `wip`.

## Objectif

- Un nouveau bloc Radiation Source émet des radiations autour de lui.
- Chaque bloc de la zone reçoit une dose qui dépend de sa distance à la source : plus on est proche, plus la dose est élevée. La décroissance n'est **pas linéaire** : elle monte très vite près de la source.
- L'effet Irradié **monte avec le temps passé près d'une source** : plus la source est forte et proche, plus le niveau monte vite.
- Une entité irradiée **devient elle-même une source**, comme un bloc. Sa force est proportionnelle à son niveau de Radiation et baisse avec la distance. Elle ne transmet plus instantanément une dose fixe à ses voisins.

## État d'avancement

| Tâche | État | Prochaine étape |
|---|---|---|
| 1. Dose selon la distance (gaz) | **Fait** | Courbe remplacée à la tâche 2 |
| 2. Effet Irradié : accumulation et contagion | **Parties 1, 2 et 3 faites** : courbe sigmoïde, débits, dose accumulée, rémanence, paquets de dose, nouvelle résistance, entités sources avec plafond de contagion, mutants adaptés | Tester l'équilibrage en jeu ; murs avec la tâche 4 |
| 3. Équilibrage | **Télémétrie étapes 1 à 4 faites et adaptées à la tâche 2** (dose accumulée, débits, plafond de contagion), 2 bugs corrigés | Étape 5 (conséquences), réglages et config |
| 4. Blocage par les blocs | Modèle décidé (soustractif, zone recalculée, valeur de base), pas commencé. **Confiée à un autre dev** | Trancher le « meilleur chemin » ; data map et valeurs de départ ; nécessaire aux murs des entités sources |
| 5. Émetteurs (registre, réacteur, zones d'explosion) | Pas commencé | Après la tâche 2 |
| 6. Affichage et commandes | Particules de debug provisoires seulement | — |
| 7. Geiger | **Fait** (PR #76) : clic Poisson côté client, paliers en config, entendu par les joueurs proches | Lecture adaptée au débit (tâche 2) ; revoir les seuils en jeu, recette |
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
| `gas/RadiationSourceBlock` | Bloc de debug, force 1–15 au clic droit. S'enregistre lui-même auprès du gestionnaire (`onPlace`, `onRemove`, scheduled tick toutes les 20 ticks) |
| `gas/RadiationCloud` | BFS dans l'air depuis la source, portée = force × `rangePerStrength`, expansion d'1 bloc par mise à jour. Distance effective = vol d'oiseau + détour par les murs (nuage sphérique). Concentration = `force × edgeFade / (1 + falloff × d)`. Tout bloc non air bloque à 100 % |
| `gas/RadiationGasManager` | Un par dimension, `SavedData` (sources : position, force, `reach`). Carte `position → concentration` en mémoire, recalculée toutes les 20 ticks, combinaison `max` / `sum`. Particules de debug |
| `gas/RadiationGasExposure` | Concentration → exposition (courbe exponentielle, `curve`, `SATURATION = 15`) → dose (`MAX_DOSE = 60`) |
| `gas/GasTuning` | Préréglages dev : `rangePerStrength`, `falloff`, `curve` |
| `gas/RadiationGasBlock` | Rendu uniquement (futurs faux blocs). Son `randomTick` supprime le gaz posé par le prototype |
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
| Qui émet en jeu | Déclaration « à la Create », dans `CNBlocks`, comme `.transform(displaySource(...))` ou `BlockStressValues.CAPACITIES.register(...)`. L'inscription auprès du gestionnaire se fait par `getTicker` (blocs avec block entity) ou par scheduled tick (blocs sans block entity). |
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

### 1. Calcul de la dose reçue selon la distance à la source — fait

Fait :

- [x] La concentration est sortie des blocs : le gestionnaire garde une carte `position → concentration` (décimale, sans plafond) qui fait foi, et ne pose plus aucun bloc de gaz. Ramenée à 1–15 uniquement pour l'affichage.
- [x] `SavedData` par dimension : le gestionnaire sauvegarde ses sources (position, force, `reach`), les nuages sont recalculés au chargement sans repartir de zéro. Nuage en pause quand le chunk de la source est déchargé ; source retirée si son bloc a disparu (provisoire, remplacé par le registre de la tâche 5).
- [x] `RadiationGasExposure` lit la carte (valeur max entre pieds et yeux).
- [x] Nuage sphérique : distance effective = vol d'oiseau + détour imposé par les murs. `MAX_CELLS` passé à 32 768.
- [x] Portée qui dépend de la force (`force × rangePerStrength`), expansion d'1 bloc par mise à jour, fondu au bord. La dilution en pièce fermée est abandonnée.
- [x] Combinaison des sources par la config `gas_overlap_mode` (`max` / `sum`).
- [x] Commandes de debug `/cn radiationGas [pos]` et `/cn radiationGas profile <force>` ; `RadiationCapability.getAmplifier` partagé entre l'effet et la commande.
- [x] Réglages regroupés dans l'enum `GasTuning` (préréglages dev).

Reste : rien dans cette tâche. La courbe `falloff` + exposition est remplacée à la tâche 2.

### 2. Effet Irradié : accumulation selon la durée et la distance — prioritaire

Fait (modèle instantané, étape intermédiaire) :

- [x] Dose du gaz ajoutée à `totalRaw` (`RadiationCapability.getGasDose`) : la résistance et les paliers `radiation_level_1..3` s'appliquent. `enabled_item_radiation` coupe aussi le gaz (interrupteur général).
- [x] Mobs affectés par défaut, option `gas_affects_mobs` ; exclusions par `createnuclear:irradiated_immune` et `entity_blacklist` (vérifiées par `canBeIrradiated` pour toutes les sources).
- [x] Commentaires de config alignés sur le code (décalage d'un cran sur les paliers), maximum des seuils passé à 1000, commentaire de `enabled_item_radiation` corrigé.

#### Décisions prises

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

Idée pour plus tard, compatible avec ce modèle : une **décontamination** qui accélère la redescente (objet, potion, douche, eau…). L'iode, qui donne une résistance de 1, bloque le gain mais ne nettoie pas : la décontamination comblerait ce manque.

#### Courbe de proximité sigmoïde (commune à toutes les sources spatiales)

Débit reçu = force de la source × `proximité(d)`. La courbe reste basse sur la majeure partie de la zone et monte très vite près de la source. Référence visée, pour une zone de rayon 10 : `1/10` du débit maximal en bordure, `3/10` au milieu (5 blocs), `8/10` à 3 blocs.

Avec `x = d / R` (0 à la source, 1 en bordure), `plancher` = valeur en bordure, et 0 au-delà de `R` :

`proximité = plancher + (1 − plancher) / (1 + e^(raideur × (x − centre)))`

| Distance (R = 10) | 0 | 3 | 5 | 8 | 10 |
|---|---|---|---|---|---|
| `plancher = 0,1`, `centre = 0,4`, `raideur = 12,5` | 0,99 | 0,80 | 0,30 | 0,11 | 0,10 |

- [x] Implémenter la courbe (fonction statique, utilisable par la commande `profile` sans monde) : record `RadiationProximity` (`content/radiation/`), méthode `at(distance, R)`, préréglage `RadiationProximity.DEFAULT` = valeurs du tableau. Vérifiée par `RadiationProximityGameTest` (tableau de référence, bornes, décroissance, débit du gaz).
- [x] **Paramètres réglables** (plancher, raideur, centre dans `RadiationProximity` ; `R` du gaz par `rangePerStrength`) :
  - **taille de la zone** `R` : pour le gaz, portée par point de force (`rangePerStrength`) ; pour une entité, rayon par niveau ;
  - **coefficient d'augmentation** : `raideur` (plus elle est grande, plus la montée près de la source est brutale) et `centre` (position de la montée dans la zone) ;
  - `plancher` en bordure.

  Pendant le dev dans `GasTuning` (préréglages comparables, champ `proximity`), puis en config serveur `CRadiation` (tâche 3).
- [ ] Avec un mur : `force restante = force − blocage traversé`, zone recalculée `R' = taille de zone pour la force restante`, contribution = `force restante × proximité(d / R')` (tâche 4).

#### Remplacer la courbe actuelle du gaz (décidé)

- [x] `RadiationCloud.concentrationAt` : `force × proximité(d)`, avec `d` la distance effective du BFS (murs compris) et `R` la portée de la source. Disparaissent : `GasTuning.falloff` et `edgeFade`.
  - Force 15 (portée 15) : débit 14,8 à 1 bloc, 10,9 à 5 blocs, 3,6 à 8 blocs, 1,5 en bordure, 0 au-delà.
- [x] `RadiationGasExposure` : `exposurePercent` (`GasTuning.curve`, `SATURATION`) et `MAX_DOSE` disparaissent. La concentration combinée (`max` / `sum`) devient directement le **débit** (`getRate`) qui alimente la dose accumulée.
  - **Provisoire jusqu'à la partie 2** : l'effet suit encore la dose instantanée, donc `getDose` = débit × `TEMP_DOSE_PER_RATE` (2,5). Valeur choisie pour garder le point le plus fort au même niveau qu'avant (force 15 à 1 bloc : ~37, Radiation III). À retirer avec l'accumulation.
  - Conséquence en jeu : la zone forte est plus large qu'avec l'ancienne courbe (force 15 : ~27 à 5 blocs, Radiation III, contre ~8 avant), et la bordure donne Radiation I. C'est l'effet voulu de la sigmoïde ; à vérifier avec `/cn radiationGas profile 15`.
- [x] Exposition en pourcentage (Geiger, debug) = `débit / débit maximal`, plafonnée à 100 % en mode `sum`.
  - Débit maximal de référence : `REFERENCE_MAX_RATE` = 15 (force 15 au pied de la source, la plus forte du bloc de debug).
  - Le Geiger additionne encore des doses instantanées (gaz, biome, items) : elles sont ramenées sur la même échelle par `toExposurePercent` (dose / (15 × 2,5)). Effet de bord : le biome `Irradiated Land` (25) se lit maintenant ~67 % au lieu de ~42 % (palier haut). Provisoire, comme `TEMP_DOSE_PER_RATE`.
- [x] Mettre à jour `/cn radiationGas [pos]` et `/cn radiationGas profile <force>` : concentration, proximité, débit, et temps nécessaire pour atteindre chaque palier, par distance.
  - Fait : proximité, débit, exposition, gain par seconde et temps pour atteindre Radiation II / III / IV par distance (`profile`) ; débit, exposition, dose accumulée, délai avant la redescente et résistance du joueur (`/cn radiationGas`).
- [x] Mettre à jour la télémétrie du gaz et de l'exposition (répartition de la dose → répartition du débit, dose accumulée). Voir tâche 3, « Adapter la télémétrie à la tâche 2 ».
  - Fait (minimum pour garder la télémétrie juste) : `Dose` contient les débits et `total` la dose accumulée ; métrique `gas_dose` renommée `gas_rate`. **Reste** (tâche 3) : gain, redescente, temps passé au plafond de contagion.

#### Accumulation dans le temps

Fait (tâche 2, partie 2). Avant : `tickRadiation` recalculait `totalRaw` à chaque tick et en déduisait directement le palier.

- [x] **Dose accumulée** dans l'attachment `RADIATION` (`dose`, `decayDelay`), sauvegardée et synchronisée. Le stream codec ne contient plus que ce qui sert au client (dose, délai, radiation des items, lecture du Geiger).
- [x] **Gain** par tick : `débit total × gain_speed / 20 × (1 − résistance)`, dose plafonnée à `max_dose` (paquets compris ; ramenée au plafond si la config baisse). Débit total = items (`× item_rate_factor`) + biome (`× biome_rate_factor`) + gaz + contacts. Les zones viendront avec la tâche 5, les entités sources avec la partie 3.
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

#### Contagion : l'entité irradiée devient une source

Fait (tâche 2, partie 3). Avant (`RadiationEffect.onContaminate`, via `VicinityEffect`) : tous les 5 ticks, un porteur applique une contagion fixe de **15 pendant 300 ticks** à toute entité irradiable à moins de 10 blocs, quel que soit son niveau. Un porteur en Radiation I transmet donc du Radiation II, et la distance ne compte pas. Mesures : voir la tâche 3.

- [x] Remplacer `onContaminate` par une **source d'entité** (`EntityRadiationSource`) : niveau `n` = palier de la dose accumulée (I = 1 … IV = 4), force = `entity_source_strength_per_level × n` (2 par défaut), portée = `entity_source_range_per_level × n` blocs (3 par défaut : 3 blocs en Radiation I, 12 en IV), contribution chez le voisin = `force × proximité(d, portée)`, même courbe que le gaz. Le niveau vient de la dose, pas de l'effet : un porteur protégé (combinaison, iode) et les mutants émettent aussi.
- [ ] **Murs** (avec la tâche 4 ; point de branchement : `EntityRadiationSource.rateAt`) : raycast de la source vers la cible, somme des blocages des blocs traversés (tâche 4) ; contribution calculée avec la force restante et le rayon recalculé pour cette force. Remplace la boîte actuelle de ±10 blocs, qui traverse les murs.
- [x] **Plafond de contagion** (décidé, voir « Décisions prises ») : gain venu d'une entité appliqué seulement sous `coefficient_contagion × dose du porteur`, rogné au plafond ; avec plusieurs porteurs, plafond du plus irradié. C'est ce plafond, et non la force, qui garantit que la contagion s'éteint loin de la source d'origine.
  - Il faut donc connaître, pour chaque voisin, la dose du porteur le plus irradié qui l'atteint : garder ce maximum en même temps que la somme ou le max des contributions.
  - Fait : `applyEntityContagion` garde le plafond du porteur le plus irradié, en même temps que la combinaison des contributions.
  - `coefficient_contagion` (< 1) en config, valeur à régler avec la télémétrie (longueur des chaînes, dose atteinte par génération).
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
  - écarté : émission réservée aux mobs agressifs (aucun des 4 mutants n'est agressif, et ils ne le deviendront pas : l'agressivité générale a été retirée du prototype de mutation) ;
  - piste pour plus tard : force d'émission qui augmente avec le niveau de mutation.

### 3. Équilibrer l'effet de radiation

But : **collecter** les informations utiles à l'équilibrage avec la télémétrie, puis régler et exposer les valeurs en config.

Fait :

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
- [x] **Bug corrigé : contagion à retardement.** Le fluide d'uranium, le feu de camp et le ventilateur appliquaient la contagion sans vérifier `canBeIrradiated`. Sur une entité protégée (tag `irradiated_immune`, `entity_blacklist`, résistance 100 %), elle restait stockée et figée (ses ticks ne baissent que dans `tickRadiation`), puis s'appliquait plus tard : armure retirée, liste noire modifiée. `applyContagion` vérifie maintenant pour les 5 appelants, avant `getData`.
- [x] **Bug corrigé : faute de frappe dans `entity_blacklist`.** Le registre des types d'entités a une valeur par défaut : `get()` renvoyait `minecraft:pig` pour un identifiant inconnu, donc une faute de frappe blacklistait les cochons sans message d'erreur. `getOptional` est utilisé à la place, et l'erreur « Unknown value in config » s'affiche.

Reste à faire :

- [x] **Adapter la télémétrie à la tâche 2** (11/12/2026) :
  - `RadiationTelemetry.Dose` remplacé par `Exposure` : débits séparés (items, biome, gaz, contact, entités), plafond de contagion, résistance, gain réellement ajouté (dont la part venue des entités), dose avant et après le tick, délai de rémanence. Une entité est suivie dès qu'elle a une dose, même sans effet (résistance 1, mutant).
  - Agrégés (`all_players`, `all_mobs`) : `ticks_dose_no_effect` ; phase de la dose `ticks_gaining` / `ticks_holding` (rémanence) / `ticks_decaying`, `ticks_at_max_dose` ; répartitions `total_rate`, `gas_rate`, `gain`, `dose` ; `dose_avoided` (dose évitée par la résistance depuis le début de la session, paquets compris).
  - **Épisodes d'irradiation** (dose de 0 à 0) : événement `irradiation ended` et métriques `irradiation_ticks`, `recovery_ticks` (de la dernière hausse à 0), `peak_dose`. Mesure directe du temps de récupération à régler.
  - **Paquets de dose** : événement `dose packet` (quantité, dose ajoutée, dose finale), métriques `packets`, `packet_dose`.
  - Contagion : un épisode = ticks consécutifs avec un débit de contact ou d'entité (au lieu de dose/durée). `contagion started` donne le débit, et pour une entité : porteur, niveau, dose, distance, plafond, génération. `contagion ended` donne la durée, le débit max, `ticks_capped`, la dose reçue des entités.
  - Contribution de chaque entité source : `entity_rate`, `entity_distance`, `carrier_level`, `carrier_strength`. Plafond : `ticks_entity_gaining`, `ticks_entity_capped`.
  - **Chaînes** redéfinies : génération 0 dès qu'une entité gagne de la dose par ses propres sources (items, biome, gaz, contact, paquet) ; une entité dont la dose ne monte que par contagion prend la génération de son porteur le plus irradié (celui qui fixe le plafond) + 1. Le plafond doit borner `max_generation`.
  - La télémétrie du gaz n'a pas changé : la concentration est déjà le débit (`max_concentration` = débit maximal).
- [x] **Étape 5 – Conséquences** : dégâts de radiation, morts par radiation, dose évitée grâce à la résistance. Fait et testé le 11/12/2026 (session `2026-12-11_20-27-29`) ; les raisons `unloaded_to_chunk` / `discarded`, absentes des tests, sont à vérifier pour le rapport (case plus bas).
  - Dégâts (`RadiationEffect` → `onRadiationDamage`) : `damage_hits`, `damage_hits_ignored` (coup refusé par `hurt` : frames d'invulnérabilité, créatif), `damage_lost`, `damage_reduced` (le type `radiation` n'ignore pas l'armure : armure, enchantements et effet Résistance réduisent aussi les dégâts), totaux `damage_taken` et `damage_avoided` (résistance aux radiations).
  - Morts (`RadiationTelemetryEvents`, `LivingDeathEvent` en priorité basse) : catégorie `consequence`, événement `irradiated entity died` (cause `radiation` / `fan_radiation` / `other`, dose, niveau, durée d'irradiation, génération) ; métriques `deaths_<cause>`, `death_irradiation_ticks`, et par type dans le sujet `deaths`.
  - Fin d'épisode avec `reason` : `recovered` / `stopped` (seules fins comptées dans les répartitions de durée), `death`, `discarded`, `unloaded_to_chunk`, `unloaded_with_player` (`EntityLeaveLevelEvent`, changement de dimension ignoré), `immune`. Entités en train de mourir ignorées, pour ne pas rouvrir un épisode pendant l'animation de mort.
  - Corrigé après le test : une entité qui devient immunisée (spectateur, liste noire, radiation coupée) perdait sa dose dans `tickRadiation` sans prévenir la télémétrie. Ses épisodes restaient ouverts puis se mélangeaient à l'irradiation suivante (contagion de 1 678 ticks au test). Ils sont maintenant fermés avec `reason=immune`. Vérifié en jeu (session `2026-12-11_20-41-18`) : 3 passages en spectateur, 3 `irradiation ended reason=immune`, sans `recovery_ticks`.
  - Effet de jeu relevé, non corrigé : passer en spectateur puis revenir remet la dose d'un joueur à 0 (réservé aux admins).
- [ ] **Étape 6 – Notes de réglage** : ce qui reste en constante (`GasTuning`) et ce qui passe en config serveur.
- [ ] **Régler** à partir des mesures : courbe sigmoïde (taille de zone, raideur, centre, plancher), vitesse de gain, débits (items, biome, contacts), paquets de dose, rémanence et perte par tick, coefficient et rayon des entités sources, valeurs de blocage des blocs (et valeur de base), vitesse d'expansion du gaz.
- [ ] **Exposer en config** `CRadiation` ce qui doit être réglable par les admins de serveur.
- [ ] **Rapport** généré depuis les sessions de télémétrie, à la fin de la tâche.
  - [ ] Vérifier dans les sessions les raisons de fin `unloaded_to_chunk` et `discarded` (jamais vues en test) : un épisode fermé au déchargement d'un chunk, et pas laissé ouvert.

Constats ouverts :

- [ ] **Coût du gaz pour le serveur.** Tests du 06/12 : un nuage de force 15 en plein air fait **8 599 cellules** une fois `FULL`, 6,5 à 14 ms par mise à jour. Avec deux sources, p95 de la dimension à **28–33 ms en un seul tick** (budget : 50 ms), un tick sur 20. Un nuage `FULL` refait chaque seconde le même BFS : piste de cache (recalcul seulement si un bloc ou la force change), ou étalement des sources sur plusieurs ticks. À mesurer avec plusieurs sources avant de décider. **Cache fait avec la tâche 4** (11/12/2026, voir « Cache des nuages stables ») ; reste à remesurer avec plusieurs sources.
- [x] **Contagion du fluide d'uranium aléatoire.** Corrigé avec la tâche 2 : `handleFluidEffect` écoute `EntityTickEvent.Post` (chaque tick), le fluide donne un débit de contact. Le gel de l'azote et la brûlure du thorium s'appliquent aussi à chaque tick désormais.
- [ ] **Radiation I sur toute la portée** : toute dose > 0 donne Radiation I (confirmé en jeu dès 0,05 de gaz). À revoir avec l'accumulation : les paliers s'appliquent à la dose accumulée, et le plancher de la courbe fixe la dose en bordure. Faut-il un seuil « sans effet » ?
- [x] **Contagion auto-entretenue dans un groupe de mobs** : ~50 mobs irradiés en moyenne avec `contagion=15`, joueur en Radiation II loin de la source, Radiation IV atteignable par gaz 37 + contagion 15 (7 ticks-mob en IV). La télémétrie du 06/12 montre surtout un renouvellement continu (923 débuts d'épisode sur 923, 5 `chained`, génération max 2) ; les 10 chauves-souris suivies disparaissent du log ~60 ticks après leur contamination, sans `contagion ended`. **Confirmé le 11/12/2026** (étape 5) : les chauves-souris meurent de radiation, 413 en ~3 400 ticks, toutes en Radiation I, chacune exactement 50 ticks après sa première dose (6 PV, 1 dégât effectif toutes les 10 ticks). Avec le plafond de contagion de la tâche 2 (`coefficient_contagion × dose du porteur`), la génération maximale reste à 2 et `ticks_entity_capped` dépasse largement `ticks_entity_gaining` (10 991 contre 5 155) : pas de boucle.
- [ ] **Les frames d'invulnérabilité divisent les dégâts de radiation par deux** (test du 11/12/2026). Le coup tombe toutes les 5 ticks, mais un coup sur deux est refusé par `hurt` (3 426 sur 6 052 chez les mobs) : `2^niveau toutes les 5 ticks` donne en réalité `2^niveau toutes les 10 ticks`. À trancher : ajouter le type `radiation` au tag `BYPASSES_COOLDOWN` (les dégâts prévus s'appliquent, et ils doublent), ou garder ce comportement et réécrire la formule et les commentaires.
  - Cas vu au niveau 2 (session `2026-12-11_20-41-18`) : un coup plus fort pendant les frames n'est pas refusé, Minecraft n'applique que la **différence** avec le coup précédent (0,5 − 0,25 = 0,25, puis l'armure : 0,1912 PV perdus). La télémétrie le compte dans `damage_reduced` (0,3088) et non dans `damage_hits_ignored` : à partir du niveau 2, `damage_reduced` mélange armure et frames. À garder en tête pour le rapport ; disparaît si `BYPASSES_COOLDOWN` est ajouté.
- [ ] **L'armure normale réduit les dégâts de radiation d'environ 79 %** (test du 11/12/2026 : un coup de 1 fait perdre 0,208 PV). Le type `radiation` n'est pas dans `BYPASSES_ARMOR`, donc l'armure, les enchantements et l'effet Résistance s'ajoutent à la résistance aux radiations (avec la combinaison à 0,75, son armure retire encore 23 % du reste). Une armure en diamant ou en netherite protège donc presque autant que la combinaison contre les dégâts, mais pas contre la montée de la dose. À trancher : ajouter `BYPASSES_ARMOR` (seule la combinaison protège), ou garder.
- Tranchés (référence pour les réglages) :
  - **Pente très raide** (62 % à 1 bloc, 14 % à 5 blocs) : réglée par la nouvelle courbe de proximité (tâche 2).
  - **Radiation IV hors d'atteinte avec une seule source** (max 37 à 1 bloc, seul `sum` atteint 60) : réglé par l'accumulation (tâche 2), avec un plafond `max_dose` au-dessus du seuil de Radiation IV. Radiation IV devient atteignable avec n'importe quelle source, en un temps qui dépend du débit. Vérifier les durées avec la commande `profile`.

### 4. Blocage des radiations par les blocs — modèle décidé, pas commencé

**Confiée à un autre dev.** Le **« meilleur chemin »** : un chemin peut garder plus de force mais faire un détour, un autre être plus court mais traverser un mur ; comme la contribution vaut `force restante × proximité(d / R')`, aucun des deux n'est meilleur dans tous les cas, alors qu'un parcours de type Dijkstra a besoin d'un critère unique.
- [x] **Décidé le 11/12/2026** : Dijkstra (file de priorité), priorité = **blocage cumulé** (coût d'un pas = blocage du bloc où l'on entre), à égalité le **nombre de pas**. `d` = distance effective du chemin retenu (vol d'oiseau + détour), comme aujourd'hui : le gaz contourne toujours mal les murs, sans coût par pas en plus. En plein air (blocage 0 partout), le parcours est identique au BFS actuel. Limite acceptée : un long détour sans mur l'emporte sur un mur fin traversé, même si sa contribution finale est un peu plus faible.
- Écartés : A* (utile pour une seule cible, sans cible c'est un Dijkstra), Dijkstra par seaux (Dial, plus rapide mais blocages entiers ; à reprendre si la file de priorité coûte trop), propagation façon lumière (incrémentale, mais nuage en losange et autre modèle de contribution ; en réserve si le cache est trop compliqué), raycast par case (ne contourne pas, O(n × r)).
- Performance : le BFS traversera la roche (une source souterraine visitera toute la pierre à sa portée) ; le cache des nuages `FULL` (constat de la tâche 3) devient obligatoire.
- [x] **Cache des nuages stables** (fait et testé le 11/12/2026, session `2026-12-11_23-07-22`) : un nuage `FULL` ou `ENCLOSED` garde son résultat et ses cases visitées. Il recherche à nouveau si un bloc visité ou voisin change de valeur de blocage (`ServerLevelMixin` sur `onBlockStateChange` : joueurs, pistons, fluides, explosions, contraptions ; changement sans effet sur le blocage ignoré), si la force change, si un chunk se charge dans sa portée, ou si les data maps sont rechargées (`DataMapsUpdatedEvent`).
  - Test (cube de verre renforcé, 242 cases) : 0,13 ms par mise à jour en calcul, **0,02–0,03 ms** en cache ; pics de 0,6 à 1,4 ms aux modifications du cube, puis retour au cache. Cube ouvert : le nuage repousse de 6 à 15 (2 372 cases), 0,6 ms en p50 une fois `FULL`, ce qui reste la fusion des cases dans la carte du gestionnaire (non mise en cache).
  - À ajouter avec la télémétrie (étape 5) : compteur de mises à jour servies par le cache, pour ne plus le déduire des temps. Piste si la fusion pèse avec plusieurs sources : garder la carte fusionnée quand aucun nuage n'a changé.
- La courbe à utiliser est `RadiationProximity` (tâche 2, partie 1), via `GasTuning.ACTIVE.proximity` pour le gaz.

Avant la tâche 4, `RadiationCloud.visit()` traitait tout bloc autre que l'air ou le gaz comme un mur à 100 % (y compris le verre, les torches, l'eau).

**Modèle décidé : blocage soustractif.** Chaque bloc a une valeur de blocage, dans la même unité que la force des sources (par exemple feuilles 1, planche 10, bloc de plomb 100 ; air 0). Ce qui passe derrière un bloc = force − blocage. Exemple : une source de force 40 derrière une planche (10) agit comme une source de 30. Les blocs traversés s'additionnent (deux planches : 40 − 20 = 20) ; la radiation s'arrête quand la force restante tombe à 0.

- [ ] **Contribution derrière un mur** (décidé) : `force restante = force − blocage cumulé`, et la taille de la zone est **recalculée avec la force restante** : `R' = taille de zone pour la force restante` (pour le gaz, `force restante × rangePerStrength`). Contribution = `force restante × proximité(d / R')`, `d` restant la distance à la source. Le mur affaiblit la radiation **et** raccourcit la zone : une force restante faible peut ne plus rien atteindre si le mur est déjà loin de la source.
- [x] **Gaz** (fait et testé le 11/12/2026, session `2026-12-11_22-22-22` : `RadiationCloud`, `concentrationBehind`, `remainingRange`) : le BFS traverse les blocs tant que la force restante est > 0. Il garde pour chaque case la **meilleure force restante** (le chemin qui contourne un mur peut battre celui qui le traverse) : une case déjà visitée est revue si un chemin meilleur l'atteint (parcours de type Dijkstra, file de priorité). Remplace la règle « tout bloc non air = mur à 100 % ».
  - Test (cubes fermés sol compris, source de force 15) : **planches** (5) → le gaz sort avec une force de 10 et une portée de 10 (joueur à ~10 blocs : `gas=1.0053`, soit `10 × plancher 0,1`) ; **pierre** (15) et **verre renforcé** (80) → nuage identique, limité à l'intérieur (242 cases, portée 6), rien dehors. Coût : ~2,2 ms pour ~3 700 cases, environ 2 fois plus cher par case que l'ancien BFS (file de priorité, cases revues).
  - Effet relevé : `grass_block` est dans `#minecraft:dirt` (8), donc une source posée sur l'herbe envoie du gaz dans la couche d'herbe (force 7, portée 7) ; la terre dessous arrête tout. Plus de cases qu'avant en plein air et sur terrain naturel. À garder en tête pour les valeurs de départ et le coût.
- [ ] **Entités sources** (tâche 2) : raycast de la source vers la cible, somme des blocages des blocs traversés. **Code fait le 11/12/2026, testé à moitié** (session `2026-12-11_23-33-29`) : `EntityRadiationSource.blockingBetween` (`BlockGetter.traverseBlocks`, bloc du porteur ignoré, arrêt dès que la force est atteinte, chunk non chargé = mur plein) et `rateAt(niveau, distance, bloqué)` avec `R' = portée × restante / force`.
  - Vérifié : sans mur, débits identiques à la formule (porteur en Radiation IV, force 8 : 3,13 à 5,51 blocs, 4,88 à 4,54, 2,78 à 5,73).
  - Vérifié : villageois enfermé dans des planches de chêne (ouverture : un bloc vide et une dalle), mur de planches 1 × 2 à 4 blocs, joueur en Radiation IV. Rien ne passe tant que le mur est là : une planche (5) laisse une force de 3 et une portée de 4,5, et le villageois était à plus de 4,5 blocs. Mur cassé : la contagion arrive par l'ouverture, aux débits sans mur.
  - Observé en jeu, sans télémétrie (lancement suivant, pas de session) : en se rapprochant à ~5 blocs, mur toujours en place, le villageois prend la radiation. Cohérent si la distance pieds à pieds est passée sous 4,5 (débit attendu très faible, ~0,3 à 4,4 blocs au lieu de ~5 sans mur), **mais la valeur n'est pas mesurée**. À refaire avec une session : `entity_rate` doit être bien plus faible que sans mur à la même distance. Les entités sources n'ont pas de particules (seul le gaz en a).
  - Valeurs ajoutées après ce test : dalles et escaliers en bois 3, barrières, portillons, portes et trappes en bois 1 (relancer `runData`).
  - Relevé : les dalles, escaliers, barrières, portes et trappes en bois ne sont pas dans la data map, donc ils bloquent la valeur de base (15), plus qu'une planche pleine (5). Bois ajouté (voir plus bas) ; reste à régler les autres blocs partiels (dalles, escaliers et murets de pierre, tapis) avec la tâche 3, attention aux tags `minecraft:slabs` / `stairs` qui recouvrent ceux du bois.
- [ ] **Zones après explosion** (tâche 5) : un raycast sur des centaines de blocs coûterait cher. À trancher : pas de blocage pour les zones, ou blocage limité aux N derniers blocs autour de la cible.
- [x] **Stockage des valeurs : data map** `createnuclear:radiation_blocking` (`RadiationBlocking`, valeurs de départ dans `CNRadiationBlockingProvider`, fait le 11/12/2026). Forme courte `"bloc": valeur` ou `{"value": …}`. Le verre renforcé (80 en direct) est aussi dans `c:glass_blocks` (2) : vérifié en jeu le 11/12/2026, la valeur directe l'emporte. Options étudiées :
  - **Data map NeoForge** (`DataMapType<Block, …>`, par exemple `data/createnuclear/data_maps/block/radiation_blocking.json`) : modifiable par datapack ou KubeJS, valeurs par bloc ou par tag, méthode recommandée sur NeoForge 1.21 ;
  - tags de blocs : seulement en paliers, peu adapté à des valeurs comme 1, 10 ou 100 ;
  - `RadiationRegistry` étendu aux blocs, pour rester cohérent avec les items et les biomes (pas de `@Deprecated` : on change l'API directement).
- [ ] **Valeur de base** (décidé) : tout bloc non listé (hors air) a une valeur de blocage de base, réglable en config serveur.
  - Pour que les fleurs, herbes et torches ne bloquent pas autant que la pierre, les lister dans les données par défaut (par tag, par exemple à 0) plutôt que de faire une exception dans le code.
  - Fluides (eau, lave) : valeur par bloc de fluide, dans la même data map.
- [ ] **Valeurs de départ** à définir pour les blocs du mod et les blocs vanilla courants (feuilles, bois, pierre, verre, béton, fer, plomb, eau).
- [ ] **Coût en performances** : une lecture de valeur par bloc visité, et un BFS plus lourd (cases revisitées, nuage qui traverse les murs). Jusqu'à 32 768 blocs (`MAX_CELLS`) toutes les 20 ticks par source (~8 600 pour un nuage de force 15 en plein air). À mesurer avec la télémétrie du gaz, en lien avec le constat du coût (tâche 3).

### 5. Déclaration des émetteurs (« qui émet quoi ») — pas commencé

Aujourd'hui, seul `RadiationSourceBlock` émet, et il s'enregistre lui-même. Même principe à suivre que `ItemRodTypesValue` ou `BlockStressValues`, avec le `SimpleRegistry` de Create déjà utilisé dans le projet.

- [ ] Créer `api/radiation/RadiationEmitters` avec `SimpleRegistry<Block, RadiationEmitter>`.
- [ ] Interface `RadiationEmitter` :
  - `int getStrength(ServerLevel, BlockPos, BlockState)` : force actuelle, 0 = n'émet pas ;
  - `BlockPos getEpicenter(...)` : point qui sert au calcul des distances, par défaut la position du bloc ;
  - points de départ du nuage : par défaut les voisins du bloc ; pour un multibloc, les blocs d'air collés à l'extérieur de la structure ;
  - atténuation (blindage) : par défaut aucune.
- [ ] Le BFS de `RadiationCloud` part des points de départ, avec comme distance initiale leur distance à l'épicentre.
- [ ] Transform pour `CNBlocks` : `.transform(radiationEmitter(15))` (force fixe) ou `.transform(radiationEmitter(MonEmetteur::new))` (force calculée).
- [ ] `RadiationSourceBlock` passe par ce registre : sa force vient de sa propriété `STRENGTH`. Son scheduled tick de réinscription est à garder ou retirer selon ce choix.
- [ ] **Repérage des émetteurs dans le monde** : le gestionnaire garde la liste dans le `SavedData` et vérifie à chaque mise à jour que le bloc est toujours là (remplace la vérification provisoire `block_missing`).
  - Bloc avec block entity : inscription dans le tick (`getTicker`). Cas du réacteur : le tick du contrôleur existe déjà.
  - Bloc sans block entity : scheduled tick qui se replanifie, comme `RadiationSourceBlock`.
  - À éviter pour des blocs très nombreux (minerais) : les minerais ne sont probablement pas des sources de gaz.
- [ ] Ce registre ne concerne que les **blocs**. Les entités irradiées sont gérées à part (tâche 2).
- [ ] Avant la sortie : retirer `RADIATION_SOURCE` de l'onglet créatif ; il reste utilisable par `/setblock` et `/give`.

#### Cas du réacteur multibloc

- [ ] **Seul `REACTOR_CONTROLLER` est déclaré émetteur** : il représente tout le réacteur.
- [ ] **Épicentre** : le centre du multibloc. **Points de départ** : les blocs d'air collés à l'extérieur de la structure (cf. `multiblockBounds` dans `ReactorMeltdownExecutor`).
- [ ] Son `RadiationEmitter` lit `ReactorControllerBlockEntity` :
  - `isAssembled() == false` → force 0 ;
  - **fonctionnement normal** → faible radiation, portée ~1 bloc autour de la structure ;
  - **proche de l'explosion** → vraie fuite, force et portée qui montent avec la surchauffe (`DefaultOverheatController.getOverHeat()`).
- [ ] Config serveur (`CRadiation`) : dose et portée en fonctionnement normal, seuil de surchauffe de la fuite, force maximale de la fuite.
- [ ] Le réacteur **ne dépend pas** de la tâche 4 : son blindage est défini par son émetteur. Limite acceptée : casser un casing ne crée pas de fuite localisée (ça désassemble le réacteur).

#### Zones irradiées après une explosion (décidé : piste B)

Aujourd'hui, l'explosion change le biome en `Irradiated Land` dans un rayon de `size × 30` (`BiomeIrradiationService.circularArea`), les chunks touchés sont gardés dans `PersistentIrradiatedZones`, et la radiation vient de la valeur du biome (25) : la même partout dans la zone.

But : une radiation qui varie dans la zone, et une zone qui peut grandir ou rétrécir avec le temps. Piste écartée : un bloc air custom posé dans le biome (des millions de blocs, envoyés à tous les joueurs).

- [ ] Source « zone » stockée dans le `SavedData` : centre, rayon, force, date de l'explosion. Aucun bloc posé. `PersistentIrradiatedZones` peut porter ces données.
- [ ] `ReactorMeltdownExecutor.triggerExplosion` crée cette zone, en plus du changement de biome.
- [ ] Dose en un point = force × `proximité(d)` (courbe de la tâche 2), calculée directement à partir de la distance au centre, sans propagation. Blocage par les murs : à trancher (tâche 4).
- [ ] Évolution dans le temps (la zone grandit ou rétrécit, sa force baisse) calculée à partir de l'heure de jeu, même chunks déchargés. Paramètres dans la config.
- [ ] Le biome reste pour l'ambiance ; la dose vient de la zone. Ne pas l'additionner en double avec la valeur du biome `Irradiated Land` dans `RadiationRegistry`.
- [ ] Les zones participent aux modes `max` / `sum` et alimentent la dose accumulée comme les autres sources.
- [ ] Restauration du biome (`BiomeIrradiationService.restoreArea`) : retirer la zone pour ce chunk en même temps que de `PersistentIrradiatedZones`.

### 6. Affichage et commandes — provisoire seulement

Existe déjà : `RadiationGasManager.DEBUG_PARTICLES` (particules envoyées par `sendParticles` à chaque mise à jour, densité selon la concentration).

- [ ] Mode invisible (par défaut) : particules dont la densité suit la concentration, envoyées par le serveur (StoC). Mesurer le trafic réseau avec la télémétrie ; si c'est trop lourd, synchroniser les concentrations proches du joueur et générer les particules côté client.
- [ ] Commande admin `/cn radiation visible on|off`, qui n'agit que pour le joueur qui l'exécute.
- [ ] Mode visible : **faux blocs** envoyés à ce joueur seulement (`ClientboundBlockUpdatePacket` avec `RadiationGasBlock`), renvoyés à chaque mise à jour (20 ticks) ; vrai état des blocs renvoyé au passage en mode invisible ou à la déconnexion.
- [ ] Ranger les commandes sous `/cn radiation ...` : `/cn radiationGas` et `/cn radiationInfo` existent aujourd'hui à la racine de `/cn`.
- [ ] **`/cn radiationInfo <cibles>`** (outil pour retrouver l'entité qui contamine un joueur, par exemple `@e[distance=..12]`) :
  - **Bug (corrigé avec la tâche 2)** : `target.getData(...)` créait l'attachement `RADIATION` sur chaque entité ciblée (tableaux, cadres, porte-armures, objets au sol), qui est ensuite sauvegardé. Utiliser `getExistingData` / `hasData` et afficher « aucune donnée ».
  - Ajouter ce qui identifie un porteur : effet Radiation (niveau, durée), position, débit de gaz, dose accumulée (tâche 2), résistance, état de protection (`isInvulnerable`, `isAffectedByPotions`). Aujourd'hui, un mob irradié par le biome ou le gaz affiche zéro partout alors qu'il contamine ses voisins.
  - Fait avec la tâche 2 : dose accumulée et palier, délai avant la redescente, radiation des items, débit de contact, débit et plafond de la contagion reçue (valeurs en `%s`, `%d` n'étant pas supporté par les traductions). **Reste** : position, débit de gaz, résistance, état de protection.
  - Filtre : n'afficher que les entités irradiées (ou sources).
- [ ] `RadiationGasBlock` ne sert plus qu'au rendu des faux blocs. Son `randomTick` de nettoyage peut être retiré quand plus aucun monde de test ne contient de gaz posé par le prototype.

### 7. Son du compteur Geiger — fait, à adapter à la tâche 2

Fait sur la branche `wipcompteurgeiger` (PR #76), fusionnée dans `wip`.

Un seul son : un clic court en mono (`geiger/click`, 3 variantes de 45 ms extraites de l'ancien `geiger/high`). Les anciens sons `GEIGER_LOW`, `GEIGER_MEDIUM` et `GEIGER_HIGH` (boucles de 80 s) sont retirés.

- [x] Le joueur entend un crépitement qui dépend de son exposition. L'exposition prend déjà en compte à la fois la distance à la source et sa force : pas besoin de calcul séparé.
  - Paliers `low` / `medium` / `high` selon le pourcentage d'exposition : ils fixent la plage de fréquence (1 → 4, 4 → 12, 12 → 25 clics/s).
  - Fréquence qui augmente en continu à l'intérieur d'un palier ; chaque clic est tiré au hasard (loi de Poisson), comme un vrai compteur.
  - Silence quand l'exposition est nulle (ou sous `geiger_threshold_low`).
- [x] Sources prises en compte : le gaz et les biomes irradiés (`GeigerExposure`). Les items irradiés de l'inventaire ne font **pas** crépiter le Geiger par défaut ; l'option `geiger_counts_items` permet de l'activer. Ça ne concerne que le son : les items continuent de donner l'effet Irradié comme aujourd'hui.
  - Lecture avant résistance : le compteur mesure l'environnement, il crépite aussi en combinaison anti-radiation.
  - Les zones irradiées après explosion (tâche 5) seront à ajouter dans `GeigerExposure` quand elles existeront.
- [x] Jouer le son **côté client** (`GeigerClientHandler`), à partir de l'exposition synchronisée avec le joueur (champ `geigerExposure` de l'attachment `RADIATION`, synchronisé seulement quand il change de plus de 0,5 % ou passe à 0), plutôt qu'un paquet son envoyé par le serveur à chaque crépitement. L'attachment est aussi envoyé aux joueurs qui voient le porteur : chaque client joue donc les clics des joueurs proches (16 blocs) qui tiennent un détecteur, à leur position et atténués avec la distance.
- [x] Config serveur (`CRadiation`) :
  - `geiger_enabled` : active ou désactive le son ;
  - `geiger_requires_item` : si activé, le son n'est joué que si le joueur tient un objet détecteur en main principale ou secondaire (sinon la lecture vaut 0, rien n'est synchronisé) ;
  - `geiger_threshold_low` / `medium` / `high` : seuils d'exposition des paliers (0, 15, 40 %, alignés à peu près sur Radiation II et III).
- [x] **Objet détecteur facile à configurer** : tag d'items `createnuclear:geiger_detectors`, qui contient le Compteur Geiger. Un datapack ou KubeJS peut y mettre n'importe quel item.
  - `geiger_requires_item` est **activé par défaut**, maintenant que l'objet existe.
- [x] Config client : `geiger_volume` (0 à 1), en plus du curseur de volume Joueurs.
- [ ] Recette du Compteur Geiger.
- [x] **Adapter à la tâche 2** : la lecture vaut `débit / débit maximal de référence` (15), plafonnée à 100 % : gaz + biome × `biome_rate_factor` (+ items × `item_rate_factor` si `geiger_counts_items`). `Irradiated Land` se lit ~17 % (palier moyen).
- [ ] Revoir les seuils par défaut des paliers (0, 15, 40 %) en jeu avec la nouvelle courbe (force 15 : 99 % à 1 bloc, 73 % à 5 blocs, 24 % à 8 blocs, 10 % en bordure).
- [ ] À trancher : les entités irradiées (sources depuis la tâche 2) font-elles crépiter le Geiger ?

### 8. API publique pour les autres mods et addons — en dernier

But : qu'un autre mod puisse **lire, produire et réagir** à la radiation sans mixin ni accès à `content/`. Tout ce qui est public vit dans `api/radiation/`, avec une javadoc complète.

Existe déjà : `IRadiationSource` et `RadiationRegistry` (items, tags d'items, biomes) ; l'attribut `IRRADIATED_RESISTANCE`, le tag `createnuclear:irradiated_immune` et `entity_blacklist`.

- [ ] **Lecture** : façade (par exemple `RadiationApi`) pour la concentration et le débit de gaz à une position, la dose accumulée et le débit d'une entité avec leur détail, son niveau de Radiation, `canBeIrradiated`.
- [ ] **Produire de la radiation** :
  - apporter une dose (paquet ou débit, selon la refonte de la tâche 2) avec une origine propre au mod appelant : `applyContagion` est dans `content/` et l'enum `ContagionOrigin` est fermé. Choix retenu pour l'origine :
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
- [ ] **Validation** : un addon réel doit pouvoir tout faire sans importer `content/`. Cas de test : `CreateNuclearReforged`, qui utilise aujourd'hui `RadiationCapability.applyContagion` / `canBeIrradiated` et `RadiationItem` directement.
- [ ] **Stabilité** : à faire une fois les tâches 2, 3 et 5 stabilisées, pour ne pas publier une API qui change aussitôt. Ajouter un exemple d'utilisation dans la documentation.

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
