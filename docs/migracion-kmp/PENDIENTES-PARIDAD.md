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
- [ ] Búsqueda › **Videos / Los más vistos** (`SearchScreen.kt:197`, fase 5d)
- [ ] Modo vídeo › **Comentarios** (`VideoModePlayer.kt:637`, fase 7b)
- [ ] Rutas del reproductor no mapeadas caen en `Screen.Pending(route, "posterior")` (`PlayerKit.kt:319`): listar cuáles llegan
- [ ] **Actualizaciones / Buscar actualizaciones** (fase 11)

## Interfaz sin equivalente o incompleta
- [x] **Letras: fondo personalizado** propio (hoy usa el del reproductor: DEFAULT plano, el resto degradado de la carátula)
- [ ] **Estilos del mini reproductor**: sólo hay uno (píldora, `ui/player/MiniPlayer.kt`)
- [ ] **Creador de temas / paletas**: sólo `AppInterfaceTheme { NORMAL, LIQUID_GLASS, NOTHING }`
- [ ] Fondo **GLOW / CUSTOM**: sólo lo lee `DezzyPlayer` (y `LyricsScreen`); comprobar contra los estilos propios de OpenTune si otros también lo usaban
- [x] **Fondo de la app** (`AppWallpaper`, fase 10D) sin colocar detrás del contenido en `AppShell`
- [x] **Mods de canción** (fase 10D) sin aplicar en listas/reproductor (`Track.withMods`) ni entrada en el menú de la canción
- [x] Menú **«⋮» común** de canción con «Descargar»
- [ ] Mapa: «Tus canciones en los rankings» (RankingsSections) sin portar; teselas OSM: User-Agent propio en Coil hecho
- [x] Mapa: `P2PNowPlayingBridge` debe pasar `musicMapLocation.sharedLocation()` a `presence.onNowPlaying`
- [ ] No encontrados por nombre (comprobar si están cubiertos dentro de otro archivo): `ExperiencesScreen`, `DezzyIAScreen`,
      `WelcomeScreen`, `AddToPlaylistDialog`, `FloatingNavigationToolbar`, `PlayerMenu`, pantallas de playlist propias

## Fases
- [ ] 7b: comentarios de vídeo y capa IA del canvas
- [ ] 11: importador desde Dezzy 3.x (mismo applicationId y firma) y actualizador
- [ ] Probar todo en el móvil

## Notas tras 2190cf1
- «Fuente Redondeada» quedó como «Manuscrita» (Compose común no trae redondeada; haría falta expect/actual).
- Menú «⋮» con Descargar/Personalizar sólo en filas sin `onMore`: falta en álbum, lista y biblioteca.
- Con fondo de la app activo, Scaffold y superficies internas pueden taparlo: revisar en el móvil.
- Ninguna pantalla «Experiencias» ni «Dezzy IA» en dezzy-app: hay que escribirlas de nuevo (boceto fase6 B).
