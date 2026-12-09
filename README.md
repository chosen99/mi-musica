<p align="center">
  <img src="logo.svg" width="120" alt="Logo de Mi Música">
</p>

<h1 align="center">Mi Música</h1>

<p align="center">
  Cliente Android para <a href="https://www.navidrome.org/">Navidrome</a> que ordena tu música <b>por carpetas</b>, no por tags.
  <br>
  <a href="../../releases/latest"><b>Descargar APK</b></a> · Android 8.0+ · Licencia MIT
</p>

<p align="center">
  <img src="docs/screenshots/01-inicio.jpg" width="200" alt="Inicio">
  <img src="docs/screenshots/03-reproductor.jpg" width="200" alt="Reproductor con línea de tiempo ondulada">
  <img src="docs/screenshots/04-temas.jpg" width="200" alt="Selector de temas">
</p>

---

## ¿Por qué?

Navidrome y casi todos los clientes Subsonic arman los álbumes a partir de los **tags** de cada archivo. Si tu biblioteca está bien ordenada en carpetas pero los tags están revueltos (una carpeta de sueltos, discos con años distintos, compilaciones…), terminas con decenas de álbumes partidos.

**Mi Música** usa la ruta real de cada archivo: **cada carpeta es un álbum**. Lo que ves en la app es lo que tienes en el disco.

Funciona con **cualquier servidor Navidrome**: solo escribes su dirección, tu usuario y tu contraseña. No hace falta cambiar nada en el servidor.

## Funciones

### Biblioteca por carpetas
- **Álbum = carpeta.** `Artista/2007 - Álbum` se muestra como *Álbum (2007)*.
- **Discos múltiples unidos.** Las subcarpetas `CD1`, `CD 2`, `Disc 1`… se juntan en su álbum.
- **Carpetas de mixes.** Todo lo que está dentro de una carpeta tipo `MIX` se muestra como **un solo álbum**, ordenado por nombre de archivo, con portada en mosaico. Puedes elegir qué carpetas cuentan como mix (por defecto `MIX`).
- **Artistas** = carpetas de primer nivel, con número de álbumes y canciones. Se pueden reproducir todas o en aleatorio.
- **Inicio** con *Tus mixes*, *Agregados recientemente* y *Todos los álbumes*, ordenables por artista, año, título o fecha de agregado.
- **Búsqueda** de canciones, álbumes y artistas que no distingue acentos.

<p align="center">
  <img src="docs/screenshots/02-album.jpg" width="200" alt="Álbum Mix">
  <img src="docs/screenshots/06-artistas.jpg" width="200" alt="Artistas">
  <img src="docs/screenshots/07-buscar.jpg" width="200" alt="Búsqueda">
</p>

### Reproductor
- **Línea de tiempo ondulada**, como la de la notificación de Android 13+: ondula mientras suena y se aplana en pausa. Se toca o se arrastra para cambiar de punto.
- **Segundo plano** con Media3: se controla desde la notificación, la pantalla de bloqueo, los audífonos y Bluetooth.
- **Cola de reproducción**, aleatorio y repetir (todo / una). Desde el menú ⋮ de cada canción: *Reproducir a continuación* o *Agregar a la cola*.
- **Scrobble a Navidrome:** las reproducciones suben el contador igual que en la web.
- **Llamadas:** la música se pausa cuando entra una llamada (teléfono, WhatsApp o manos libres) y continúa al colgar, también en tabletas y autoestéreos con Android. Si la app está en el autoestéreo y la llamada es en tu teléfono conectado por Bluetooth, permite **Dispositivos cercanos**; en *Configuración → Registro de llamadas* se ve lo que tu equipo le avisa a la app.
- **Aguanta la señal mala:** si la conexión se corta, la descarga sigue desde donde iba; si aun así falla, la app reintenta sola en cuanto vuelve la red.

### Pensado para datos móviles
- **Calidad por red:** una para Wi-Fi y otra para datos móviles (Original, 320, 256, 192, 128, 96 o 64 kbps), en **Opus** o **MP3**. La conversión la hace tu Navidrome al vuelo. Como referencia, una canción FLAC de 27 MB pesa 3.3 MB a 128 kbps en Opus.
- **Descarga anticipada:** baja completas de 0 a 5 canciones por delante y conserva de 0 a 5 ya escuchadas. Si entras a un túnel, la música sigue. La canción que suena va primero.
- **Empieza sin esperar:** suena con lo que ya llegó, sin bajar la canción completa. Si mueves la barra de una canción que el servidor aún está convirtiendo, el salto se aplica en cuanto termina de bajar.
- **Caché con límite** de 100 MB a 4 GB, con el espacio en uso a la vista y un botón para vaciarlo.
- **Biblioteca sin conexión:** abre al instante con la última copia guardada y se actualiza sola cuando vuelve la señal.

### Temas
- Ocho paletas: **Naranja** (por defecto), Rosa, Morado, Azul, Turquesa, Verde, Ámbar y Rojo.
- **Material You** en Android 12+: toma los colores de tu fondo de pantalla.
- **Negro puro** para pantallas AMOLED.
- El logo de la app cambia de color con el tema.

<p align="center">
  <img src="docs/screenshots/03-reproductor.jpg" width="200" alt="Tema Naranja">
  <img src="docs/screenshots/05-tema-rosa.jpg" width="200" alt="Tema Rosa">
</p>

## Instalación

1. Descarga `MiMusica.apk` de la [última versión](../../releases/latest).
2. Ábrelo en el teléfono. Android te pedirá permitir *instalar apps de origen desconocido* para tu navegador o administrador de archivos.
3. Entra con la dirección de tu Navidrome, tu usuario y tu contraseña.

También puedes instalarlo desde la PC con `adb install MiMusica.apk`.

### La dirección del servidor
- Con dominio: `https://musica.tudominio.com`
- Dentro de tu casa: `http://192.168.1.10:4533`
- Si no escribes `http://` ni `https://`, se usa `https://`.

La contraseña se guarda **cifrada** en el teléfono con el Android Keystore y solo viaja a tu servidor.

### Requisitos
- Android **8.0** (API 26) o superior.
- **Navidrome** con la API nativa activa (viene así por defecto). La app usa `/api/song` para leer la ruta real de cada archivo y la API Subsonic para el audio, las portadas y el scrobble.
- Para convertir la calidad al vuelo, el servidor necesita **ffmpeg** (la imagen de Docker de Navidrome ya lo trae).

## Configuración

Desde el engrane ⚙ en Inicio:

| Sección | Opciones |
|---|---|
| **Tema** | Color, Material You y negro puro |
| **Calidad de streaming** | Calidad en Wi-Fi, calidad en datos móviles y formato (Opus o MP3) |
| **Descarga anticipada** | Canciones por delante (0–5), canciones a conservar atrás (0–5) y tamaño máximo del caché |
| **Biblioteca** | Carpetas que se muestran como mix, separadas por comas |
| **Cuenta** | Cerrar sesión |

## Extra: retaguear una carpeta de mixes en el servidor

Si además quieres que **otros clientes** (la web de Navidrome, Subtracks, Symfonium…) muestren tu carpeta de sueltos como un solo álbum, puedes usar `retag/retag_mix.py`. La app **no lo necesita**: es opcional.

En cada archivo de la carpeta, el script:
- Pone el álbum en `Mix` y el artista del álbum en `Various Artists`.
- Marca la canción como compilación.
- Numera pista y disco según el orden de los nombres de archivo.
- Quita los IDs de álbum de MusicBrainz y la fecha de lanzamiento, porque Navidrome 0.64 los usa para separar álbumes. El año se conserva como *año original*.

No toca el título, el artista, el género, la portada ni el audio. Antes de escribir guarda un respaldo JSON para poder deshacer.

```bash
scp retag/retag_mix.py usuario@servidor:~/

# en el servidor
sudo apt install python3-mutagen        # o: pip3 install mutagen
python3 ~/retag_mix.py /ruta/a/musica/MIX            # simulación: solo muestra qué cambiaría
python3 ~/retag_mix.py /ruta/a/musica/MIX --apply    # aplica y guarda mix_backup_*.json
python3 ~/retag_mix.py --restore mix_backup_XXXX.json  # deshace
```

Opciones: `--album "Otro nombre"`, `--album-artist "..."`, `--no-renumber`.

Después lanza un **escaneo completo** en Navidrome (menú de actividad, arriba a la derecha → *Escaneo completo*).

> Si Navidrome corre en Docker, corre el script en el host sobre la carpeta real, no dentro del contenedor.

## Compilar

Se necesita JDK 17 o 21 y el Android SDK.

```bash
cd android
./gradlew assembleRelease      # -> app/build/outputs/apk/release/app-release.apk
./gradlew testDebugUnitTest    # pruebas del agrupador por carpetas
```

### Firma

El APK de release se firma con la llave que indique `firma/keystore.properties` (esa carpeta **no** está en el repositorio). Si no existe, se usa la llave *debug* de tu máquina, así que el proyecto compila igual al clonarlo.

Para firmar tu propia versión:

```bash
mkdir firma
keytool -genkeypair -v -keystore firma/mi-musica.jks -storetype PKCS12   -alias mi-musica -keyalg RSA -keysize 4096 -validity 10000
```

Y crea `firma/keystore.properties`:

```properties
storeFile=mi-musica.jks
storePassword=tu-contraseña
keyAlias=mi-musica
keyPassword=tu-contraseña
```

> Respalda la carpeta `firma/`. Android solo acepta una actualización si viene firmada con la misma llave: si la pierdes, habrá que desinstalar la app para instalar la siguiente versión.

Hecho con Kotlin, Jetpack Compose, Material 3, Media3 (ExoPlayer), OkHttp, Coil y kotlinx.serialization.

### Estructura

| Ruta (`android/app/src/main/java/mx/atoledo/musica/`) | Qué hay |
|---|---|
| `data/FolderGrouper.kt` | Reglas de agrupación por carpeta: aquí se decide cómo se nombran los álbumes. |
| `data/NavidromeApi.kt` | API nativa de Navidrome (rutas reales) y API Subsonic (audio, portadas, scrobble). |
| `data/AppSettings.kt` | Ajustes guardados, incluidas las paletas de color (`AppTheme`). |
| `data/CredentialStore.kt` | Sesión y contraseña cifrada con el Keystore. |
| `playback/` | Servicio Media3 en segundo plano, caché de streaming y descarga anticipada. |
| `ui/` | Pantallas en Compose. `Brand.kt` tiene el logo y la línea de tiempo ondulada; `Theme.kt`, los esquemas de color. |

Para agregar un color, suma una entrada a `AppTheme` en `data/AppSettings.kt`.

El logo está en [`logo.svg`](logo.svg) y, como icono adaptativo de Android, en `android/app/src/main/res/drawable/ic_launcher_*.xml`: una carpeta con la línea de tiempo ondulada.

## Licencia

[MIT](LICENSE) © 2026 Andrés Toledo López

Puedes usar, copiar, modificar y distribuir este código libremente, también con fines comerciales, siempre que conserves el aviso de copyright y la licencia.

*Mi Música no está afiliada a Navidrome.*
