<img src="docs/icon.png" width="96" align="right" alt="">

# Yoink 🐷

App Android sencillísima para bajar vídeo o audio:

- **Descargar vídeo** → pegas un enlace (o lo compartes desde YouTube u otra app) y se baja en MP4.
- **Descargar audio**
  - **Desde un enlace** → MP3.
  - **Desde un vídeo del móvil** → eliges el vídeo y se extrae el audio a MP3.
- Admite **listas de reproducción**: cada lista va a su subcarpeta y los vídeos se numeran. Si falla alguno, se guardan los demás.
- **Listas CSV**: botón «Abrir lista CSV» para bajar todas las canciones de una lista exportada,
  por ejemplo desde [Blazify](https://github.com/rajendra7169/blazify-desktop) (`Title,Artist,Duration,Link`)
  o desde una hoja de cálculo (también con `;`). Van numeradas a una subcarpeta con el nombre del CSV;
  las filas sin enlace se buscan en YouTube por «Artista - Título».
- Con un solo archivo, antes de guardar te pregunta el nombre (ya seleccionado: "Guardar" o escribes otro).

Por defecto todo se guarda en `Descargas/Yoink`. En **Ajustes** (⚙️) puedes elegir otra carpeta, también en la **tarjeta SD**.
Si esa carpeta deja de estar disponible (por ejemplo, quitas la tarjeta), se guarda en `Descargas/Yoink` y te avisa. Usa [yt-dlp](https://github.com/yt-dlp/yt-dlp) y ffmpeg a través de
[youtubedl-android](https://github.com/JunkFood02/youtubedl-android), y actualiza yt-dlp solo al abrirse.

### «Sign in to confirm you're not a bot»

A veces YouTube pide iniciar sesión para demostrar que no eres un robot. En **Ajustes → Cookies** puedes:

- **Iniciar sesión en YouTube** dentro de la app y pulsar «Guardar sesión», o
- **Importar un `cookies.txt`** (formato Netscape) exportado desde el navegador del ordenador,
  por ejemplo con la extensión «Get cookies.txt LOCALLY».

Las cookies se guardan solo en el móvil y yt-dlp las usa en cada descarga (`--cookies`). «Cerrar sesión» las borra.

Requiere Android 10 o superior.

## Compilar

```bash
./gradlew assembleRelease
```

Los APK quedan en `app/build/outputs/apk/release/` (uno por arquitectura; para casi todos los móviles, `arm64-v8a`).

## Licencia

GPL-3.0 (ver [LICENSE](LICENSE)), la misma que youtubedl-android, en la que se basa.
