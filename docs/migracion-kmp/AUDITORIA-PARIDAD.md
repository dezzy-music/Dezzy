# Auditoría de paridad (2026-11-27)
Comparación entre la app actual (caja negra, ver OBSERVADO-APP-ACTUAL.md) y dezzy-app (inventario del código).
Sin ver: menú ⋯ del reproductor, cola, letras, páginas de artista/álbum/lista, hoja «Más» de Herramientas, campana.

## A. Estructura distinta (existe en dezzy-app pero en otro sitio, con otro texto u orden)
1. Ajustes principal: faltan subtítulos reales («Tema oscuro», «Calidad máxima, normalizar volumen»…), la tarjeta de cuenta
   clara «Cuenta de YouTube Music conectada ›», y el orden G1/G2/G3. Sobran en la portada «Red social» y «Vincular escritorio»
   (en la actual Vincular escritorio y Escuchar juntos viven en Cuentas y servicios › Más).
2. Apariencia: la actual tiene grupos Tema · Visualizador · Fondo de la app · Reproductor · Letras · Varios · Auto listas ·
   Perfil del Artista. dezzy-app: Colores · Reproductor · Estilo barra · Visualizador · Fondos. Reordenar y renombrar:
   «Tema de la aplicación» con 3 tarjetas, «Activar el tema dinámico», «Negro puro», «Desactivar efectos de desenfoque»,
   «Fuente de la aplicación», «Nuevo diseño de mini reproductor» (= estilo BAR, hoy en Reproductor y audio),
   «Color dinámico en mini reproductor», «Estilo de fondo del mini reproductor», «Mostrar códec…», «Canvas de Canciones /
   de Artistas» (como elección, no switch), «Estilo de control deslizante del reproductor», carrusel de estilos en línea.
3. Reproductor y audio: grupos Reproductor · Reproducción de video · Cola · Varios con los textos de la actual
   («Omitir silencio», «Normalización de audio», «Fundido cruzado», «Cola persistente», «Omitir automáticamente…»,
   «Pause when device volume is 0», «Auto-start on Bluetooth connect», «Imagen en imagen», «Mantener modo video»).
   El Ecualizador no está en esta página en la actual.
4. Letras e IA: en la actual es «Traducción de Letras» (proveedor, modelo offline, traducción automática, idioma destino,
   AI Canvas «Énfasis inteligente»). ML Kit prohibido: proveedor equivalente propio o BYOK.
5. Privacidad: actual = Pausar/Eliminar historial escuchado · Pausar/Eliminar historial de búsqueda · Desactivar capturas.
6. Almacenamiento: actual por bloques (Cortador inteligente; Canciones descargadas; Cache de canción; Cache de imagen;
   Cache del Canvas) con «Tamaño máximo» y «Eliminar…» en cada uno.
7. Barra inferior: etiquetas «Inicio · Buscar · Tu biblioteca · Salas» (dezzy-app: Biblioteca, Juntos).
8. Menú ⋮ de canción: hoja con cabecera (♡) + losetas Reproducir siguiente / Añadir a lista / Compartir + Empezar radio,
   Añadir a la cola, Añadir a biblioteca, Descargar, Ver artista, Detalles. dezzy-app: DropdownMenu con Descargar y
   Personalizar canción.
9. Buscar: al tocar la pestaña abre el campo con teclado; chips YouTube Music / Biblioteca; historial con ✕ y ↖;
   resultados con chips Todos/Canciones/Vídeos… y tarjeta «Top results» con [Reproducir].
10. Biblioteca: barra superior «Dezzy» con iconos (dispositivos, historial, estadísticas, campana, avatar), chips Favorito /
    Descargado / Mi top…, pestañas, «Orden personalizado» + recuento + cambio rejilla/lista.
11. Salas: «Juntos / Escucha en sincronía…», losetas Crear sala / Unirse con código, Salas públicas con chips y vacío.
12. Inicio: cabecera «Buenos días» + racha, chips Para ti/Música/Spotify/Comunidad, rejilla 2×3, «Sigue donde ibas»,
    «Selecciones rápidas», «Herramientas Dezzy», «Sigue escuchando», «Tus playlists de YouTube», «Similar a …».

## B. Falta en dezzy-app (función entera)
- Pantalla siempre activa (AOD) completa.
- Fondo desde pin de Pinterest; Desvanecimiento por inactividad; Mantener pantalla encendida; Ocultar miniatura;
  Miniatura giratoria; Botón de comentarios; Personalizar radio de las esquinas; Cortar miniaturas 1:1; Colores de los
  botones del reproductor; Sensibilidad del deslizamiento; Tema aleatorio al inicio.
- Letras: Lyrics V2 y sus opciones (animación, posición, desenfoques, tamaño, interlineado, auto-scroll, tocar para cambiar,
  ocultar barra de estado); proveedores LrcLib/KuGou/BetterLyrics/SimpMusic y preferido; romanizar JP/KR; precarga.
- Varios de Apariencia: Pestaña por defecto, pestaña de biblioteca por defecto, Burbuja flotante, chips de categoría en
  inicio, etiquetas en biblioteca, deslizar canción a cola, tamaño de celda, auto listas (Me gusta/Descargado/Top/En cache),
  Perfil del artista (miniaturas de vídeo, fondo de vídeo Apple Music).
- Reproductor y audio: Cliente de reproducción, red medida, duración del historial, Offload, búsqueda progresiva,
  Castear video, auto descargar al dar me gusta, detener al cerrar tarea, keep CPU awake, símbolos separar artistas,
  etiquetas de listas, External Downloader.
- Contenido: idioma/país del contenido, ocultar explícito, ocultar vídeos, idioma de la app, proxy, Mi lista Top,
  selecciones rápidas.
- Cuentas: usar cuenta para explorar, sincronizar biblioteca, playlists a sincronizar, inicio de sesión avanzado, cerrar sesión.
- Copia de seguridad completa (backup/restore, Cloud Backup Filebin, exportar CSV/M3U, importar m3u/csv, Troubleshooter).
- Token de reproducción (PO Token) y Experimentos (depuración, estadísticas para nerds, registros).
- Excluido a propósito: Burbuja de reconocimiento (reconocer música fuera).

## C. Reproductor, menú ⋯, cola y letras (visto después)
- Menú ⋯ del reproductor: en dezzy-app casi no existe. Falta la hoja completa: chips Compartir / Voz-Pista / Añadir /
  Descargar; Ver video, Visualizador, DJ Dezzy, Empezar radio; Voz/Instrumental (DSP), Ecualizador, Velocidad y tono,
  Temporizador; Ver artista, Ver álbum; «Mostrar todo» con Volumen, Pin to speed dial, Copiar enlace, Listen Together,
  Pantalla siempre activa, Detalles, Ajustes del reproductor, Apariencia y visualizador.
- Cola: falta la cabecera con ♡, 🔒 bloquear cola, 💬 comentarios, recuento y duración, segmentado
  Aleatorio/Repetir/Infinito y «Continua reproduciendo». dezzy-app: chip «Aleatorio» y «Vaciar la cola».
- Letras a pantalla completa: revisar cabecera «Reproduciendo ahora», ✨ y controles (🔁 ⏮ ▶ ⏭ 🔀) con barra ondulada.
- Reproductor (estilo en uso): conmutador Canción|Video arriba, ♥ y ⋯ en círculos, chip de códec, volumen y fila
  letras/dispositivos/cola. Los otros 12 estilos no se vieron (habría que cambiar tu ajuste).
