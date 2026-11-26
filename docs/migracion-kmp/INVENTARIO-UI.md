# Inventario de la interfaz (fase 5 en adelante)

Hecho el 2026-11-25 a partir de los **nombres** de archivo de `app/.../ui/` (276), de
[`ui-propios.txt`](ui-propios.txt) (115 propios), del `git blame` de los demás y de los
bocetos aprobados de `design/`. Ningún archivo GPL se abrió para hacerlo.

Leyenda: **P** = propio, se porta casi tal cual · **B** = se rehace desde su boceto aprobado
(el diseño es de Dezzy) · **N** = se rehace desde el comportamiento (§3 del PLAN) ·
**M** = mixto: se llevan sólo los bloques de Dezzy (blame filtrado) y el resto se rehace.

## Reproductores (13 estilos + modos)

| Estilo | Archivo | Boceto | Tipo |
|---|---|---|---|
| V1 Clásico | `player/ClassicPlayer.kt` | fase2 A | P |
| V2 Moderno «Cristal» | `player/RedesignedPlayers.kt` | estilos-nuevos A | P |
| V3 Mínimo «Papel» | `player/RedesignedPlayers.kt` | estilos-nuevos A | P |
| V4 Cinemático «Póster» | `player/RedesignedPlayers.kt` | estilos-nuevos B | P |
| V6 Expresivo «Tipografía viva» | `player/RedesignedPlayers.kt` | estilos-nuevos C | P |
| Aurora | `player/AuroraPlayer.kt` | — | P |
| Apple Music | `player/AppleMusicParts.kt` (+ ruta) | applemusic A | P |
| Spotify | `player/SpotifyPlayer.kt` | spotify A+B+C | P |
| iPod | `player/IpodPlayer.kt`, `IpodParts.kt` | ipod A+B | P |
| Dezzy Style (vinilo) | `player/VinylPlayer.kt` | dezzystyle A+C | P |
| Deezer | `player/DeezerPlayer.kt` | — | P |
| Dezzy | `player/DezzyPlayer.kt` | — | P |
| Modo coche | `player/CarModePlayer.kt` | — | P |
| **Modo vídeo** (canción ↔ videoclip) | `player/VideoModePlayer.kt`, `VideoRecommendations.kt`, `VideoPip.kt` | fase8 1B | P |
| Sólo vídeos + búsqueda | `player/VideoFeedScreen.kt`, `VideoSearch.kt` | fase8 2B | P |
| Visualizadores Esfera/Cordillera/Túnel/Espejo | `player/NcsVisualizerScreen.kt`, `VisualizerStyles.kt`, `VisualizerPreview.kt` | visualizadores B | P |
| AI Canvas | `player/AiCanvasScreen.kt`, `PlaybackCanvasState.kt` | — | P |
| DJ en el reproductor | `player/DJDezzyPlayerSheet.kt` | fase6 C | P |
| Selector de estilo | `screens/settings/PlayerStyleCoverflowSelector.kt` | — | P |
| Enrutador, mini reproductor, cola, carátula, barra, errores | `player/Player.kt`, `MiniPlayer*.kt`, `Queue*.kt`, `Thumbnail.kt`, `PlayerComponents.kt`, `PlaybackError*.kt`, `component/PlayerSlider.kt`, `BigSeekBar.kt` | fase2 | N |
| Canvas de carátula | `player/CanvasArtwork*.kt` | — | N |
| Letras | `player/LyricsScreen.kt`, `component/Lyrics*.kt` | — | N (fase 7) |

Lo que necesitan y aún no tiene la app nueva: resolvedor de vídeo VISIONOS + HLS y caché de
256 MB (§3.4), canvas, «a continuación» del catálogo, colores de la carátula.

## Pantallas

| Pantalla | Propios | Boceto | Resto |
|---|---|---|---|
| Inicio | `DezzyHomeHero.kt`, `HomeDezzyComponents.kt`, `DezzyActionSlider.kt`, `CanvasAlbum.kt` | fase1 A | `HomeScreen*.kt` M (≈35 % de Dezzy) |
| Buscar / Descubre | `SearchHomeScreen.kt`, `screens/search/*` (1) | fase3 A | resultados y búsqueda local: B |
| Biblioteca | `screens/library/*` (2) | fase4 B | `Library*.kt`: B |
| Álbum / Artista / Playlist | `screens/playlist/*` (1) | fase4 A | B |
| Juntos / salas / chat | `ListenTogether*.kt`, `CommentSheet.kt`, `CommentTogether.kt` | fase5 A | — |
| Social P2P | `screens/social/*` (13), `screens/p2p/*` (10) | fase10 | — |
| Experiencias | `ExperiencesScreen.kt` | fase6 B | — |
| DJ | `DJDezzy*.kt`, `DJVisualizerBox.kt`, `DJInteractionBottomSheet.kt` | fase11 A | — |
| Estadísticas | `StatsDezzyComponents.kt` | fase6 A | `StatsScreen.kt` B |
| Tu año | — | fase11 A | `YearInMusicScreen.kt` M (47 %) |
| Máquina del tiempo, Song DNA, Mapa | `TimeMachineScreen.kt`, `SongDnaScreen.kt`, `screens/musicmap/*` (4), `WorldMapData.kt` | fase11 A | — |
| Lossless | `LosslessScreen.kt`, `LosslessDownloadsScreen.kt` | fase8 3A | — |
| Reconocer canción | `screens/musicrecognition/*` (1) | — | motor: alternativa no GPL |
| Ecualizador | `screens/eq/*` | — | — |
| Bienvenida / inicio de sesión | `WelcomeScreen.kt`, `WelcomeLoginDialog.kt`, `SpotifyLoginScreen.kt` | — | `LoginScreen.kt`, `AccountScreen.kt`: N |
| Dezzy IA | `DezzyIAScreen.kt` | — | — |
| Ajustes | `screens/settings/*` (15) | fase7 A | `Appearance` M (57 %), `About` M (63 %), el resto B |
| Rankings, ánimos, novedades, historial, descargas | — | fase3 | N |
| Menús y diálogos | — | fase9 A (añadir a) | `PlayerMenu` M (35 %), `AddToPlaylistDialog` M (61 %), el resto N |
| Tema | `theme/LiquidGlass.kt`, `theme/NothingTheme.kt` | fase1 | `Theme.kt`, `Type.kt` M (45 %), colores de carátula N |
| Navegación | — | fase1 A | `NavigationBuilder` M (38 %), `FloatingNavigationToolbar` M (40 %) |

## Orden de trabajo

- **5a · Cimientos de la interfaz:** tema (claro/oscuro, paletas, cristal, Nothing), tipografía,
  navegación con barra inferior, componentes base (carátula, barra de progreso, filas, esqueletos,
  hojas y diálogos), mini reproductor y cola. Catálogo: «a continuación», artista y sugerencias.
- **5b · Pantallas principales:** Inicio, Buscar/Descubre, Biblioteca, Álbum, Artista, Playlist.
- **5c · Reproductores:** los 13 estilos, el selector y los visualizadores.
- **5d · Vídeo:** resolvedor VISIONOS + HLS, modo vídeo y «sólo vídeos».
- Lo demás va en su fase (6 cuentas, 7 letras y canvas, 8 descargas y lossless, 9 conectado,
  10 lo de Dezzy) usando esta tabla.
