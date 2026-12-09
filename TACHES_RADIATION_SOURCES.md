# Sources et exposition aux radiations

Section 1.1 de la feuille de route. Branche : `wip`.

## Objectif

- Un nouveau bloc Radiation Source émet des radiations autour de lui.
- Chaque bloc de la zone reçoit une dose qui dépend de sa distance à la source : plus on est proche, plus la dose est élevée.
- Le joueur présent dans la zone reçoit l'effet Irradié, dont la puissance est proportionnelle à la dose reçue.

## Point de départ

Le prototype du commit `94c21e5` (`feat(radiation): add WIP radiation gas spreading prototype…`) est dans `content/radiation/gas/` :

| Classe | Rôle | État |
|---|---|---|
| `RadiationSourceBlock` | Bloc émetteur, force 1–15 réglable au clic droit | Fonctionne, mais il s'enregistre lui-même auprès du gestionnaire (code propre à ce bloc) |
| `RadiationCloud` | Propagation en largeur (BFS) dans l'air, dilution selon le volume et la distance | Fonctionne |
| `RadiationGasManager` | Un gestionnaire par dimension, mise à jour toutes les 20 ticks | Fonctionne, mais l'état n'existe qu'en mémoire et la concentration est stockée **dans les blocs de gaz** |
| `RadiationGasBlock` | Bloc de gaz visible, `CONCENTRATION` de 1 à 15 | Fonctionne, mais il est aujourd'hui obligatoire pour que le reste marche |
| `RadiationGasExposure` | Concentration → exposition 0–100 % → dose | **N'est appelé nulle part** ; lit la concentration dans le bloc de gaz |

## Décisions

| Sujet | Décision |
|---|---|
| Gaz visible ou invisible | **Les deux.** Invisible par défaut, avec des particules visibles. Une commande admin bascule en mode visible **uniquement pour le joueur qui l'exécute**. Le calcul (dose, propagation, effet) fonctionne de la même façon que le gaz soit visible ou non. |
| Où vit la concentration | Dans une carte `position → concentration` gardée en mémoire par le gestionnaire. **Aucun bloc posé dans le monde**, ni gaz ni bloc air custom : un bloc `air()` n'est pas rendu de façon fiable, et un vrai bloc coûte des paquets réseau, des mises à jour de blocs et des sauvegardes de chunk à chaque changement. |
| Persistance | `SavedData` (ou un autre système existant de Minecraft ou NeoForge). Il ne stocke **que les sources** (liées à un bloc et libres). Les nuages sont recalculés au chargement. |
| Qui émet en jeu | Déclaration « à la Create », dans `CNBlocks`, comme `.transform(displaySource(...))` ou `BlockStressValues.CAPACITIES.register(...)`. L'inscription auprès du gestionnaire se fait par `getTicker` (blocs avec block entity) ou par scheduled tick (blocs sans block entity). |
| Réacteur | Épicentre au centre du multibloc, émission vers l'extérieur avec un blindage. En temps normal : un peu de radiation à ~1 bloc autour, configurable. Vraie fuite uniquement quand il est proche de l'explosion. |
| Bloc Radiation Source | Bloc de debug, peut-être pas conservé. Pendant le dev : bloc avec item. À terme : accessible uniquement par commande, sans recette ni texture définitive. |
| Recette | Aucune recette prévue pour Radiation Source. |
| Textures | Gaz (et peut-être source) : faites par d'autres membres de l'équipe, pas dans cette tâche. On garde les textures provisoires en attendant. |
| Plusieurs sources sur une même zone | Deux modes, au choix dans la config : **la plus forte l'emporte** (pas d'addition) ou **cumul** (les contributions de chaque source s'additionnent en chaque point). |
| Mobs | **Affectés par le gaz par défaut**, comme les joueurs. L'option `gas_affects_mobs` réserve le gaz aux joueurs ; le tag `createnuclear:irradiated_immune` et `entity_blacklist` excluent des mobs au cas par cas (décidé à la tâche 2). |
| Particules (mode invisible) | Envoyées par le serveur au client (StoC), choix à confirmer avec la télémétrie. |
| Geiger | Réagit au gaz et aux biomes ou zones irradiés. Les items irradiés de l'inventaire ne le font pas crépiter par défaut (option de config pour l'activer). Ça ne change rien à l'effet Irradié des items. |
| Zones après explosion | Zone calculée (centre, rayon, force, date) sauvegardée, sans bloc posé. Le biome reste pour l'ambiance. |

## Tâches

### 1. Calcul de la dose reçue selon la distance à la source

- [x] **Sortir la concentration des blocs** : le gestionnaire garde la carte `position → concentration` ; c'est elle qui fait foi. Le gestionnaire ne pose plus aucun bloc de gaz dans le monde.
  - Fait avec une carte simple `position → valeur`. Le découpage par chunk ou par section est reporté à la tâche 6, s'il sert à l'envoi des faux blocs.
- [x] `SavedData` par dimension avec la liste des sources ; nuages recalculés au chargement du monde.
  - Le gestionnaire est lui-même le `SavedData`. Par source : position, force et `reach` (progression), pour que le nuage ne repousse pas depuis zéro au chargement.
  - Nuage en pause quand le chunk de la source est déchargé ; source retirée si son bloc a disparu (provisoire, remplacé par le registre de la tâche 5).
- [x] `RadiationGasExposure` lit cette carte, et non plus l'état du bloc sous l'entité.
  - Seuil `SATURATION` (100 % d'exposition) séparé du plafond d'affichage.
- [x] Commande de debug `/cn radiationGas [pos]` : concentration, niveau affiché, mode, exposition et dose. À ranger sous `/cn radiation ...` (tâche 6).
- [x] Vérifier la courbe de décroissance : aujourd'hui `RadiationCloud` divise par `1 + FALLOFF × distance`, puis `RadiationGasExposure` applique une courbe exponentielle (`CURVE = 4`).
  - Nuage sphérique : distance effective = vol d'oiseau + détour imposé par les murs (au lieu des pas du BFS, qui donnaient un losange). `MAX_CELLS` passé à 32 768 (~3× plus de blocs par source).
  - Commande `/cn radiationGas profile <force>` : concentration, exposition, dose et niveau de Radiation par distance. `RadiationCapability.getAmplifier` extrait pour partager la règle de niveau avec l'effet.
  - Les réglages sont reportés à la tâche 3 (voir ci-dessous).
- [x] Remplacer le budget de volume fixe (`VOLUME_PER_STRENGTH`, `MAX_VOLUME`) par une portée qui dépend de la force de la source.
  - Portée = force × `RANGE_PER_STRENGTH`, expansion de 1 bloc par mise à jour, fondu au bord de la portée. La dilution en pièce fermée est abandonnée : seule la distance compte.
- [x] **Combinaison des sources**, option de config (`gas_overlap_mode` : `max` ou `sum`) :
  - `max` : en chaque point, on garde la contribution la plus forte (comportement actuel de `RadiationGasManager`) ;
  - `sum` : en chaque point, on additionne la contribution de chaque source, calculée selon sa distance à ce point. Exemple : une zone de 10 × 10 avec une source dans chaque coin → le centre reçoit plus que la périphérie.
  - Le résultat dépend de la décroissance (`FALLOFF`) : plus elle est douce, plus le centre dépasse les zones proches des sources. À régler avec la télémétrie.
- [x] Stocker la concentration en décimal, sans la limite 1–15 actuelle (qui venait de la propriété du bloc de gaz) : sinon le mode `sum` sature vite. Ramener à 1–15 uniquement pour l'affichage (faux blocs, densité des particules).

### 2. Effet Irradié proportionnel à la dose

- [x] Ajouter la dose du gaz dans `RadiationCapability`, au calcul de `totalRaw` (vers la ligne 130) :
  `cap.getRadiation() + biome + contagion + dose du gaz`.
  - La résistance (`IRRADIATED_RESISTANCE`) et les paliers de config (`radiation_level_1..3`) s'appliquent alors automatiquement.
  - Fait par `getGasDose`. `enabled_item_radiation` coupe aussi le gaz : il sert d'interrupteur général.
- [x] Mobs : **affectés par défaut**. Option `gas_affects_mobs` (activée par défaut) pour réserver le gaz aux joueurs.
  - Exclusion au cas par cas : tag `createnuclear:irradiated_immune` (déjà vérifié par `canBeIrradiated`, vaut pour toutes les sources) ou `entity_blacklist`.
- [x] Incohérence à corriger : le commentaire de `RadiationGasExposure.MAX_DOSE` parle de « Radiation IV » au-dessus de `radiation_level_3`, alors que la config décrit `radiation_level_3` comme le seuil de Radiation III. Il faut aussi relever le maximum de la config (50), sinon une dose de 60 n'est pas réglable.
  - C'est le code qui faisait foi : les commentaires de la config avaient un cran de décalage et ont été alignés dessus (comportement inchangé). Maximum des seuils passé à 1000. Commentaire de `enabled_item_radiation` corrigé (interrupteur général, clé inchangée).

### 3. Équilibrer l'effet de radiation

But de la tâche : **collecter** toutes les informations utiles à l'équilibrage, sans corriger le gameplay pour l'instant. Les constats ci-dessous sont tranchés à la fin, à partir d'un rapport généré depuis les sessions de télémétrie.

- [ ] Ajouter un module de télémétrie pour les radiations : dose par source, par joueur, palier atteint, temps d'exposition.
  - [x] **Étape 1 – Module** `radiation` créé dans `content/radiation/telemetry/` (catégories `exposure` et `gas`), sur le modèle du réacteur. Aucune option ne modifie le gameplay.
  - [x] **Étape 2 – Exposition des entités** (`RadiationTelemetry`, appelé par `RadiationCapability.tickRadiation`) :
    - suivi « intelligent » : détail par entité (libellé anonyme `player_1`, `mob_1`, propre à la session, jamais écrit avec l'UUID) tant que le nombre d'entités suivies reste petit ; au-delà, seulement des compteurs agrégés (`all_players`, `all_mobs`) ;
    - métriques : ticks passés à chaque niveau (`ticks_radiation_N`), répartition de la dose de gaz, et pour les entités suivies la dose totale et son détail (items, biome, contagion, gaz, résistance) ;
    - événement `radiation level changed` à chaque changement de niveau (INFO pour une entité suivie, DEBUG sinon), avec le détail de la dose ;
    - limites séparées `detail_limit_players` / `detail_limit_mobs` (10 par défaut) : au premier test, 10 chauves-souris avaient pris toutes les places et le joueur n'était jamais suivi.
  - [x] **Étape 3 – Sources de gaz** (`GasTelemetry`, appelé par `RadiationGasManager`) :
    - événements : sources déjà présentes au démarrage de la session (`source present`), ajout, changement de force, retrait (`block_removed` ou `block_missing`), changement d'état du nuage (`GROWING`, `FULL`, `ENCLOSED`, `CAPPED` en WARN, `PAUSED`, `OFF`) ;
    - métriques par source (`strength`, `range`, `reach`, `cells`, `update_ms`) et par dimension (`sources`, `cells`, `max_concentration`, `update_ms`) ;
    - jauges écrites à chaque mise à jour du gaz : les mises à jour suivent l'heure de jeu (`gameTime % 20`), les relevés suivent le début de session, les deux ne tombent presque jamais sur le même tick.
  - [x] **Étape 4 – Contagion** (`ContagionTelemetry`, appelé par `RadiationCapability.applyContagion`) :
    - origine de chaque contagion (enum `ContagionOrigin` : entité, fluide d'uranium, feu de camp, ventilateur, fuite de tuyau), passée par les 5 appelants ; `VicinityEffect.onContaminate` reçoit aussi le porteur ;
    - épisodes : `contagion started` / `contagion ended` (dose, durée, porteur, nombre d'applications) ; les rafraîchissements sont seulement comptés (le feu de camp applique la contagion à chaque tick) ;
    - chaîne : une contagion transmise par une entité irradiée **uniquement** par sa contagion est `chained`, et sa génération vaut celle du porteur + 1 ;
    - métriques `contagion` : `applied_<origine>`, `started_<origine>`, `chained`, `generation`, `max_generation`, `episode_ticks` ;
    - télémétrie ignorée côté client (le ventilateur et le feu de camp tournent aussi côté client) ;
    - entités protégées (porteurs qui ne meurent pas) : `invulnerable=true` (`isInvulnerable`) et `affected_by_potions=false` (`isAffectedByPotions`, hors entité en train de mourir) sur les événements d'exposition et de contagion (préfixe `carrier_` pour le porteur), événement `protected entity irradiated` une fois par entité et par session, compteurs `ticks_invulnerable` / `ticks_not_affected_by_potions`. Observé seulement : ces entités ne sont pas exclues.
  - [x] **Bug corrigé : contagion à retardement.** Le fluide d'uranium, le feu de camp et le ventilateur appliquaient la contagion sans vérifier `canBeIrradiated`. Sur une entité protégée (tag `irradiated_immune`, `entity_blacklist`, résistance 100 %), elle restait stockée et figée (ses ticks ne baissent que dans `tickRadiation`), puis s'appliquait plus tard : armure retirée, liste noire modifiée. `applyContagion` fait maintenant la vérification pour les 5 appelants, avant `getData`.
  - [x] **Bug corrigé : faute de frappe dans `entity_blacklist`.** Le registre des types d'entités a une valeur par défaut : `get()` renvoyait `minecraft:pig` pour un identifiant inconnu. Une faute de frappe mettait donc les cochons sur la liste noire, sans message d'erreur, et l'entité visée restait irradiable. `getOptional` est utilisé à la place, et l'erreur « Unknown value in config » s'affiche.
  - [ ] **Étape 5 – Conséquences** : dégâts de radiation, morts par radiation, dose évitée grâce à la résistance.
    - Fermer l'épisode de contagion à la mort ou au déchargement de l'entité (`contagion ended`, raison `death` / `removed`) : aujourd'hui il reste ouvert dans la mémoire de la session.
  - [ ] **Étape 6 – Notes de réglage** : ce qui reste en constante (`GasTuning`) et ce qui passe en config serveur.
  - [ ] **Rapport** généré depuis les sessions de télémétrie, à la fin de la tâche.
- [ ] **Constat : coût du gaz pour le serveur.** Aux tests du 06/12 : un nuage de force 15 en plein air fait toujours **8 599 cellules** une fois plein (`FULL`). Il coûte de 6,5 à 14 ms par mise à jour selon la charge du serveur, pour exactement le même calcul. Avec deux sources, le p95 de la dimension monte à **28–33 ms en un seul tick** (budget : 50 ms). Le pic tombe sur un tick sur 20. Un nuage `FULL` refait chaque seconde exactement le même BFS : piste de cache (recalcul seulement si un bloc change ou si la force change), ou étalement des sources sur plusieurs ticks. À mesurer avec plusieurs sources avant de décider.
- [ ] **Constat du premier test : la contagion s'auto-entretient dans un groupe de mobs.** Une entité irradiée contamine ses voisines (dose 15 pendant 300 ticks, `RadiationEffect.onContaminate`) ; un groupe de chauves-souris proche d'une source restait en Radiation II par contagion mutuelle (contagion 15, gaz 0,7 à 7), et le joueur à côté passait en Radiation II surtout par contagion (dose de gaz 0,28). À trancher : contagion seulement à partir d'un certain niveau, dose plus faible que celle reçue, ou pas de contagion pour une contagion.
  - Confirmé au deuxième test (session de 484 ticks, une source de force 15) : ~50 mobs irradiés en moyenne (`ticks_radiation_2=24420` pour `all_mobs`), presque tous avec `contagion=15`. Le joueur est resté en Radiation II loin de la source (gaz 1,8, contagion 15). La contagion rend Radiation IV atteignable avec une seule source (gaz 37 + contagion 15 = 52 > 50) : 7 ticks-mob en IV.
  - Nuancé par la télémétrie de la contagion (session du 06/12, 3 088 ticks) : sur 923 contagions par une entité, **923 sont des débuts d'épisode** (aucun rafraîchissement), seulement 5 `chained`, génération maximale 2. Les 10 chauves-souris suivies disparaissent du log ~60 ticks après leur contamination, sans `contagion ended`. Hypothèse : **les chauves-souris meurent** (Radiation II = 2 dégâts toutes les 5 ticks, 6 PV) et sont remplacées par de nouvelles. Ce n'est pas une boucle entre les mêmes mobs mais un renouvellement continu. À confirmer avec les morts de l'étape 5.
- [ ] **Constat : la contagion du fluide d'uranium est aléatoire.** `CNFluids.handleFluidEffect` écoute `LivingVisibilityEvent`, qui ne se déclenche que lorsqu'un mob calcule la visibilité de l'entité, puis filtre sur `tickCount % 20`. Au test, un joueur immobile dans l'uranium n'a reçu que 3 applications en ~220 ticks (épisodes de 100 et 120 ticks, `applications=1` puis `2`) au lieu d'une toutes les 20 ticks. Le gel de l'azote liquide passe par le même événement. Bug existant, hors équilibrage : à corriger à part (par exemple avec `EntityTickEvent`).
- [ ] Régler `CURVE`, `MAX_DOSE`, `FALLOFF` et la vitesse d'expansion à partir des mesures en jeu.
- [ ] Exposer les valeurs d'équilibrage dans `CRadiation` (config serveur) plutôt qu'en constantes.
  - `CURVE`, `FALLOFF` et `RANGE_PER_STRENGTH` sont regroupés dès la fin de la tâche 1 dans l'enum `GasTuning` (réglages dev dans le code, pas de fichier de config) : un préréglage par constante, `ACTIVE` désigne celui utilisé. Ce qui doit être réglable par les admins de serveur passera en config ici.
- [ ] Points relevés par le profil (force 15) à l'étape 6, à trancher ici avec les retours des joueurs :
  - **Radiation I sur toute la portée** : toute dose > 0 donne `amplifier_level_0` (dose 0,16 à 15 blocs) : pas de zone « sans effet ». Faut-il en ajouter une (nouveau seuil) ? Touche aussi les items et les biomes.
    - Confirmé en jeu par la télémétrie : le joueur passe en Radiation I dès une dose de gaz de 0,05 en entrant dans le nuage.
  - **Radiation IV hors d'atteinte avec une seule source** : maximum 37 à 1 bloc (Radiation III) ; seul le mode `sum` atteint 60.
  - **Pente très raide** : 62 % d'exposition à 1 bloc, 14 % à 5 blocs, presque rien au-delà.

### 4. Résistance des blocs à la propagation (à discuter au moment du dev)

Aujourd'hui, `RadiationCloud.visit()` traite tout bloc autre que l'air ou le gaz comme un mur à 100 %. L'idée : chaque bloc a une résistance qui atténue ou bloque les radiations (plomb, béton, verre renforcé, eau…).

Pistes à trancher :

- [ ] **Data map NeoForge** (`DataMapType<Block, …>`, par exemple `data/createnuclear/data_maps/block/radiation_resistance.json`) :
  - modifiable par datapack ou KubeJS sans code ;
  - valeurs par bloc ou par tag ;
  - c'est la méthode recommandée sur NeoForge 1.21.
- [ ] **Tags de blocs** (par exemple `createnuclear:radiation_blocking`, `…_resistant`) : plus simple, mais seulement en paliers et sans valeur fine.
- [ ] **`RadiationRegistry`** : l'étendre aux blocs pour rester cohérent avec les items et les biomes. Pas de `@Deprecated` : on change l'API directement.
- [ ] **Valeur par défaut** pour un bloc non listé : opaque = bloquant ? On pourrait la déduire de la résistance aux explosions.
- [ ] **Modèle d'atténuation** :
  - coût de distance ajouté dans le BFS, du type Dijkstra (un bloc résistant « compte » pour plusieurs blocs) ;
  - ou multiplicateur sur la concentration ;
  - ou traversée possible des blocs solides au-dessus d'un seuil de dose.
- [ ] **Coût en performances** : lire la data map pour chaque bloc visité, jusqu'à 4096 blocs toutes les 20 ticks par source.

### 5. Déclaration des émetteurs (« qui émet quoi »)

Même principe que `ItemRodTypesValue` ou `BlockStressValues`, avec le `SimpleRegistry` de Create déjà utilisé dans le projet.

- [ ] Créer `api/radiation/RadiationEmitters` avec `SimpleRegistry<Block, RadiationEmitter>`.
- [ ] Interface `RadiationEmitter` :
  - `int getStrength(ServerLevel, BlockPos, BlockState)` : force actuelle, 0 = n'émet pas ;
  - `BlockPos getEpicenter(...)` : point qui sert au calcul des distances, par défaut la position du bloc ;
  - points de départ du nuage : par défaut les voisins du bloc ; pour un multibloc, les blocs d'air collés à l'extérieur de la structure ;
  - atténuation (blindage) : par défaut aucune.
- [ ] Le BFS de `RadiationCloud` part des points de départ, avec comme distance initiale leur distance à l'épicentre : la décroissance continue naturellement depuis le centre.
- [ ] Ajouter un transform pour `CNBlocks`, par exemple :
  - `.transform(radiationEmitter(15))` pour une force fixe ;
  - `.transform(radiationEmitter(MonEmetteur::new))` pour une force calculée.
- [ ] `RadiationSourceBlock` passe par ce registre au lieu de s'enregistrer lui-même : sa force vient de sa propriété `STRENGTH`.
- [ ] Avant la sortie : retirer `RADIATION_SOURCE` de l'onglet créatif ; il reste utilisable par `/setblock` et `/give`.
- [ ] **Repérage des émetteurs dans le monde** : le registre dit *quel* bloc émet, la position est signalée par le bloc lui-même. Le gestionnaire garde la liste dans le `SavedData` et vérifie à chaque mise à jour que le bloc est toujours là.
  - Bloc avec block entity : inscription dans le tick (`getTicker`). Cas du réacteur : le tick du contrôleur existe déjà.
  - Bloc sans block entity : scheduled tick qui se replanifie (sauvegardé avec le chunk), comme le fait déjà `RadiationSourceBlock`.
  - À éviter pour des blocs très nombreux (minerais) : un scheduled tick par bloc coûterait trop cher. Les minerais ne sont probablement pas des sources de gaz.

#### Cas du réacteur multibloc

- [ ] **Seul `REACTOR_CONTROLLER` est déclaré émetteur.** Les casings, frames et entrées/sorties ne le sont pas : le contrôleur représente tout le réacteur.
- [ ] **Épicentre** : le centre du multibloc. **Points de départ** : les blocs d'air collés à l'extérieur de la structure (limites déjà connues, cf. `multiblockBounds` dans `ReactorMeltdownExecutor`).
- [ ] Son `RadiationEmitter` lit `ReactorControllerBlockEntity` :
  - `isAssembled() == false` → force 0 ;
  - **fonctionnement normal** → faible radiation, portée ~1 bloc autour de la structure ;
  - **proche de l'explosion** → vraie fuite, force et portée qui montent avec la surchauffe (`DefaultOverheatController.getOverHeat()`).
- [ ] Config serveur (`CRadiation`) : dose et portée en fonctionnement normal, seuil de surchauffe à partir duquel le réacteur fuit, force maximale de la fuite.
- [ ] Le réacteur **ne dépend pas** de la tâche 4 : son blindage est défini par son émetteur, pas par la résistance de ses blocs. Limite acceptée : casser un casing ne crée pas de fuite localisée (de toute façon, ça désassemble le réacteur).

#### Zones irradiées après une explosion (décidé : piste B)

Aujourd'hui, l'explosion change le biome en `Irradiated Land` (`BiomeIrradiationService.circularArea`), les chunks touchés sont gardés dans `PersistentIrradiatedZones`, et la radiation vient de la valeur du biome : la même partout dans la zone.

Le but : une radiation qui varie dans la zone, et une zone qui peut grandir ou rétrécir avec le temps.

Piste écartée : un bloc air custom posé dans le biome. Une explosion couvre des centaines de blocs de rayon, donc des millions de blocs d'air à remplacer, et chaque changement serait envoyé à tous les joueurs.

- [ ] Source « zone » stockée dans le `SavedData` : centre, rayon, force, date de l'explosion. Aucun bloc posé. `PersistentIrradiatedZones` existe déjà et peut porter ces données.
- [ ] `ReactorMeltdownExecutor.triggerExplosion` crée cette zone, en plus du changement de biome.
- [ ] La dose en un point se calcule directement à partir de la distance au centre, sans propagation.
- [ ] Évolution dans le temps (la zone grandit ou rétrécit, sa force baisse) calculée à partir de l'heure de jeu, pour qu'elle avance même quand les chunks sont déchargés. Paramètres dans la config.
- [ ] Le biome reste pour l'ambiance (couleurs, mobs) ; la dose vient de la zone et n'est plus uniforme. Vérifier qu'elle ne s'additionne pas en double avec la valeur radiation du biome `Irradiated Land` dans `RadiationRegistry`.
- [ ] Les zones participent aux deux modes de combinaison (`max` / `sum`) comme les autres sources.
- [ ] Restauration du biome (`BiomeIrradiationService.restoreArea`) : elle retire le chunk de `PersistentIrradiatedZones`. La zone doit être retirée pour ce chunk en même temps, et ne réapparaître qu'avec une nouvelle explosion ou une source de radiation.

### 6. Affichage : invisible par défaut, mode visible au choix

- [ ] Mode invisible (par défaut) : aucun bloc de gaz posé, seulement des particules dont la densité suit la concentration.
  - Existe déjà en version provisoire : `RadiationGasManager.DEBUG_PARTICLES` (`sendParticles` à chaque mise à jour).
  - Envoyées par le serveur au client (StoC), par exemple avec `ServerLevel.sendParticles`.
  - Mesurer le trafic réseau avec la télémétrie ; si c'est trop lourd, passer à une synchronisation des concentrations proches du joueur, avec des particules générées par le client.
- [ ] Commande admin `/cn radiation visible on|off`, sous la commande `/cn` qui existe déjà pour la télémétrie. Elle n'agit que pour le joueur qui l'exécute.
- [ ] Mode visible : le serveur envoie à ce joueur seulement des **faux blocs** (`ClientboundBlockUpdatePacket` avec `RadiationGasBlock`). Le monde n'est pas modifié et les autres joueurs ne voient rien.
  - Renvoyer les faux blocs à chaque mise à jour (20 ticks) : un rechargement de chunk côté client les efface.
  - Au passage en mode invisible, ou à la déconnexion, renvoyer le vrai état des blocs (l'air).
- [ ] **Commande `/cn radiationInfo <cibles>`** (outil pour retrouver l'entité qui contamine un joueur, par exemple `@e[distance=..12]`), à ranger sous `/cn radiation info` avec `/cn radiationGas` :
  - **Bug** : `target.getData(...)` crée l'attachement `RADIATION` sur chaque entité ciblée, y compris les tableaux, cadres, porte-armures et objets au sol, et il est ensuite sauvegardé avec elle. Après un `@e`, toutes ces entités ont des « données de radiation » à zéro (origine possible de la rumeur « la radiation est stockée dans les tableaux »). Utiliser `getExistingData` / `hasData` et afficher « aucune donnée ».
  - **Il manque ce qui identifie un porteur** : l'effet Radiation (niveau, durée restante), la position, la dose de gaz, la résistance, et l'état de protection (`isInvulnerable`, `isAffectedByPotions`). Aujourd'hui, un mob irradié par le biome ou le gaz affiche zéro partout alors qu'il contamine ses voisins.
  - **Filtre** : option pour n'afficher que les entités irradiées ou en contagion ; avec `@e`, la commande liste tout le monde.
- [ ] `RadiationGasBlock` ne sert plus qu'au rendu des faux blocs. Son `randomTick` de nettoyage peut être retiré, mais à garder tant que des mondes de test contiennent encore du gaz posé par le prototype.

### 7. Son du compteur Geiger

Les sons existent déjà dans `CNSoundEvents` (`GEIGER_LOW`, `GEIGER_MEDIUM`, `GEIGER_HIGH`), mais ils ne sont joués nulle part.

- [ ] Le joueur entend un crépitement qui dépend de son exposition. L'exposition prend déjà en compte à la fois la distance à la source et sa force : pas besoin de calcul séparé.
  - Palier de son (`low` / `medium` / `high`) selon le pourcentage d'exposition.
  - Fréquence des crépitements qui augmente avec l'exposition, à l'intérieur d'un palier.
  - Silence quand l'exposition est nulle.
- [ ] Sources prises en compte : le gaz et les biomes ou zones irradiés. Les items irradiés de l'inventaire ne font **pas** crépiter le Geiger par défaut ; l'option `geiger_counts_items` permet de l'activer. Ça ne concerne que le son : les items continuent de donner l'effet Irradié comme aujourd'hui.
- [ ] Jouer le son **côté client**, à partir de l'exposition synchronisée avec le joueur (l'attachment `RADIATION` est déjà synchronisé par `player.syncData`), plutôt qu'un paquet son envoyé par le serveur à chaque crépitement.
- [ ] Config serveur (`CRadiation`) :
  - `geiger_enabled` : active ou désactive le son ;
  - `geiger_requires_item` : si activé, le son n'est joué que si le joueur a un objet détecteur dans son inventaire ;
  - seuils d'exposition des paliers `low`, `medium`, `high`.
- [ ] **Objet détecteur facile à configurer** : un tag d'items, par exemple `createnuclear:geiger_detectors`. Il suffit d'ajouter l'objet spécial au tag quand il existera ; un datapack ou KubeJS peut aussi y mettre n'importe quel item.
  - `geiger_requires_item` est **désactivé par défaut** pour l'instant : tant que l'objet spécial n'existe pas, le tag est vide et personne n'entendrait le son. À activer quand l'objet sera ajouté au tag.
- [ ] Config client : volume du Geiger, séparé des autres sons.

### 8. API publique pour les autres mods et addons

But : qu'un autre mod ou un addon puisse **lire, produire et réagir** à la radiation de Create Nuclear sans mixin ni accès aux classes de `content/`. Tout ce qui est public vit dans `api/radiation/`, avec une javadoc complète.

Existe déjà :
- `IRadiationSource` (radiation d'un item) et `RadiationRegistry` (valeurs par item, tag d'items et biome) ;
- l'attribut `IRRADIATED_RESISTANCE` (protection de 0 à 1), le tag d'entités `createnuclear:irradiated_immune` et `entity_blacklist` en config.

À ajouter :
- [ ] **Lecture** : une façade (par exemple `RadiationApi`) pour connaître la concentration et la dose de gaz à une position, la dose d'une entité avec son détail (items, biome, contagion, gaz, résistance), son niveau de Radiation, et si elle peut être irradiée (`canBeIrradiated`).
- [ ] **Produire de la radiation** :
  - appliquer une contagion avec une origine propre au mod appelant : `applyContagion` est aujourd'hui dans `content/`, et l'enum `ContagionOrigin` est fermé. Choix retenu :
    - interface `IContagionOrigin` dans `api/radiation/`, avec une seule méthode `ResourceLocation id()` (par exemple `createnuclear:campfire`) ;
    - l'enum `ContagionOrigin` reste et implémente l'interface : les 5 appelants ne changent pas, seul le type du paramètre de `applyContagion` change ;
    - un addon peut faire son propre enum qui implémente l'interface, ou utiliser `IContagionOrigin.of(id)`, qui renvoie un `record` fourni par l'API ;
    - comparer les origines avec `id()`, jamais avec `==` (un enum et un `record` qui ont le même id ne sont pas égaux) : à écrire dans la javadoc. Seul le code interne peut tester `origin == ContagionOrigin.ENTITY`, la seule origine qui a une logique à part (porteur, `chained`, génération) ;
    - télémétrie : `ContagionTelemetry` indexe ses compteurs par `ordinal()` et parcourt `ContagionOrigin.values()`, ce qui ne marche plus avec des origines venant d'autres mods. Passer à une `Map<ResourceLocation, …>` remplie au premier usage, avec des clés de métriques construites depuis l'id (`applied_campfire`, `applied_<mod>_<origine>` pour un addon) ;
    - écartés : un `ResourceLocation` nu (on pourrait passer n'importe quel identifiant par erreur), un `record` seul (un addon ne pourrait pas faire son propre enum), un registre NeoForge (trop lourd pour une simple étiquette ; si un jour l'origine est sauvegardée avec l'entité, sauvegarder son `id()` suffit) ;
  - fournisseurs de dose par tick (registre de `RadiationDoseProvider`) : zones, équipements, effets d'un addon, ajoutés à `totalRaw` comme les autres sources ;
  - sources de gaz : passer par le registre `RadiationEmitters` de la tâche 5 pour les blocs, et une méthode pour déclarer une source libre (sans bloc).
- [ ] **Protection** : fournisseurs de résistance (Curios, effets, armures d'autres mods) en plus de l'attribut, et immunité par tag ou par prédicat.
- [ ] **Événements NeoForge** sur le bus du jeu, pour réagir sans mixin :
  - changement de niveau de Radiation d'une entité ;
  - contagion, annulable, avec dose et durée modifiables ;
  - dégâts de radiation (montant modifiable) et mort par radiation.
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
- [ ] **Stabilité** : à faire une fois l'équilibrage (tâche 3) et les émetteurs (tâche 5) stabilisés, pour ne pas publier une API qui change aussitôt. Ajouter un exemple d'utilisation dans la documentation.

## Évolution envisagée : niveau de radiation par chunk

Hors section 1.1 : à traiter comme une étape séparée de la feuille de route. Inspiré du système d'aura de Nature's Aura (niveau par chunk qui se diffuse et déclenche des effets selon des seuils). La zone de la piste B (tâche 5) resterait l'état de départ après une explosion ; le niveau par chunk prendrait ensuite le relais pour son évolution.

### Principe

- Chaque chunk a un niveau de radiation de 0 à 100 %, sauvegardé avec le chunk (data attachment NeoForge sur le chunk).
- Une explosion ne fait plus passer tout son rayon de 0 à 100 % : niveau élevé au centre, qui baisse vers les bords.
- Avec le temps, le niveau se **diffuse** vers les chunks voisins (propagation douce du biome) et **décroît** lentement.
- Les sources (réacteur qui fuit, gaz) font monter le niveau des chunks autour d'elles : le gaz est la radiation immédiate, le niveau du chunk sa trace durable.
- Restauration : supprimer le chunk de la zone remet son niveau à zéro. Il ne remonte qu'avec une explosion ou une source.

### Effets par seuils (valeurs dans la config)

- Au-dessus d'un premier seuil : les végétaux se transforment petit à petit en version irradiée. **En attente** : les modèles et textures des végétaux irradiés n'existent pas encore et seront faits par d'autres membres de l'équipe.
- Au-dessus d'un deuxième seuil : le biome passe en `Irradiated Land`. Conversion par cellule de biome (4 × 4 × 4 blocs) avec une probabilité qui dépend du niveau, pour un bord irrégulier plutôt qu'un cercle parfait.
- Au-dessus d'un troisième seuil (~80 %) : effets spéciaux (particules, mobs irradiés…), à définir.

### Dose

- Le niveau du chunk s'ajoute aux autres sources de radiation (selon le mode `max` / `sum`).
- Lissé entre les chunks voisins pour éviter une marche brutale tous les 16 blocs.
- Ne pas compter en double avec la valeur radiation du biome `Irradiated Land` dans `RadiationRegistry`.

### Difficultés

- **Chunks déchargés** : ils n'évoluent pas. Au chargement, rattraper le temps écoulé (décroissance, diffusion) à partir de l'heure de jeu sauvegardée.
- **Diffusion vers un voisin non chargé** : l'ignorer, ou la reporter jusqu'à son chargement.
- **Coût** : mise à jour par tick aléatoire ou par intervalle, à mesurer avec la télémétrie.
