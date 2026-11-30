# Pendientes para llegar al 100 % (auditoría rápida 2026-11-26)

Hecha con búsquedas, sin abrir código GPL. Fuera de alcance a propósito: **Reconocer música**.
Cuando todo esto esté hecho (y compilado), avisar al usuario: luego toca hablar de extracción de vídeo,
letras y traducciones con y sin conexión.

## Ajustes que aún son marcadores (`SettingsPendingRow` / `pending(`)
- [x] Apariencia › **Fuente de la app** (`AppearanceSettingsScreen.kt:182`)
- [x] Apariencia › **Fondo personalizado** del reproductor, imagen propia (`:214`, valor CUSTOM sin imagen)
- [x] Apariencia › **Fondo del minirreproductor** (`:218`)
- [x] Reproductor › **Saltar silencios**, **Pausar al silenciar**, **Reproducir al conectar Bluetooth** (`PlayerSettingsScreen.kt:123/150/152`)
- [x] Privacidad › **Escuchas para estadísticas** (`PrivacySettingsScreen.kt:49`)
- [x] Hoja del reproductor › **Ecualizador** sigue en `pending` aunque `EqualizerScreen` existe (`player/kit/KitWidgets.kt:606`)
- [x] Búsqueda › **Videos / Los más vistos** (hecho en `search/SearchVideos.kt`) (`SearchScreen.kt:197`, fase 5d)
- [x] Modo vídeo › **Comentarios** (cdb9afe; también desde la cola), probado en el móvil
- [x] Rutas del reproductor no mapeadas (todas las que usan los estilos están mapeadas) caen en `Screen.Pending(route, "posterior")` (`PlayerKit.kt:319`): listar cuáles llegan
- [x] **Actualizaciones / Buscar actualizaciones** (Acerca de y Ajustes, 9edffe2)

## Interfaz sin equivalente o incompleta
- [x] **Letras: fondo personalizado** propio (hoy usa el del reproductor: DEFAULT plano, el resto degradado de la carátula)
- [x] **Estilos del mini reproductor**: 5 fondos (Default, Blur, Gradient, Glow Animated, Dezzy Style) + color dinámico (d5a07e9)
- [x] **Creador de temas / paletas** (ColorPaletteScreen + ThemeCreatorScreen; tema aleatorio al inicio aplicado en cdb9afe): sólo `AppInterfaceTheme { NORMAL, LIQUID_GLASS, NOTHING }`
- [x] Fondo **GLOW / CUSTOM**: sólo lo lee `DezzyPlayer` (y `LyricsScreen`), así que «Fondo del reproductor» en Apariencia sólo se muestra con el estilo Dezzy; los demás estilos dibujan su propio fondo
- [x] **Fondo de la app** (`AppWallpaper`, fase 10D) sin colocar detrás del contenido en `AppShell`
- [x] **Mods de canción** (fase 10D) sin aplicar en listas/reproductor (`Track.withMods`) ni entrada en el menú de la canción
- [x] Menú **«⋮» común** de canción con «Descargar»
- [x] Mapa: «Tus canciones en los rankings» (portado en `musicmap/RankingsSections.kt`) (RankingsSections) sin portar; teselas OSM: User-Agent propio en Coil hecho
- [x] Mapa: `P2PNowPlayingBridge` debe pasar `musicMapLocation.sharedLocation()` a `presence.onNowPlaying`
- [x] No encontrados por nombre, comprobado en dezzy-app: `ExperiencesScreen` y `DezzyIAScreen` portados; `WelcomeScreen` → `WelcomeLoginDialog` (sale la primera vez sin sesión de YouTube);
      `AddToPlaylistDialog` → `SongMenuSheet`; `FloatingNavigationToolbar` → `FloatingNavBar`; `PlayerMenu` → `KitWidgets.kt`; listas propias → `LocalPlaylistScreen`

## Fases
- [x] 7b: comentarios de vídeo (cdb9afe) y capa IA del canvas (002cd62)
- [ ] 11: importador desde Dezzy 3.x (mismo applicationId y firma) y actualizador
- [x] Probar en el móvil (2026-11-27): pestañas, Ajustes, búsqueda con sus 6 filtros, artista, álbum, lista en línea y propia, biblioteca sincronizada, comentarios de vídeo.
      Queda lo que necesita algo del usuario: burbuja (permiso de superposición), Spotify (sesión), énfasis IA (clave de Gemini)

## Notas tras 2190cf1
- «Fuente Redondeada» quedó como «Manuscrita» (Compose común no trae redondeada; haría falta expect/actual).
- Menú «⋮» común ya también en álbum, lista y biblioteca (1b1c30c).
- Con fondo de la app activo, Scaffold y superficies internas pueden taparlo: revisar en el móvil.
- «Experiencias» y «Dezzy IA» portadas (1b1c30c), entrada en «Más de Dezzy». Dezzy IA sin dictado ni voz (clave del dueño / no propio).

## Tanda 8 (2026-11-27, en dezzy-app)
- [x] 26 fuentes con vista previa en el selector (c5de685)
- [x] 12 estilos de barra de reproducción en rejilla 3×4 (52984ca), probado en el móvil
- [x] Selector de estilo de barra de navegación: Completa / Delgada / Flotante
- [x] Mini reproductor: 5 fondos, sin botones de más (d5a07e9), probado en el móvil
- [x] Burbuja flotante (servicio con superposición, arrastrable, se pega al borde) (a8e6893); sin probar: requiere dar el permiso de superposición
- [x] Biblioteca completa al iniciar sesión: YouTube (me gusta, listas, artistas, álbumes) y Spotify (todas las listas y «Me gusta») (1cd899c, de1aab5).
      YouTube probado en el móvil con la sesión ya iniciada: entran solas 4 listas (1414 pistas, con paginación), 344 me gusta, álbumes y artistas.
      Spotify sin probar: no hay sesión de Spotify en el móvil
- [x] Comentarios de vídeo (cdb9afe), capa IA del canvas (002cd62), «Actualizaciones» (9edffe2)
- Repaso en el móvil 2026-11-27: Inicio, Biblioteca, Salas, Buscar y todas las páginas de Ajustes abren sin fallos
- Sin probar: burbuja (hay que dar el permiso de superposición a mano), sincronización de Spotify (sin sesión), énfasis IA (clave de Gemini del usuario)
