# Licensing notice

This mod combines work from four projects under different licenses. The combined work is distributed under the **GNU Affero General Public License v3.0** (see `LICENSE`).

| Part | Source | Copyright | License |
|---|---|---|---|
| Terrain generation (`dev.worldgen.tectonic`, `common/`) | [Tectonic](https://github.com/Apollounknowndev/tectonic) | Copyright (c) 2024 Apollo | MIT (see `license.txt`) |
| World wrapping (`com.fexl.circumnavigate`, Circumnavigate assets, mixins, access transformer and shader pack) | [Circumnavigate](https://github.com/FamroFexl/Circumnavigate) | Famro Fexl, Skidam | AGPL-3.0-only (see `LICENSE`) |
| Biome enhancements (`resourcepacks/tectonic/data/arboria/`, `data/minecraft/worldgen/biome/`, `data/minecraft/worldgen/template_pool/village/`) | Arboria datapack v1.1.5 | See `licenses/arboria-MIT.txt` | MIT (see `licenses/arboria-MIT.txt`) |
| Road generation (`net.shiroha233.roadweaver`, `assets/roadweaver/`, `data/roadweaver/`, `roadweaver.mixins.json`) | [RoadWeaver](https://github.com/shiroha-233/RoadWeaver) 2.3.2 (branch `1.21.1-Architectury`, commit `2162847a`) | Copyright (c) 2025 shiroha-233 | MIT (see `licenses/roadweaver-MIT.txt`) |

Circumnavigate was ported from Fabric to NeoForge for this merge. Files taken from it keep their `SPDX-License-Identifier: AGPL-3.0-only` headers. The MIT notice for Tectonic's code is kept in `license.txt`, and the MIT notice for Arboria's data in `licenses/arboria-MIT.txt`, as that license requires. Arboria's data was merged unchanged into Tectonic's built-in data pack.

RoadWeaver was merged from its NeoForge and common source sets. Its Architectury `@ExpectPlatform` bridges now call the NeoForge implementations directly, and it starts from GRANDEUR's main mod class instead of being its own mod. It keeps its `roadweaver` namespace for registry entries, data, assets and its config folder. GRANDEUR-specific changes are marked `GRANDEUR:` in the source. RoadWeaver includes code adapted from Countered's settlement-roads-new (CC0 1.0) and acknowledges RoadArchitect; see `licenses/roadweaver-NOTICE.txt`. The release jar also bundles the LWJGL OpenCL binding (BSD-3-Clause, see `licenses/lwjgl-BSD-3-Clause.txt`; relocated to `net.shiroha233.roadweaver.shaded.lwjgl.opencl`) and Cloth Config (LGPL-3.0, as an unmodified jar-in-jar).

Because the combined mod is AGPL-3.0, anyone you distribute it to (including players of a server running it) must be able to get its complete corresponding source code.
