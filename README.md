<p align="center">
  <img src="docs/assets/prism-native-banner.png" alt="Prism Native — Native Switch &amp; Switch 2 Runtime for Android" width="100%" />
</p>

<p align="center">
  <a href="https://github.com/1738cordless/Prism-Native/releases"><img src="https://img.shields.io/badge/release-v0.4.21-1892DD?style=flat-square" alt="Release v0.4.21" /></a>
  <img src="https://img.shields.io/badge/Android-12%2B%20(arm64--v8a)-2B2E35?style=flat-square" alt="Android 12+ arm64-v8a" />
  <a href="SUPPORTED_GAMES.md"><img src="https://img.shields.io/badge/supported%20games-319%20(266%20S1%20%2B%2053%20S2)-00A89D?style=flat-square" alt="Supported Games" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-GPL--3.0--or--later-4A5568?style=flat-square" alt="License GPL-3.0-or-later" /></a>
</p>

<p align="center">
  <a href="#what-it-is">What It Is</a> &nbsp;·&nbsp;
  <a href="#what-prism-native-changes--adds">What's Changed</a> &nbsp;·&nbsp;
  <a href="#supported-games">Supported Games</a> &nbsp;·&nbsp;
  <a href="#getting-started">Getting Started</a> &nbsp;·&nbsp;
  <a href="#faq">FAQ</a> &nbsp;·&nbsp;
  <a href="#credits--license">Credits</a>
</p>

> [!NOTE]
> Prism Native is an unofficial, independent, open-source project and is **not** affiliated with or endorsed by Nintendo. This repository and its releases contain **no** Nintendo code, encryption keys, system firmware, game ROMs, or shader libraries. Prism Native is built strictly to run **legally dumped backups of games you own**, dumped from your own console. Do not share game files, keys, built packs, or shader libraries.

---

## What It Is

**Prism Native** Combines the work from Cherry Native, Peanuts Native, Polar, and Eden Duo. **Prism Native** turns legally dumped backups of **Switch** and **Switch 2** games you own into native Android runs on your phone or handheld. It is **not** a CPU emulator: the game's own ARM64 code runs directly on your device's CPU, Prism Native supplies compatible Horizon system services, graphics calls are replayed on Vulkan, and shaders are translated on-device to SPIR-V and cached for subsequent launches.

Prism Native combines the unified Switch 1 host, on-device packer, ZeroFG frame generation, and dual-screen companion runtime from **Peanuts Native**, engine fixes and additional 64-bit profiles from **Polar**, and the dual-engine Switch 2 runtime and on-demand `LayerService` shader layer from **Cherry Native** — wrapped in a clean, controller-first console Home UI with built-in GitHub updates.

---

## Highlights

- **Unified Switch 1 &amp; Switch 2 Runtime** — Ships profiles for **266 Switch titles** on `libnxhost.so` and **53 Switch 2 titles** on a single bundled `libnxhost_s2.so` host (with `LayerService` on-demand shader translation for titles without static shader maps).
- **Separate Gen 1 &amp; Gen 2 Library Folders** — First-run setup and **Settings › Library › Folders** keep **Gen 1 Games** (`01…` original console backups) and **Gen 2 Games** (`04…` next-gen backups) in separate configurable folders by default, alongside optional Updates &amp; DLC, Build, Saves, and Frontend folders.
- **Controller-First Console Home UI** — Square cover carousel with smooth marquee titles, 6-column All Software grid, Supported Software catalog with per-platform filtering and full gamepad navigation, Dark / Light / OLED / Game Art themes, original redesigned icons (**Prism Online**, News, Supported Software, Build Queue, Controllers, Settings, Sleep), minimal synthesized UI sounds, **M PLUS 2** typography, and full Switch button layout support.
- **Frame Generation &amp; GPU Drivers** — Built-in **ZeroFG 1.3.0** (works out of the box), **Lossless Scaling (LSFG)**, FidelityFX FSR upscaling, custom Turnip GPU driver loading (`libadrenotools`), and per-game Switch 2 display mode / render scale options.
- **On-Device Artwork Caching** — Automatically fetches and caches covers and wide 16:9 background banners locally for all **319 supported titles** with zero copyrighted box art committed in this repository.
- **Built-In GitHub Updater** — Configured for `1738cordless/Prism-Native` under **Settings › App › Updates**. Verifies package ID, signing certificate, and SHA-256 digest before installing updates seamlessly in-place.
- **Dual-Screen Companions, amiibo &amp; Frontends** — Supports dual-screen handheld companions (such as AYN Thor), local amiibo `.bin` files, Atmosphere-format cheats &amp; mods, console firmware &amp; Mii profile avatars, and external frontends (iiSU, ES-DE, Cocoon).

---

## What Prism Native Changes &amp; Adds

| Area | Summary |
| :--- | :--- |
| **Brand &amp; Clean UI Assets** |Redisigned Prism Home Layout and in game menu along with dual screen scraped metadata|
| **Switch 2 Dual-Engine Support** | Bundled `libnxhost_s2.so` + `libdmsh_xlate_s2.so` + `libdmspvopt.so` + `LayerService` on-demand shader compiler, `SW2` library badges, Switch 2 filters, per-game Switch 2 render settings, and separate Gen 1 / Gen 2 folder setup. |
| **Peanuts Native 0.2.3 &amp; ZeroFG 1.3.0** | ZeroFG 1.3.0 frame generation, modular NVN replay refactor, Turnip `VkDriverId 18` detection, fullscreen companion display, collection save fixes, and improved controller/dialog focus handling. |
| **Polar Engine Fixes &amp; Profiles** | Five Hagi guest Vulkan SPIR-V patchers, Galaxy 1/2 audio watchdog &amp; Vulkan 1.1 floor, primitive restart index rewrite, and 39 additional 64-bit Switch 1 profiles (221 → 260). |
| **Profile Editor &amp; Catalog Art** | Clean User Profile editor (72 solid colors + console firmware icons + custom Miis, no bundled copyrighted images) and `CatalogArt` disk-cached runtime artwork for all 318 supported titles. |
| **In-App GitHub Updater** | Pre-configured for `1738cordless/Prism-Native` with package, certificate, and SHA-256 verification for in-place updates over prior builds (`dev.nxnative.android.onyx`). |

---

## Supported Games

Prism Native ships verified profiles for **319 games** (**266 Switch** + **53 Switch 2**).

> **Switch 2 note:** Titles marked **Pre-mapped + On-demand** have pre-mapped shader lists plus on-demand fallback; titles marked **Live Shader Layer** compile shaders automatically in the background via `LayerService` during play and are still experimental on Android (many Switch 2 titles require 12 GB+ RAM).

**Browse the dedicated tab:** **[`SUPPORTED_GAMES.md` — Full 319-Title Supported Games List](SUPPORTED_GAMES.md)**

<details>
<summary><strong>Switch 2 Supported Titles (53)</strong> â€” click to expand</summary>

| Title | Title ID | Required Update | Shader Pipeline |
| :--- | :--- | :--- | :--- |
| Animal Crossing: New Horizons – Nintendo Switch 2 Edition | `04006F8002326000` | Base game (v0) | Live Shader Layer |
| Bravely Default Flying Fairy HD Remaster | `0400DC401FCE6000` | ? (v131072) | Live Shader Layer |
| Cyberpunk 2077 | `0400DDB020648000` | v262144 (v262144) | Live Shader Layer |
| DELTARUNE | `0400303021AAC000` | v655360 (v655360) | Live Shader Layer |
| Devil May Cry 5 | `0400CA902660C000` | Base game (v0) | Live Shader Layer |
| Donkey Kong Bananza | `040074A01BF12000` | v458752 (v458752) | Pre-mapped + On-demand |
| eFootball Kick-Off! | `0400984020BE8000` | Base game (v0) | Live Shader Layer |
| ELDEN RING Tarnished Edition | `0400F5802371E000` | Base game (v0) | Live Shader Layer |
| Fast Fusion | `040041E0212AE000` | v262144 (v262144) | Pre-mapped + On-demand |
| Fire Emblem Fortune's Weave | `04007EF01F8AE000` | v131072 (v131072) | Pre-mapped + On-demand |
| Hogwarts Legacy | `04009570209F8000` | Base game (v0) | Live Shader Layer |
| Hollow Knight: Silksong – Nintendo Switch 2 Edition | `040013C00E930000` | Base game (v0) | Live Shader Layer |
| Hyrule Warriors: Age of Imprisonment | `04003F40232DE000` | v196608 (v196608) | Pre-mapped + On-demand |
| Kirby Air Riders | `040077201BE50000` | 1.3.3 (v458752) | Pre-mapped + On-demand |
| Kirby and the Forgotten Land - Nintendo Switch 2 Edition | `04004D300C5AE001` | 1.1.0 (v65536) | Pre-mapped + On-demand |
| Kunitsu-Gami: Path of the Goddess | `04000470212CE000` | Base game (v0) | Live Shader Layer |
| Mario Kart 8 Deluxe | `0400152000022000` | Base game (v0) | Live Shader Layer |
| Mario Kart World | `0400C3F00006E000` | Base game (v0) | Pre-mapped + On-demand |
| Mario Tennis Fever | `0400D4201C6EA000` | v327680 (v327680) | Pre-mapped + On-demand |
| Nintendo Switch 2 Welcome Tour | `040057C02159A000` | v262144 (v262144) | Pre-mapped + On-demand |
| Nintendo Switch Sports Resort | `04008E001F098000` | ? (v65536) | Pre-mapped + On-demand |
| Orbitals | `040032B023CA4000` | 1.1.2.0 (v327680) | Pre-mapped + On-demand |
| Overcooked! 2 - Nintendo Switch 2 Edition | `04006FD0080B2001` | Base game (v0) | Pre-mapped + On-demand |
| Persona 3 Reload | `040091C0232EE000` | v262144 (v262144) | Live Shader Layer |
| Pikmin 4 – Nintendo Switch 2 Edition | `0400B7C00933A000` | Base game (v0) | Live Shader Layer |
| Pokemon Pokopia | `0400A3A01EE4C000` | v655360 (v655360) | Pre-mapped + On-demand |
| Pokémon Legends: Z-A – Nintendo Switch 2 Edition | `0400F43008C44001` | Base game (v0) | Live Shader Layer |
| Pokémon Scarlet – Nintendo Switch 2 Edition | `0400A3D008C5C000` | Base game (v0) | Live Shader Layer |
| PRAGMATA | `0400C76024710000` | v196608 (v196608) | Pre-mapped + On-demand |
| Red Dead Redemption: Nintendo Switch 2 Edition | `040000B0196AA000` | v458752 (v458752) | Live Shader Layer |
| Resident Evil 4 | `0400569027BF4000` | v131072 (v131072) | Pre-mapped + On-demand |
| Resident Evil 7 Biohazard Gold Edition | `0400101024F7A000` | Base game (v0) | Live Shader Layer |
| Resident Evil Requiem | `0400A58024718000` | Base game (v0) | Live Shader Layer |
| Sonic Frontiers Definitive Edition | `0400921025B32000` | 1.0.0 (v65536) | Pre-mapped + On-demand |
| Splatoon Raiders | `0400380020056000` | v65536 (v65536) | Pre-mapped + On-demand |
| Star Fox | `0400E88025B1A000` | v131072 (v131072) | Pre-mapped + On-demand |
| Stellar Blade Complete Edition | `0400341027E14000` | Base game (v0) | Live Shader Layer |
| Super Mario Bros. Wonder - Nintendo Switch 2 Edition | `040015100B514001` | Base game (v0) | Pre-mapped + On-demand |
| Super Mario Odyssey - Nintendo Switch 2 Edition | `0400000000010000` | Base game (v0) | Pre-mapped + On-demand |
| Super Mario Party Jamboree - Nintendo Switch 2 Edition + Jamboree TV | `0400965017338001` | 2.3.0 (v458752) | Pre-mapped + On-demand |
| The Adventures of Elliot: The Millennium Tales | `0400B6302227E000` | v196608 (v196608) | Live Shader Layer |
| The Duskbloods Network Test | `0400D1D02399A000` | Base game (v0) | Pre-mapped + On-demand |
| The Elder Scrolls IV: Oblivion Remastered | `0400A71024D16000` | Base game (v0) | Live Shader Layer |
| The Elder Scrolls V: Skyrim Anniversary Edition | `04008C6024BB4000` | Base game (v0) | Live Shader Layer |
| The Legend of Zelda: Breath of the Wild – Nintendo Switch 2 Edition | `04007EF00011E001` | Base game (v0) | Live Shader Layer |
| The Legend of Zelda: Ocarina of Time | `0400486024DEC000` | v131072 (v131072) | Pre-mapped + On-demand |
| The Legend of Zelda: Tears of the Kingdom – Nintendo Switch 2 Edition | `0400F2C0115B6001` | Base game (v0) | Live Shader Layer |
| The Witcher 3: Wild Hunt — Nintendo Switch 2 Edition | `040012F028BC2000` | Base game (v0) | Live Shader Layer |
| Xenoblade Chronicles 2 – Nintendo Switch 2 Edition | `0400E95004038001` | Base game (v0) | Live Shader Layer |
| Xenoblade Chronicles 3 – Nintendo Switch 2 Edition | `040074F013262001` | 3.0.0 (v786432) | Live Shader Layer |
| Xenoblade Chronicles X: Definitive Edition – Nintendo Switch 2 Edition | `0400453019AA8001` | Base game (v0) | Live Shader Layer |
| Xenoblade Chronicles: Definitive Edition – Nintendo Switch 2 Edition | `0400FF500E34A001` | Base game (v0) | Live Shader Layer |
| Yoshi and the Mysterious Book | `0400245021D2C000` | 1.0.2 (v131072) | Pre-mapped + On-demand |

</details>

<details>
<summary><strong>Switch Supported Titles (266)</strong> â€” click to expand</summary>

| Title | Title ID | Required Update |
| :--- | :--- | :--- |
| 13 Sentinels: Aegis Rim | `01003FC01670C000` | 1.10 (v65536) |
| Absolum | `0100A83022A22000` | 1.2.3 (v720896) |
| Advance Wars 1+2: Re-Boot Camp | `0100300012F2A000` | Base game (v0) |
| AI: THE SOMNIUM FILES - nirvanA Initiative | `0100713016CCC000` | 1.0.2 (v131072) |
| Animal Crossing: New Horizons | `01006F8002326000` | 3.0.3 (v2228224) |
| AO Tennis 2 | `010047000E9AA000` | 1.7.0 (v458752) |
| Apollo Justice: Ace Attorney Trilogy | `010020D01B890000` | 1.0.1 (v65536) |
| ASTLIBRA Revision | `0100F8D01A06E000` | 1.1.0 (v393216) |
| ASTRAL CHAIN | `01007300020FA000` | 1.0.1 (v65536) |
| Astrea: Six-Sided Oracles | `010071401A274000` | 1.0.6.b (v393216) |
| BALL x PIT | `010086A022444000` | 1.308 (v524288) |
| Batman: Arkham Asylum | `0100E870163CA000` | Base game (v0) |
| Batman: Arkham Knight | `0100ACD0163D0000` | 1.0.5 (v327680) |
| Battle Brothers | `0100C5000F294000` | 1.14.0 (v917504) |
| Bayonetta | `010076F0049A2000` | 1.1 (v65536) |
| Bayonetta 2 | `01007960049A0000` | 1.2 (v131072) |
| Bayonetta 3 | `01004A4010FEA000` | 1.2.0 (v131072) |
| BioShock Infinite: The Complete Edition | `0100D560102C8000` | 1.0.1 (v65536) |
| Black Skylands | `0100FA601A58C000` | Base game (v0) or 1.0.3 (v196608) |
| Bloodroots | `010091400D238000` | Base game (v0) or 1.0.1 (v65536) |
| Bloodstained: Curse of the Moon 2 | `01004680124E6000` | 1.3.2 (v327680) |
| Bluey: The Videogame | `01008C2019598000` | 1.0.13 (v851968) |
| Borderlands 3 Ultimate Edition | `01009970122E4000` | 1.0.3 (v196608) |
| BRAVELY DEFAULT Ⅱ | `01006DC010326000` | Base game (v0) |
| Broforce | `010060A00B53C000` | 1.1.3167 (v327680) |
| Brotato | `01002EF01A316000` | 1.1.14.5a (v786432) |
| Burnout Paradise Remastered | `0100DBF01000A000` | Base game (v0) |
| Captain Toad: Treasure Tracker | `01009BF0072D4000` | 1.4.2 (v393216) |
| CAPTAIN TSUBASA 2: WORLD FIGHTERS | `01009720213B0000` | 1.0.6 (v327680) |
| Captain Tsubasa: Rise of New Champions | `0100EAE010560000` | ? (v1048576) |
| Castlevania: Belmont's Curse | `0100BA4026E94000` | 1.1.0 (v65536) |
| Chained Echoes | `0100C510166F0000` | ? (v1310720) |
| Chronos: Before the Ashes | `010076B01196C000` | Base game (v0) |
| Crash Bandicoot 4: It's About Time | `010073401175E000` | 1.2 (v131072) |
| Crash Bandicoot N. Sane Trilogy | `0100D1B006744000` | Base game (v0) |
| Crash Team Racing Nitro-Fueled | `0100F9F00C696000` | 1.0.15 (v983040) |
| CRISIS CORE –FINAL FANTASY VII– REUNION | `01004BC0166CC000` | Base game (v0) |
| Cult of the Lamb | `01002E7016C46000` | 1.5.28 (v1966080) |
| Cytus α | `010063100B2C2000` | 1.0.6 (v393216) |
| Darkwood | `010033500B7B6000` | 1.0.5 (v327680) |
| DAVE THE DIVER | `010097F018538000` | 1.0.6.1267 (v3080192) |
| Dead Cells | `0100646009FBE000` | 1.25.0 (v3014656) |
| DEAD OR ALIVE Xtreme 3 Scarlet | `01009CC00C97C000` | 1.0.6 (v393216) |
| Demon Slayer -Kimetsu no Yaiba- The Hinokami Chronicles 2 | `0100AD80208A8000` | 1.80 (v917504) |
| Devil May Cry 3 Special Edition | `01007B600D5BC000` | Base game (v0) or 1.0.1 (v65536) |
| Diablo III: Eternal Collection | `01001B300B9BE000` | 2.7.7.92380 (v1441792) |
| Digimon Story Time Stranger | `010062E01FE0C000` | 1.2.2 (v262144) |
| Dispatch | `01008BA02525A000` | 1.0.19657 (v720896) |
| Donkey Kong Country Returns HD | `01009D901BC56000` | 1.1.0 (v65536) |
| Donkey Kong Country: Tropical Freeze | `0100C1F0051B6000` | 1.0.2 (v131072) |
| Doraemon Story of Seasons | `010073700E412000` | 1.1.0 (v196608) |
| Doraemon Story of Seasons - Friends of the Great Kingdom | `01009B50139A8000` | 1.3.0 (v458752) |
| Double Dragon Revive | `01006AE02236C000` | Base game (v0) or N1.10 (v65536) |
| DRAGON BALL FighterZ | `0100A250097F0000` | Base game (v0) or 1.33 (v1703936) |
| DRAGON BALL Z: KAKAROT + A NEW POWER AWAKENS SET | `010051C0134F8000` | 1.70 (v1048576) |
| DRAGON BALL: Sparking! ZERO | `010035F022078000` | Base game (v0) or 2.0.76 (v327680) |
| DRAGON QUEST I & II HD-2D Remake | `0100D7C01F254000` | 1.0.2 (v131072) |
| DRAGON QUEST III HD-2D Remake | `01003E601E324000` | 1.1.2 (v262144) |
| DRAGON QUEST VII Reimagined | `0100A9D01C446000` | Base game (v0) or 1.2.0 (v131072) |
| DRAGON QUEST XI S: Echoes of an Elusive Age – Definitive Edition | `01006C300E9F0000` | 1.0.4 (v262144) |
| Dreadout 2 | `010032B01C6F2000` | 0.7 (v393216) |
| Dying Light Platinum Edition | `01008C8012920000` | 1.0.5 (v327680) |
| EA SPORTS FC 27 | `0100C49025D3E000` | 1.8f.2caf (v655360) |
| Europa | `0100C8E01DD16000` | 1.4.0 (v262144) |
| Everhood | `0100E20014028000` | 1.1.2 (v196608) |
| FANTASIAN Neo Dimension | `01001BB01E8E2000` | Base game (v0) or 1.0.2 (v131072) |
| FANTASY LIFE i: The Girl Who Steals Time | `0100755017EE0000` | 2.2.0 (v917504) |
| FINAL FANTASY (Pixel Remaster) | `01000EA014150000` | 1.2.0 (v262144) |
| FINAL FANTASY RESONANCE | `0100606026F12000` | 1.0.1 (v65536) |
| FINAL FANTASY RESONANCE (Asian release) | `0100B8A026F14000` | 1.0.1 (v65536) |
| FINAL FANTASY TACTICS - The Ivalice Chronicles | `010038B015560000` | 1.5.0 (v458752) |
| FINAL FANTASY V | `0100AA201415C000` | 1.2.0_5 (v393216) |
| FINAL FANTASY VI | `0100AA001415E000` | 1.2.1_5 (v458752) |
| FINAL FANTASY XII THE ZODIAC AGE | `0100EB100AB42000` | 1.1.0 (v65536) |
| Fire Emblem Engage | `0100A6301214E000` | 2.0.0 (v327680) |
| Fire Emblem: Three Houses | `010055D009F78000` | 1.2.0 (v327680) |
| Forgive Me Father | `0100A2A01A026000` | 1.5.4.3 (v131072) |
| GOD EATER 3 | `01001C700873E000` | Base game (v0) |
| GrimGrimoire OnceMore | `0100189018E56000` | Base game (v0) |
| Guilty Gear Strive | `0100AB401F136000` | 1.08 (v524288) |
| Hades | `0100535012974000` | 1.0.38233 (v589824) |
| Hades II | `0100A00019DE0000` | Base game (v0) or 1.0.141667 (v655360) |
| Hellblade: Senua's Sacrifice | `010044500CF8E000` | Base game (v0) |
| High On Life | `0100C1101EE5A000` | Base game (v0) or 1.0.5 (v327680) |
| Hogwarts Legacy | `0100F7E00C70E000` | Base game (v0) or 1.0.5 (v327680) |
| Hollow Knight | `0100633007D48000` | 1.5.12620 (v589824) |
| Hollow Knight: Silksong | `010013C00E930000` | 1.1.33182 (v786432) |
| Hyrule Warriors: Age of Calamity | `01002B00111A2000` | 1.4.1 (v458752) |
| Iconoclasts | `0100BC60099FE000` | 1.15p (v65536) |
| Immortals Fenyx Rising | `01004A600EC0A000` | Base game (v0) |
| INAZUMA ELEVEN: Victory Road | `0100B36008F90000` | 7.0.0 (v1048576) |
| Inscryption | `010027F017B12000` | 1.41.2 (v196608) |
| INSIDE | `0100D2D009028000` | Base game (v0) or 1.0.3 (v196608) |
| Is This Seat Taken? | `0100B1F023E08000` | 1.0.1 (v65536) |
| It Takes Two | `010092A0172E4000` | 1.0.3 (v196608) |
| K-Pop Rising - Dream to Shine | `0100C9302832C000` | 1.0.6962 (v65536) |
| Katamari Damacy REROLL | `0100D7000C2C6000` | 1.2 (v131072) |
| Kingdom Hearts Final Mix | `010090C022978001` | Base game (v0) |
| Kingdom Hearts II Final Mix | `010090C022978003` | Base game (v0) |
| Kirby and the Forgotten Land | `01004D300C5AE000` | 1.1.0 (v65536) |
| Kirby Star Allies | `01007E3006DDA000` | 4.0.0a (v393216) |
| Kirby's Dream Buffet | `0100A8E016236000` | Base game (v0) |
| Kirby's Return to Dream Land Deluxe | `01006B601380E000` | Base game (v0) |
| LEGO 2K Drive | `0100739018020000` | 1.17 (v1114112) |
| LEGO CITY UNDERCOVER | `010085500130A000` | 1.0.3 (v196608) |
| LEGO MARVEL Super Heroes | `01006F600FFC8000` | 1.0.1 (v65536) |
| LEGO® Star Wars™: The Skywalker Saga | `010042D00D900000` | 1.10.0 (v589824) |
| Little Nightmares II | `010097100EDD6000` | 1.4 (v262144) |
| Little Nightmares III | `010066101A55A000` | 1.2.1 (v524288) |
| Littlewood | `0100D1600EEBC000` | Base game (v0) |
| Live A Live | `0100CF801776C000` | 1.0.1 (v65536) |
| Lovers in a Dangerous Spacetime | `0100230005A52000` | 1.0.3 (v196608) |
| Luigi's Mansion 3 | `0100DCA0064A6000` | 1.4.0 (v327680) |
| Mario & Luigi: Brothership | `01006D0017F7A000` | 1.0.1 (v65536) |
| Mario + Rabbids Kingdom Battle | `010067300059A000` | 1.9.589692 (v589824) |
| Mario Golf: Super Rush | `0100C9C00E25C000` | 4.0.0 (v262144) |
| Mario Kart 8 Deluxe | `0100152000022000` | 4.0.1 (v1507328) |
| Mario Tennis Aces | `0100BDE00862A000` | 3.1.0 (v786432) |
| Mario vs. Donkey Kong | `0100B99019412000` | Base game (v0) or 1.0.1 (v65536) |
| Master Detective Archives: RAIN CODE | `0100149019460000` | 1.4.0 (v458752) |
| Mega Man 11 | `0100B0C0086B0000` | 1.0.1 (v65536) |
| Mega Man Star Force Legacy Collection | `0100C99024EDE000` | 1.0.1 (v65536) |
| Melatonin | `010012301932A000` | 231013_2 (v720896) |
| Metroid Dread | `010093801237C000` | 2.1.0 (v327680) |
| Metroid Prime 4: Beyond | `010019A01E2F2000` | 1.1.0 (v131072) |
| Metroid Prime Remastered | `010012101468C000` | Base game (v0) |
| Midnight Fight Express | `0100646019558000` | Base game (v0) |
| Mighty Morphin Power Rangers: Rita's Rewind | `0100CAC01C2E4000` | 1.0.7 (v458752) |
| Mina the Hollower | `0100DCD01F306000` | Base game (v0) |
| Minecraft Dungeons II | `0100A7C01B792000` | 1.1.3.0 (v131072) |
| Monster Hunter Rise | `0100B04011742000` | 16.0.2 (v2228224) |
| Monster Hunter Stories 2: Wings of Ruin | `0100E21011446000` | 1.6.1 (v786432) |
| Monster Sanctuary | `0100A0F00DA68000` | 2.1.0 (v524288) |
| Mortal Shell: Complete Edition | `0100154019A7C000` | Base game (v0) or 1.2.0 (v131072) |
| MotoGP 25 | `01006C7021024000` | 1.0.4 (v262144) |
| My Time at Sandrock | `0100B63016916000` | 1.4.2.0 (v851968) |
| NARUTO X BORUTO Ultimate Ninja STORM CONNECTIONS | `01005A20190A6000` | 1.70 (v655360) |
| NARUTO X BORUTO Ultimate Ninja STORM CONNECTIONS | `0100D2D0190A4000` | 1.70 (v655360) |
| NBA 2K26 | `0100CBF022E18000` | 1.10 (v655360) |
| New Pokemon Snap | `0100F4300BF2C000` | Base game (v0) |
| NieR:Automata The End of YoRHa Edition | `0100B8E016F76000` | 1.0.3 (v131072) |
| No Man's Sky | `0100853015E86000` | Base game (v0) or 7.15.0 (v5373952) |
| No More Heroes 3 | `01007C600EB42000` | 1.1.1 (v262144) |
| OCTOPATH TRAVELER | `010057D006492000` | 1.0.5 (v327680) |
| OCTOPATH TRAVELER 0 | `01005270232F2000` | 1.0.5 (v327680) |
| OCTOPATH TRAVELER II | `0100A3501946E000` | 1.1.1 (v131072) |
| Once Upon a Katamari | `0100BDF0197C8000` | 2.0.2 (v524288) |
| One Piece Odyssey Deluxe Edition | `0100D9601A994000` | Base game (v0) |
| One Piece Pirate Warriors 4 | `01008FE00E2F6000` | Base game (v0) or 1.8.7 (v1179648) |
| Ori and the Blind Forest: Definitive Edition | `010061D00DB74000` | 1.0.2 (v131072) |
| Ori and the Will of the Wisps | `01008DD013200000` | 1.2.1 (v196608) |
| Outer Wilds | `01003DC0144B6000` | 1.1.15.1027 (v327680) |
| Outlast 2 | `0100DE70085E8000` | Base game (v0) |
| Overcooked! All You Can Eat | `0100F28011892000` | 1.0.12 (v786432) |
| Paper Mario: The Thousand-Year Door | `0100ECD018EBE000` | 1.0.1 (v65536) |
| Party Hard 2 | `010022801217E000` | 1.0.1 (v65536) |
| Pepper Grinder | `0100B98019068000` | 1.0.4 (v262144) |
| Persona 4 Golden | `010062B01525C000` | 1.0.2 (v131072) |
| Persona 5 Royal | `01005CA01580E000` | 1.0.2 (v65536) |
| Persona 5 Tactica | `010087701B092000` | 1.1.0 (v262144) |
| Picross S | `0100BA0003EEA000` | 1.6.2 (v589824) |
| Picross S GENESIS & Master System edition | `010089701567A000` | 1.1.0 (v65536) |
| Picross S2 | `0100C9600A88E000` | 1.5.3 (v524288) |
| Picross S3 | `010079200D330000` | 1.5.3 (v720896) |
| Picross S4 | `0100C250115DC000` | 1.4.2 (v655360) |
| Picross S5 | `0100AC30133EC000` | 1.3.2 (v589824) |
| Picross S6 | `010025901432A000` | 1.3.0 (v327680) |
| Picross S7 | `01009B2016104000` | 1.2.0 (v131072) |
| Picross S8 | `01002CE017D26000` | Base game (v0) |
| Picross S9 | `010021A0197BA000` | Base game (v0) |
| Pirates Outlaws | `0100E46015634000` | 1.0.2 (v131072) |
| Pokémon Brilliant Diamond | `0100000011D90000` | 1.3.0 (v393216) |
| Pokémon Legends: Arceus | `01001F5010DFA000` | 1.1.1 (v262144) |
| Pokémon Legends: Z-A | `0100F43008C44000` | 2.0.2 (v393216) |
| Pokémon Mystery Dungeon: Rescue Team DX | `01003D200BAA2000` | Base game (v0) |
| Pokémon Scarlet | `0100A3D008C5C000` | Base game (v0) or 4.0.0 (v786432) |
| Pokémon Shield | `01008DB008C2C000` | 1.3.2 (v458752) |
| Pokémon Shining Pearl | `010018E011D92000` | 1.3.0 (v393216) |
| Pokémon Sword | `0100ABF008968000` | 1.3.2 (v458752) |
| Pokémon Violet | `01008F6008C5E000` | Base game (v0) or 4.0.0 (v786432) |
| Pokémon: Let's Go, Eevee! | `0100187003A36000` | 1.0.2 (v131072) |
| Pokémon: Let's Go, Pikachu! | `010003F003A34000` | 1.0.2 (v131072) |
| Princess Peach: Showtime! | `01007A3009184000` | Base game (v0) |
| Professor Layton and the New World of Steam | `01007E301AA90000` | 1.0.1 (v65536) |
| Rayman Legends: Definitive Edition | `01005FF002E2A000` | 1.2 (v131072) |
| Red Dead Redemption | `01007820196A6000` | 1.0.7 (v458752) |
| Resident Evil 4 | `010099A00BC1E000` | ? (v131072) |
| Resident Evil 6 | `01002A000CD48000` | 2.0.0 (v131072) |
| Rhythm Heaven Groove | `0100D9F01D474000` | Base game (v0) |
| Rhythm of the Gods | `010081D0100F0000` | 0.1 (v262144) |
| ROMANCE OF THE THREE KINGDOMS XIV: Diplomacy and Strategy Expansion Pack | `0100ED7012DB2000` | 1.0.10 (v458752) |
| Sea of Stars | `01008C0016544000` | Base game (v0) or 3.0.60151 (v983040) |
| Session: Skate Sim | `010023001969A000` | 1.1.4 (v327680) |
| SHIN MEGAMI TENSEI V: Vengeance | `010069C01AB82000` | 1.0.3 (v196608) |
| Sid Meier's Civilization VII | `0100C3601518C000` | 1.5.1 (v1703936) |
| Sifu | `01007B5017A12000` | Base game (v0) |
| Skater XL | `0100C8400F06E000` | Base game (v0) or 1.2.8.7 (v524288) |
| Sonic Superstars | `01008F701C074000` | 1.1.8 (v327680) |
| SONIC X SHADOW GENERATIONS | `01005EA01C0FC000` | 1.1.0 (v131072) |
| SONIC X SHADOW GENERATIONS - Sonic Generations | `01005EA01C0FC001` | 1.1.0 (v131072) |
| South Park: The Stick of Truth | `010095300B6A4000` | 1.01 (v65536) |
| SPY×ANYA Operation Memories | `010089B01AB44000` | 1.0.1 (v65536) |
| STAR OCEAN THE SECOND STORY R | `010065301A2E0000` | 1.1.0 (v196608) |
| Stardew Valley | `0100E65002BB8000` | 1.6.15.13 (v1310720) |
| STEINS;GATE RE:BOOT | `01008BC024FDE000` | 1.0.4 (v196608) |
| Steven Universe: Save the Light | `010008C00B2F2000` | 1.0.2 (v131072) |
| Steven Universe: Unleash the Light | `0100599012F08000` | 4.0.2 (v131072) |
| Story of Seasons - A Wonderful Life | `010076801929A000` | 1.0.2 (v131072) |
| Story of Seasons: Friends of Mineral Town | `0100ED400EEC2000` | 1.0.5 (v327680) |
| STORY OF SEASONS: Grand Bazaar | `0100DAE01E4C8000` | ? (v655360) |
| Stray | `010075101EF84000` | Base game (v0) |
| Subnautica: Below Zero | `010014C011146000` | 1.23.55063 (v655360) |
| Super Mario 3D All-Stars | `010049900F546000` | 1.1.4 (v393216) |
| Super Mario 3D World + Bowser's Fury | `010028600EBDA000` | 1.2.2 (v262144) |
| Super Mario Bros. Wonder | `010015100B514000` | Base game (v0) or 1.2.1 (v327680) |
| Super Mario Galaxy | `010099C022B96000` | 1.3.1 (v327680) |
| Super Mario Galaxy 2 | `0100FD8022DAA000` | 1.4.0 (v393216) |
| Super Mario Maker 2 | `01009B90006DC000` | 3.0.3 (v458752) |
| Super Mario Odyssey | `0100000000010000` | 1.4.1 (v393216) |
| Super Mario RPG | `0100BC0018138000` | 1.0.1 (v65536) |
| Super Nintendo Entertainment System – Nintendo Classics | `01008D300C50C000` | 6.0.0 (v1966080) |
| Super Smash Bros. Ultimate | `01006A800016E000` | 13.0.5 (v2031616) |
| Tales of Eternia Remastered | `010006E0230AC000` | 2.1.0 (v131072) |
| Talespinner | `0100E1F02727C000` | 1.0.12 (v131072) |
| Tetris Effect: Connected | `0100DE501433A000` | 2.0.2.2 (v1310720) |
| The Binding of Isaac: Afterbirth+ | `010021C000B6A000` | 1.7.9b (v524288) |
| The Binding of Isaac: Rebirth | `01009BC00C38A000` | Base game (v0) |
| THE HOUSE OF THE DEAD 2: Remake | `01007A3024D10000` | Base game (v0) or 1.0.2 (v131072) |
| THE HOUSE OF THE DEAD: Remake | `010088401495E000` | Base game (v0) or 1.1.0 (v131072) |
| The Hundred Line -Last Defense Academy- | `010093C0215B4000` | 1.2.1 (v589824) |
| The Legend of Heroes: Trails beyond the Horizon | `01007B102141A000` | 1.0.6 (v131072) |
| The Legend of Heroes: Trails through Daybreak II | `0100F6701FED4000` | Base game (v0) |
| The Legend of Zelda: Breath of the Wild | `01007EF00011E000` | 1.9.0 (v1114112) |
| The Legend of Zelda: Echoes of Wisdom | `01008CF01BAAC000` | 1.1.0 (v196608) |
| The Legend of Zelda: Link's Awakening | `01006BB00C6F0000` | 1.1.0 (v131072) |
| The Legend of Zelda: Skyward Sword HD | `01002DA013484000` | 1.0.1 (v65536) |
| The Legend of Zelda: Tears of the Kingdom | `0100F2C0115B6000` | 1.4.3 (v720896) |
| The Rogue Prince of Persia | `01008D9022462000` | 1.1.0 (v262144) |
| The Witcher 3: Wild Hunt — Complete Edition | `01003D100E9C6000` | 4.04b (v458752) |
| Tiebreak: Official Game of the ATP and WTA | `010008301AA96000` | 1.5.0 (v327680) |
| Tomodachi Life: Living the Dream | `010051F0207B2000` | 1.0.4 (v262144) |
| Trails in the Sky 1st Chapter | `01002C9022770000` | 1.0.8 (v458752) |
| Trails in the Sky 2nd Chapter | `01007A2027548000` | 1.0.3 (v327680) |
| TRIANGLE STRATEGY | `0100CC80140F8000` | 1.1.1 (v262144) |
| TUNIC | `0100DA801624E000` | 1.0.3 (v196608) |
| Twelve Minutes | `0100CD701434C000` | Base game (v0) |
| UnderMine | `01000B3012F3A000` | 1.2.0.0 (v327680) |
| Unicorn Overlord | `010069401ADB8000` | 1.05 (v262144) |
| Unravel Two | `0100E5D00CC0C000` | 1.0.1 (v65536) |
| Untitled Goose Game | `010082400BCC6000` | v458752 |
| Vampire Crawlers: The Turbo Wildcard | `010040502453E000` | Base game (v0) or 1.5.1 (v262144) |
| Viewfinder | `0100F9D023176000` | Base game (v0) |
| VOEZ | `0100A7F002830000` | 1.10 (v851968) |
| Wall World | `0100E4C01CE9E000` | Base game (v0) or 1.2.5.1 (v393216) |
| Wall World 2 | `0100416026718000` | Base game (v0) or 1.0.9.1 (v589824) |
| WarioWare: Get It Together! | `0100563010E0C000` | Base game (v0) |
| We Love Katamari REROLL + Royal Reverie | `010089D018D18000` | 1.0.3 (v131072) |
| What Remains of Edith Finch | `010038900DFE0000` | Base game (v0) |
| Xenoblade Chronicles 2 | `0100E95004038000` | 2.1.0 (v983040) |
| Xenoblade Chronicles 3 | `010074F013262000` | 2.2.1 (v720896) |
| Xenoblade Chronicles X: Definitive Edition | `0100453019AA8000` | 1.0.2 (v131072) |
| Xenoblade Chronicles: Definitive Edition | `0100FF500E34A000` | 1.1.2 (v196608) |
| Yoru, Tomosu | `0100C2901153C000` | Base game (v0) |
| Yoshi's Crafted World | `01006000040C2000` | 1.0.1 (v65536) |
| Ys X: Nordics | `0100BAC01E57E000` | 1.0.3 (v196608) |
| ŌKAMI HD | `0100276009872000` | Base game (v0) |

</details>

---

## Getting Started

### Requirements

| Requirement | Recommendation |
| :--- | :--- |
| **OS &amp; ABI** | Android 12+ (`arm64-v8a`, 64-bit ARM) |
| **GPU** | Snapdragon Adreno (6xx / 7xx / 8xx) with system or custom Turnip driver |
| **RAM** | 8 GB+ for Switch titles · 12 GB+ recommended for Switch 2 titles |
| **Storage** | ~1.3× the game's size + 500 MB free while preparing shaders |
| **Your Files** | Legally dumped backups of games you own (`base/` / `.nsp` / `.nsz` / `.xci` / `.nup`), console keys, and firmware |

### Installation &amp; Updating

1. Download **`prism-native.apk`** from the [Releases](https://github.com/1738cordless/Prism-Native/releases) page.
2. Install on your Android device and follow the guided setup:
   - Grant **All files access** so Prism Native can read your storage and microSD card.
   - Optionally select your console's `prod.keys` and system firmware (both stay strictly on-device).
   - Pick your **Gen 1 Games folder** (`01…` original console dumps) and, if you have them, your separate **Gen 2 Games folder** (`04…` next-gen dumps) and **Updates &amp; DLC folder**.
3. **Upgrading from an earlier build?** Prism Native preserves the same package ID (`dev.nxnative.android.onyx`) and signing certificate — install directly over your existing app without uninstalling or losing saves, built packs, or settings.
4. Once installed, check for future releases directly in-app under **Settings › App › Updates › Check for updates**.

---

## FAQ

**Does Prism Native include ROMs, keys, firmware, or shaders?**
No. Prism Native only runs legally dumped backups of games you own, made from your own console. Nothing copyrighted is bundled or distributed here.

**Can I share a built pack or shader library with someone else?**
No. Built packs and shader caches are derived directly from your own game files and must not be redistributed.

**Do Switch 1 and Switch 2 games need to be in the same folder?**
No. First-run setup and **Settings › Library › Folders** keep **Gen 1 Games** (`01…`) and **Gen 2 Games** (`04…`) separate by default so your libraries stay organized.

**Why did a Switch 2 game stutter briefly on first play?**
Titles marked **Live Shader Layer** translate shaders on demand in the background via `LayerService` and cache them to disk for smoother repeat runs.

---

## Credits &amp; License

Prism Native builds on open-source work from the native-runtime community. Full credit to every upstream project and contributor:

- **[Banana Native](https://git.eden-emu.dev/moceure/BananaNative)** by **moceure** — Core Android Horizon host and Vulkan replay (`GPL-3.0-or-later`).
- **[nxnative](https://github.com/seedds/nxnative)** by **seedds** — Original native execution architecture and shader toolchain (`MIT`).
- **[Peanuts Native](https://github.com/igawa6/peanuts-native)** by **igawa6** &amp; contributors — Unified generic host, on-device packer, ZeroFG integration, dual-screen companion runtime, amiibo, cheats/mods, and launcher foundation (`GPL-3.0-or-later`).
- **[Polar](https://github.com/hidayat077/Polar)** by **hidayat077** — Hagi guest Vulkan SPIR-V patchers, primitive restart rewrite, Galaxy audio watchdog, and 38 additional 64-bit Switch profiles (`GPL-3.0-or-later`).
- **[Cherry Native](https://github.com/skoghostz/cherry-native)** by **skoghostz** — Switch 2 dual-engine architecture, 53 Switch 2 profiles, and `LayerService` on-demand shader layer (`GPL-3.0-or-later`).
- **Third-Party Libraries:** [ZeroFG](android/NOTICE.md) (`Apache-2.0`), LSFG / Eden frame generation (`GPL-3.0-or-later`), [Ryujinx](dm/third_party/README.md) shader translator (`MIT`), FidelityFX FSR (`MIT`), `libadrenotools` (`BSD-2-Clause`), `Ooz` (`GPL-3.0-or-later`), `Zstandard` (`BSD`), [M PLUS 2](https://github.com/coz-m/MPLUS_FONTS) (`OFL-1.1`), Noto Sans (`OFL-1.1`), `bcdec` (`MIT`), `vee` (`MIT`), and `AmiiboAPI` (`MIT`).

Licensed under **GPL-3.0-or-later**. See [LICENSE](LICENSE), [android/NOTICE.md](android/NOTICE.md), and [dm/third_party/README.md](dm/third_party/README.md) for complete license notices.
