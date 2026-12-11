# Biome « Ancienne base nucléaire » — Document de conception

> Document généré à partir d'une session de conception. Rien n'est encore implémenté : ce fichier décrit l'architecture retenue, les mécanismes Minecraft utilisés et les contraintes identifiées avant d'écrire le code.
>
> **Revu le 11/12/2026** par rapport au code de la branche `wip` (système de radiation par débit et dose, Geiger, `CNRadiationValues`, `PersistentIrradiatedZones`, mobs irradiés). Les corrections sont intégrées dans les sections concernées ; les consignes pour construire les `.nbt` sont en section 7.

---

## Objectif

Aujourd'hui, le biome `createnuclear:irradiated_land` n'apparaît **que** lorsqu'un réacteur explose (conversion à l'exécution via `BiomeIrradiationService`). On veut en plus un biome radioactif **généré naturellement avec le monde** : une ancienne base nucléaire qui aurait explosé, comme si un autre joueur était passé avant.

- Une zone irradiée avec son ambiance propre (couleurs, brouillard, particules, son, mobs, radiation).  
- Un **cratère**, avec les **ruines de la base**.  
- **Plusieurs variantes** pour que deux bases ne se ressemblent jamais. (jigsaw)

Contexte technique : Minecraft 1.21.1, NeoForge 21.1.247, worldgen enregistré par datagen (`CNBiomes.bootstrapRegistries`, `GeneratedEntriesProvider`).

---

## Architecture retenue

Deux mécanismes complémentaires :

| Responsable | Rôle |
| :---- | :---- |
| **TerraBlender** (biome) — une librairie est obligatoire, voir §1 | L'**environnement** : couleurs, brouillard, particules, son d'ambiance, surface, mobs irradiés, niveau de radiation. Il définit **où** la zone existe. |
| **Structure custom** (Java \+ jigsaw) | Le **cratère procédural** et les **ruines de la base**, placés à l'intérieur du biome. |

&nbsp;

```
Monde ──► TerraBlender place le biome ancient_fallout (rare, plat, stérile)
              │
              └──► AncientReactorStructure (limitée au biome par tag)
                      1. vérifie que toute la zone du cratère est dans le biome
                      2. pièce « cratère » procédurale (Java)
                      3. JigsawPlacement → ruines .nbt (variantes pondérées + processors)
```

---

## 1\. Le biome : TerraBlender

### Pourquoi une librairie ?

Depuis la 1.18, l'Overworld utilise une `MultiNoiseBiomeSource` : chaque biome occupe une zone d'un espace climatique à 6 dimensions (température, humidité, continentalité, érosion, weirdness, profondeur). Cette liste est figée dans le preset `minecraft:overworld`. NeoForge ne fournit **aucun** moyen propre d'y ajouter un biome : les `BiomeModifiers` (déjà utilisés pour les minerais, `CNBiomeModifiers`) modifient le contenu d'un biome existant, pas sa présence.

| Option | Principe | Avis |
| :---- | :---- | :---- |
| **TerraBlender** | Ajoute des « Regions » pondérées, copies de la carte climatique dans lesquelles on remplace des zones par nos biomes. Fournit aussi `SurfaceRuleManager`. | ✅ Standard (BoP, Regions Unexplored…), compatible avec les autres mods |
| Biolith | Même principe, plus léger | Viable, moins répandu |
| Surcharger le preset Overworld | Réécrire toute la liste des biomes | ❌ Incompatible avec tout autre mod de worldgen |

**Conclusion : une librairie est obligatoire.** TerraBlender existe pour NeoForge 1.21.1 (branche 4.1.x) : à ajouter dans `build.gradle` (repo Glitchfiend) et en dépendance `required` dans `neoforge.mods.toml`. Il n'est pas encore présent dans le projet.

### Nouveau biome plutôt que réutiliser `irradiated_land`

Nouveau biome **`createnuclear:ancient_fallout`**, construit avec le même builder `IrradiatedBiomes.irradiated(...)` (aujourd'hui seul `createPlain` l'appelle, avec un `BiomeGenerationSettings` vide), pour pouvoir :

- lui donner une **radiation propre** (explosion ancienne, donc moins violente qu'un meltdown récent). Les valeurs de biome sont déclarées dans **`CNRadiationValues.register()`** via `RadiationRegistry.register().biome(...).value(...)` ; `irradiated_land` vaut 25. Avec le système de dose actuel, cette valeur devient un **débit** (`× biome_rate_factor`, 0,1 → 2,5 pour `irradiated_land`) qui remplit la dose accumulée (`RadiationCapability`), et le Geiger la lit via `GeigerExposure`. Rien d'autre à brancher : une valeur dans `CNRadiationValues` suffit pour la dose et le Geiger ;  
- garder la **décontamination** séparée. Correction par rapport à la première version : `BiomeIrradiationService.restoreArea` n'agit que sur les chunks enregistrés dans `PersistentIrradiatedZones` (ceux convertis par une explosion) et les **recalcule depuis le bruit** ; `CBiomeRestore` n'est que la config (rayon, charges). Conséquences :  
  - la Biome Restore Cell ne fait **rien** sur `ancient_fallout` (chunks jamais enregistrés) ;  
  - si un réacteur explose dans `ancient_fallout`, la zone passe en `irradiated_land` (via `BiomeIrradiationMappings`, à condition que le biome soit dans `#minecraft:is_overworld`), puis sa restauration redonne… `ancient_fallout`, puisque c'est ce que dit le bruit. C'est cohérent et ne demande aucun code ;  
  - rendre `ancient_fallout` décontaminable demanderait un mécanisme nouveau (choisir un biome cible et l'écrire dans le chunk), voir « Gameplay » ;  
- réserver la structure à ce biome via un **tag**, sans qu'elle apparaisse dans les zones de meltdown ;  
- y faire apparaître des **mobs irradiés** : les entités existent déjà (`irradiated_cat`, `irradiated_chicken`, `irradiated_wolf`, `irradiated_cow` dans `CNEntityType`), mais `spawnBuilder` est vide et **aucune `SpawnPlacement` n'est enregistrée** (`RegisterSpawnPlacementsEvent`). Il faut les deux pour un spawn naturel propre (sinon pas de contrôle du sol ni de la lumière).

### Ce qu'il faut ajouter au biome par rapport à `irradiated_land`

- **Tags** : `irradiated_land` n'est dans aucun tag de biome. `ancient_fallout` doit être dans `#minecraft:is_overworld` : c'est ce tag que visent les minerais du mod (`CNBiomeModifiers`), le mapping d'explosion, et la plupart des mods. Plus le tag `has_structure/ancient_reactor`.  
- **Génération souterraine** : un biome naturel occupe toute la colonne. Avec des `BiomeGenerationSettings` vides, il n'aurait ni grottes (carvers) ni minerais vanilla sous la zone. Ajouter les carvers et les features souterraines par défaut (`BiomeDefaultFeatures`), **sans** végétation.  
- **Règles de surface** : `IrradiatedSurfaceRules.DEFAULT_RULE` **n'est pas réutilisable tel quel**. Elle sert les `NoiseGeneratorSettings` `irradiated_noise` (déclarés mais utilisés par aucune dimension aujourd'hui) et contient des règles **sans condition de biome** (bedrock au fond, bande d'`enriched_soul_soil` entre y −4 et 4) : passée à `SurfaceRuleManager`, elle modifierait tout l'Overworld. Il faut une règle dédiée, entièrement sous `SurfaceRules.isBiome(ancient_fallout)`. Le bruit `CNNoiseData.EROSION` et les blocs de plomb peuvent être repris.

### Paramètres climatiques visés

- **Rare** : faible poids de région et petite niche climatique.  
- **Plat** : érosion élevée, pour que la base ne se retrouve pas à flanc de montagne.  
- **Stérile** : pas d'arbres et très peu de végétation. Sinon les features de végétation, posées après les structures, viendraient s'incruster dans le cratère.

---

## 2\. La structure

### 2.1 Type de structure custom : `AncientReactorStructure`

Par défaut, Minecraft vérifie le biome **uniquement au point de départ** d'une structure. Elle peut donc naître au bord du biome, et le cratère déborde alors sur une forêt vanilla.

Solution : surcharger `findGenerationPoint` pour vérifier le biome sur un cercle autour du centre (par exemple 8 points au rayon du cratère). Si un point n'est pas dans `ancient_fallout`, rien n'est généré à cet endroit.

En complément, on règle un `spacing` serré dans le `structure_set` pour que la plupart des zones contiennent une base. Les zones sans cratère restent crédibles : ce sont des retombées portées par le vent.

### 2.2 Le cratère : pièce procédurale (Java)

Une `StructurePiece` calculée par code plutôt qu'un `.nbt` :

- cuvette de rayon et de profondeur aléatoires, bords irréguliers (bruit) ;  
- remplacement des blocs de surface par des blocs brûlés, du verre fondu, des gravats ;  
- peut dépasser 48 blocs de large (limite d'un `.nbt`) ;  
- chaque cratère est unique.

`postProcess` est appelé **chunk par chunk** avec une bounding box : la pièce doit se découper proprement pour éviter les cratères tronqués.

### 2.3 Les ruines : système Jigsaw (data-driven)

Après le cratère, la structure appelle `JigsawPlacement.addPieces(...)` pour poser les ruines au fond.

Trois niveaux de diversité qui se combinent :

1. **Template pool pondéré** : N bâtiments centraux différents, chacun avec un poids.  
2. **Jigsaw blocks** : des connecteurs qui piochent au hasard des annexes (tour de refroidissement, bunker, débris…) ou une pièce `empty`. `size` (profondeur max 20\) limite l'expansion.  
3. **Processors** : dégradation aléatoire au placement (`stone_bricks` → `cracked` à X %, `block_rot`, remplacement par des gravats…). Deux instances du même `.nbt` ne sont jamais identiques.

S'y ajoutent la rotation et le miroir aléatoires, qui sont gratuits.

---

## 3\. Fichiers à produire

```
data/createnuclear/
├── structure/ancient_reactor/                ← .nbt construits en jeu (structure blocks)
│   ├── core_a.nbt, core_b.nbt, core_c.nbt        variantes du bâtiment central
│   └── annex_bunker.nbt, cooling_tower_ruin.nbt, debris_1.nbt …
├── worldgen/
│   ├── biome/ancient_fallout.json             ← datagen (CNBiomes)
│   ├── structure/ancient_reactor.json         ← type custom, biomes, step
│   ├── structure_set/ancient_reactor.json     ← rareté : spacing / separation / salt
│   ├── template_pool/ancient_reactor/
│   │   ├── start.json                         ← variantes centrales pondérées
│   │   └── annexes.json                       ← pièces optionnelles
│   └── processor_list/ancient_decay.json      ← dégradation aléatoire
├── tags/worldgen/biome/has_structure/ancient_reactor.json
└── loot_table/chests/ancient_reactor.json
```

Côté Java :

- `CNBiomes` : nouvelle clé `ancient_fallout` et son bootstrap (carvers + features souterraines par défaut, pas de végétation, spawns des mobs irradiés).  
- Une `Region` TerraBlender et une **règle de surface dédiée** conditionnée sur `ancient_fallout` (ne pas passer `IrradiatedSurfaceRules.DEFAULT_RULE`, voir §1).  
- Datagen des tags de biome : `#minecraft:is_overworld` et `has_structure/ancient_reactor`.  
- `SpawnPlacements` des mobs irradiés (`RegisterSpawnPlacementsEvent`).  
- `AncientReactorStructure` (type de structure) et son `StructureType` enregistré.  
- `CraterPiece` (pièce procédurale) et son `StructurePieceType` enregistré.  
- Bootstraps datagen pour `Structure`, `StructureSet`, `TemplatePool`, `ProcessorList`, à ajouter dans `GeneratedEntriesProvider`.  
- `CNRadiationValues` : valeur de radiation du biome.  
- Dépendance TerraBlender dans `build.gradle` et `neoforge.mods.toml`.

Seuls les `.nbt` sont faits à la main. Le code peut être livré avec des `.nbt` provisoires que l'équipe remplacera.

---

## 4\. Contraintes et points d'attention

### Ordre de génération

```
biomes → bruit (terrain) → surface (règles du biome) → carvers → features (structures, puis végétation)
```

- Le cratère est creusé **après** la surface : ses parois montrent la pierre et la terre, ce qui est cohérent avec une explosion. C'est la pièce cratère qui pose les blocs brûlés.  
- La végétation est posée **après** les structures : d'où l'importance d'un biome stérile.  
- Dans l'étape features, la structure se place en `surface_structures`, **avant** `underground_ores` : les minerais peuvent remplacer la `stone` / `deepslate` des ruines. Éviter ces deux blocs dans les `.nbt` (voir §7).  
- `terrain_adaptation` de la structure : `none`, c'est `CraterPiece` qui façonne le terrain.

### Techniques

- **Blocs `reactor_*` dans les `.nbt` : autorisés, et voulus.** Le joueur doit pouvoir en récupérer pour construire son propre réacteur : chaque bloc `reactor_*` se drop lui-même (`loot_table/blocks/reactor_*.json`). Ce que dit le code (vérifié le 11/12/2026) :  
  - à la génération, `onPlace` et `setPlacedBy` **ne sont pas appelés** (le monde en cours de génération ne les déclenche pas) : aucune pièce ne cherche de contrôleur, et aucun assemblage n'est lancé ;  
  - **décision : le `reactor_controller` n'est jamais posé dans le biome** (c'est la pièce la plus chère du réacteur, le joueur doit la fabriquer). Or c'est le seul bloc qui calcule la chaleur et peut déclencher `ReactorMeltdownExecutor` : sans lui, ni assemblage ni meltdown ne sont possibles, quelles que soient les autres pièces posées ;  
  - garde-fou dans le code : la `processor_list` remplace tout `reactor_controller` par de l'air, au cas où un `.nbt` en contiendrait un par erreur ;  
  - l'alarme ne sonne que si son état `powered` est vrai : à sauvegarder éteinte ;  
  - Avec `/place template` dans un monde déjà chargé, `onPlace` **est** appelé : les pièces cherchent un contrôleur et n'en trouvent pas, rien ne se passe.  
  - Un processor pourra retirer une partie des blocs `reactor_*` au hasard pour régler combien le joueur en récupère.  
- **Autres blocs à éviter** : les machines et blocs cinétiques de Create (block entities qui tournent au chargement), `enriching_fire`, `enriching_campfire`, `radiation_gas` (se propage) et `radiation_source`. Liste détaillée pour le builder en §7.  
- **Renommage de blocs** : si un ID change, les `.nbt` cassent silencieusement (le bloc devient de l'air). Il n'y a pas de DataFixer pour les mods.  
- **Taille** : la limite de 48×48×48 est celle du **structure block** (la zone qu'il peut sauvegarder), pas du format `.nbt` ni du jigsaw. Un `.nbt` plus grand fonctionne en jeu. Pour dépasser 48 : découper le bâtiment en plusieurs pièces reliées par jigsaw (solution recommandée, elle donne aussi plus de variantes), ou sauvegarder avec le Schematic and Quill de Create, qui écrit le même format (à vérifier sur un essai). Les vraies limites du jigsaw sont `max_distance_from_center` ≤ 128 et `size` (profondeur) ≤ 20.  
- **Mondes existants** : biome et structure n'apparaissent que dans les **nouveaux chunks**, d'où des frontières nettes dans les mondes déjà explorés.  
- **Compatibilité** : les mods qui remplacent le bruit vanilla (Terralith, Tectonic…) peuvent rendre le biome rare ou absent.

### Gameplay (à décider)

- Le niveau de radiation du biome et l'équipement nécessaire pour l'explorer. Référence : `irradiated_land` = 25, soit un débit de 2,5 et ~17 % au Geiger. Une base « ancienne » devrait être en dessous.  
- Radiation **uniforme** (valeur du biome, rien à coder) ou **plus forte près du cratère** ? Pour les explosions, `TACHES_RADIATION_SOURCES.md` (tâche 5) prévoit que la dose vienne d'une zone (centre, rayon, force) avec la courbe sigmoïde `RadiationProximity`, et plus du biome. Pour `ancient_fallout`, la même courbe pourrait être centrée sur la structure (`StructureManager.getStructureWithPieceAt`), sans SavedData. Dans ce cas, ne pas compter aussi la valeur du biome (double comptage).  
- Le loot qui motive l'expédition (uranium, composants abîmés, plans…).  
- La rareté du biome et la fréquence des bases.  
- **La décontamination** : peut-on « soigner » ce biome, et vers quel biome revient-il ? En l'état, la Biome Restore Cell n'a aucun effet dessus (voir §1) ; ne rien faire est un choix valable (« zone définitivement perdue »).

### Production

Le plus gros du travail est la **construction en jeu des variantes**, pas le code. Il faut viser au moins 3 bâtiments centraux et 4 à 6 annexes.

---

## 5\. Tests

| Commande | Usage |
| :---- | :---- |
| `/locate biome createnuclear:ancient_fallout` | Trouver le biome |
| `/locate structure createnuclear:ancient_reactor` | Trouver une base |
| `/place structure createnuclear:ancient_reactor` | Générer une base complète ici |
| `/place template createnuclear:ancient_reactor/core_a` | Tester une pièce `.nbt` isolée |
| `/place jigsaw createnuclear:ancient_reactor/start <cible> <profondeur>` | Tester l'assemblage jigsaw |

---

## 6\. Plan d'implémentation

1. Ajouter TerraBlender et enregistrer le biome `ancient_fallout` (Region, règle de surface dédiée, tags, radiation dans `CNRadiationValues`, spawns + `SpawnPlacements`).  
2. Créer `AncientReactorStructure` avec la vérification du biome sur le rayon.  
3. Créer `CraterPiece` (cratère procédural).  
4. Brancher le jigsaw : pools, processors, structure\_set, tag de biome, loot table, avec des `.nbt` provisoires.  
5. Remplacer les `.nbt` provisoires par les vraies variantes construites en jeu.  
6. Équilibrage : rareté, radiation, loot, décontamination.

---

## 7. Consignes pour le builder (construction des `.nbt`)

### Préparer le monde

- Minecraft **1.21.1** avec la **build actuelle du mod** (mêmes IDs de blocs que le code livré), en créatif, de préférence un monde superflat.  
- Les fichiers sauvegardés par un structure block arrivent dans `saves/<monde>/generated/createnuclear/structures/ancient_reactor/<nom>.nbt`. Les envoyer tels quels ; ils iront dans `src/main/resources/data/createnuclear/structure/ancient_reactor/`.

### Sauvegarder une pièce

1. Poser un structure block en mode **Save**.  
2. Nom : `createnuclear:ancient_reactor/<nom>` (minuscules, `_`, sans accents). Ex. `core_a`, `annex_bunker`, `debris_1`.  
3. Taille **≤ 48 × 48 × 48** : c'est le maximum qu'un structure block peut sauvegarder. Pour un bâtiment plus grand, le découper en morceaux reliés par des jigsaws (ex. `core_a_north` + `core_a_south`). Repères : bâtiment central 20 à 40 de large, annexes 7 à 20, débris 3 à 7.  
4. **Include entities : OFF** (pas de tableaux, cadres, armor stands).  
5. Tester tout de suite dans le même monde : `/place template createnuclear:ancient_reactor/<nom>` (le jeu lit aussi le dossier `generated` du monde).

### Air et vide

- **Structure void** partout où le terrain doit rester tel quel (autour du bâtiment, dans les trous des murs effondrés). La structure est posée au fond du cratère : tout ce qui n'est pas du structure void remplace le terrain.  
- **Air** seulement là où on veut vider le terrain (intérieur des pièces, couloirs).  
- **Fondations** : les **2 couches du bas** sont des fondations (gravats, briques fissurées, béton) qui s'enfoncent dans le sol pour que rien ne flotte sur un fond de cratère irrégulier. **Le sol du bâtiment est la 3ᵉ couche** (y = 2 dans la structure), pour toutes les pièces.

### Connecteurs jigsaw

- **Bâtiment central** (`core_*`) : 2 à 4 jigsaw blocks sur les bords, au niveau du sol, **face tournée vers l'extérieur**.  
  - Pool : `createnuclear:ancient_reactor/annexes`  
  - Name : `createnuclear:core_exit`  
  - Target name : `createnuclear:annex_entry`  
  - Final state : le bloc qui doit remplacer le jigsaw (ex. `minecraft:air` pour une ouverture, ou un bloc du mur)  
- **Annexe** : **un seul** jigsaw d'entrée, au niveau du sol, face vers l'extérieur de l'annexe (vers le bâtiment qui la reçoit).  
  - Pool : `minecraft:empty`  
  - Name : `createnuclear:annex_entry`  
  - Target name : `minecraft:empty`  
- Une annexe peut avoir ses propres sorties (même réglage que le central) pour chaîner, mais rester raisonnable.  
- Deux jigsaws qui se connectent se font face : prévoir au moins un bloc d'espace libre devant chaque sortie.

### Coffres et loot

- Poser des coffres ou tonneaux **vides** (des items posés à la main seraient figés dans le fichier).  
- Avant de sauvegarder, leur assigner la table de loot :  
  `/data merge block <x> <y> <z> {LootTable:"createnuclear:chests/ancient_reactor"}`  
- Indiquer dans le rendu combien de coffres par pièce, et si un coffre doit être « meilleur » (une deuxième table pourra être créée).

### Blocs interdits

| Interdit | Pourquoi |
| :---- | :---- |
| `enriching_fire`, `enriching_campfire`, feu normal | Le feu se propage / block entity |
| `radiation_gas`, `radiation_source` | Le gaz se propage ; source de radiation hors de contrôle |
| Tous les blocs **cinétiques et machines de Create** (arbres, engrenages, moteurs, pompes, tuyaux, dépôts…) | Block entities qui tournent ou calculent au chargement |
| Eau et lave | Coulent au placement, inondent le cratère |
| `stone`, `deepslate` (le bloc lisse de base) | Les minerais générés après la structure peuvent les remplacer |
| Sable, gravier en l'air, `magma_block` au sol | Tombent ou blessent au chargement |

### Blocs du réacteur (`reactor_*`) : autorisés, avec des règles

Le but est que le joueur récupère des blocs de réacteur dans les ruines. On peut utiliser les `createnuclear:reactor_*` suivants : casing, frame, core, cooler, rod_input, fluid_input, output, alarm. En respectant ces règles :

- **Jamais de `reactor_controller`** : c'est la pièce la plus chère, le joueur doit la fabriquer lui-même. À l'endroit où il serait, laisser un trou ou des gravats (le contrôleur « a été soufflé par l'explosion »). S'il en reste un par erreur, le code le supprime.  
- **Poser des blocs neufs**, depuis l'inventaire créatif. Ne **jamais** sauvegarder un réacteur qui a été assemblé ou qui a fonctionné.  
- **Rod input / fluid input / output** : vides (pas de barres, pas de fluide).  
- **Alarme** : éteinte (pas alimentée en redstone au moment de la sauvegarde). Ne pas mettre de source de redstone à côté.  
- **Quantité** : en mettre un peu plus que ce que le joueur doit récupérer. Le code pourra en retirer une partie au hasard pour régler la récompense. Indiquer dans le rendu combien de blocs de chaque type il y a par pièce.  
- **Mise en scène** : placer les blocs du réacteur dans les débris, à moitié enterrés, mêlés à `steel_block`, `lead_block`, `reinforced_glass`, aux pierres `autunite`, au béton gris, aux `iron_bars` et aux `chain`, pour que la ruine ressemble au réacteur qui a explosé.

### Style et dégradation

- Construire **déjà en ruine** : murs effondrés, toits troués, poutres tordues. Le code ajoute ensuite une usure aléatoire par-dessus (processors), il ne crée pas la ruine.  
- Les processors agiront sur une **palette fixe**. Utiliser de préférence : `stone_bricks` (deviendront parfois `cracked_stone_bricks` ou gravats), `polished_andesite`, béton gris/noir, `iron_block`, `steel_block`, verre (`glass` / `reinforced_glass`, parfois retiré). Les blocs hors palette ne sont pas dégradés.  
- Ambiance brûlée : `blackstone`, `basalt`, `coal_block`, `tuff`, `cobweb`, `gravel` posé au sol. Pas de végétation vivante (ou `dead_bush` seulement).  
- La pièce peut être tournée et retournée au hasard : éviter les détails qui n'ont de sens que dans une orientation (texte sur panneaux, par ex.).

### Quantités et rendu

- Au moins **3 bâtiments centraux** (`core_a`, `core_b`, `core_c`) et **4 à 6 annexes** (bunker, tour de refroidissement effondrée, bureau, entrepôt, poste de garde…), plus 2 ou 3 petits débris.  
- Pour chaque `.nbt`, joindre : une capture d'écran, sa taille, le nombre de jigsaws et de coffres, et le **poids** souhaité (fréquence relative : une variante rare = poids faible).  
- Ne **pas** renommer un `.nbt` déjà livré sans prévenir : le pool le référence par son nom.