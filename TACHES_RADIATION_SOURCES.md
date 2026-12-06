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
| Mobs | Rien de spécifique pour l'instant. Le système doit être configurable ou extensible pour les ajouter le jour où leur développement commence. |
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

- [ ] Ajouter un module de télémétrie pour les radiations : dose par source, par joueur, palier atteint, temps d'exposition.
  - Module `radiation` créé dans `content/radiation/telemetry/` (catégories `exposure` et `gas`), sur le modèle du réacteur.
  - Suivi « intelligent » : détail par entité (libellé anonyme `player_1`, `mob_1`, propre à la session) tant que le nombre d'entités suivies reste petit ; au-delà, seulement des compteurs agrégés (ticks passés à chaque niveau).
  - Limites séparées `detail_limit_players` / `detail_limit_mobs` : au premier test, 10 chauves-souris avaient pris toutes les places et le joueur n'était jamais suivi.
  - Sources de gaz (`GasTelemetry`) : sources présentes au démarrage, ajout, force, retrait, état du nuage (`GROWING`, `FULL`, `ENCLOSED`, `CAPPED`, `PAUSED`) ; métriques par source et par dimension, dont le coût `update_ms`.
- [ ] **Constat : coût du gaz pour le serveur.** Au test du 06/12 : ~7,4 ms par mise à jour pour une source de force 15 déjà pleine (`FULL`, ~8 600 cellules), jusqu'à 14 ms pour l'autre, et jusqu'à **33 ms en un seul tick** pour deux sources (budget : 50 ms). Le pic tombe sur un tick sur 20. Un nuage `FULL` refait chaque seconde exactement le même BFS : piste de cache (recalcul seulement si un bloc change ou si la force change), ou étalement des sources sur plusieurs ticks. À mesurer avec plusieurs sources avant de décider.
- [ ] **Constat du premier test : la contagion s'auto-entretient dans un groupe de mobs.** Une entité irradiée contamine ses voisines (dose 15 pendant 300 ticks, `RadiationEffect.onContaminate`) ; un groupe de chauves-souris proche d'une source restait en Radiation II par contagion mutuelle (contagion 15, gaz 0,7 à 7), et le joueur à côté passait en Radiation II surtout par contagion (dose de gaz 0,28). À trancher : contagion seulement à partir d'un certain niveau, dose plus faible que celle reçue, ou pas de contagion pour une contagion.
  - Confirmé au deuxième test (session de 484 ticks, une source de force 15) : ~50 mobs irradiés en moyenne (`ticks_radiation_2=24420` pour `all_mobs`), presque tous avec `contagion=15`. Le joueur est resté en Radiation II loin de la source (gaz 1,8, contagion 15). La contagion rend Radiation IV atteignable avec une seule source (gaz 37 + contagion 15 = 52 > 50) : 7 ticks-mob en IV.
- [ ] Régler `CURVE`, `MAX_DOSE`, `FALLOFF` et la vitesse d'expansion à partir des mesures en jeu.
- [ ] Exposer les valeurs d'équilibrage dans `CRadiation` (config serveur) plutôt qu'en constantes.
  - `CURVE`, `FALLOFF` et `RANGE_PER_STRENGTH` sont regroupés dès la fin de la tâche 1 dans l'enum `GasTuning` (réglages dev dans le code, pas de fichier de config) : un préréglage par constante, `ACTIVE` désigne celui utilisé. Ce qui doit être réglable par les admins de serveur passera en config ici.
- [ ] Points relevés par le profil (force 15) à l'étape 6, à trancher ici avec les retours des joueurs :
  - **Radiation I sur toute la portée** : toute dose > 0 donne `amplifier_level_0` (dose 0,16 à 15 blocs) : pas de zone « sans effet ». Faut-il en ajouter une (nouveau seuil) ? Touche aussi les items et les biomes.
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
