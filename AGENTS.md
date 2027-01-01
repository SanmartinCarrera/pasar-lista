# AGENTS.md — Pasar lista

Contexto para retomar el proyecto (personas o agentes de IA). El dueño habla español y no es
programador: explicaciones en español, sin jerga, y hacer tú los pasos técnicos cuando se pueda.

## Qué es

Web app para el móvil, hecha con **Google Apps Script**, para pasar lista en las clases de judo.
Va niño por niño: foto grande (o círculo con iniciales; al tocarlo abre la cámara), nombre debajo
y dos botones redondos **Está / No está**. Marca las casillas en las hojas de Google Sheets del club.
Al acabar pregunta "¿Has acabado?": *No* repite solo los ausentes; *Sí* muestra el resumen.

## Archivos

| Archivo | Qué es |
|---|---|
| `Code.gs` | Servidor (Apps Script). `CONFIG` arriba: URLs de las 3 hojas, carpeta de fotos. |
| `Index.html` | Toda la interfaz (HTML+CSS+JS en un archivo). Dibujo de la app embebido en base64. Incluye un **servidor simulado** (`mockServer`) que se activa al abrirlo fuera de Google. |
| `appsscript.json` | Manifiesto: zona horaria Madrid, scopes `spreadsheets` + `drive`, web app "usuario que accede" / "cualquiera con cuenta Google". |
| `tests/logica.test.js` | Tests de la lógica pura de `Code.gs` (datos inventados). `node tests/logica.test.js` |
| `LEEME.md` | Guía de uso e instalación para el dueño. |

**Nunca** subir los `.xlsx` de las hojas (datos reales de menores); están en `.gitignore`.

## Cómo son las hojas (no cambiarlas: la app se adapta)

- 3 archivos de Google Sheets, uno por grupo: **Grupo A**, **Grupo B** (del club, compartidos con el
  dueño como editor) y **Grupo C** (del dueño). Curso actual: `26-27`.
- Una pestaña por mes (`OCTUBRE` … `JUNIO`) + `CINTURONES` (colores `FONDO`/`TEXTO` por cinturón).
  Grupo A tiene además una pestaña `lista` que la app ignora.
- La fila de cabecera es la que contiene `NOMBRE` (fila 1 en Grupo A y B, fila 4 en Grupo C).
- Columnas de días: `L 5`, `X 7`, `V 20` (letra L/M/X/J/V + día). Casillas TRUE/FALSE.
- Opcionales: `APELLIDOS`, `HORARIO` (`L-X 13:40`, `SOLO V`, `SOLO MARTES`…), `CINT.`.
- Grupo C: nombre en una columna como `APELLIDOS, NOMBRE` y el horario escrito dentro
  ("… solo jueves"). Debajo de los alumnos hay una fila de totales `=COUNTIF` (se ignora).

## Decisiones de diseño (y por qué)

- **Pestaña del mes actual** automáticamente; el día por la columna cuyo número = hoy.
- **Solo pregunta a quien le toca** según HORARIO; horario vacío o no entendido → siempre.
  Los demás salen en "No les toca hoy" del resumen.
- **"No" = casilla sin marcar**: la segunda vuelta son los no marcados; al reabrir continúa.
- **Foto asociada al nombre** (palabras normalizadas y ordenadas, `nameKey`), no a la fila,
  porque las filas cambian entre meses. Fotos en Drive, carpeta `Pasar lista - fotos`,
  recortadas a 400×400 JPEG en el móvil, y cacheadas en `localStorage`.
- **Antes de escribir** se comprueba que fila y columna siguen siendo ese niño y ese día.
- Si no hay acceso a la carpeta de fotos, se pasa lista igual sin fotos (aviso, no error).
- Escrituras optimistas (la UI no espera) con 1 reintento.

## Despliegue actual

- Proyecto Apps Script **"Pasar lista"** (independiente) en la cuenta del dueño:
  `https://script.google.com/home/projects/ID_DEL_PROYECTO/edit`
- Enlace de la app (no cambia entre versiones):
  `https://script.google.com/macros/s/ID_DE_LA_APP/exec`
- Versión publicada: **3** (20/11/2026, tema azul eléctrico).
- Acceso: cualquiera con cuenta de Google, ejecutando como el usuario que accede → solo funciona
  a quien tenga compartidas las 3 hojas **y** la carpeta de fotos (como editor).

## Cómo actualizar la app (procedimiento probado)

1. Editar `Code.gs` / `Index.html` en local. `node tests/logica.test.js` y comprobar sintaxis del
   `<script>` de Index.html (`new Function(...)`).
2. Probar en local: `python -m http.server` y abrir `Index.html` (usa `mockServer`).
   Para capturas sin navegador: Chrome headless (`--headless=new --screenshot`, ancho mínimo ~500px).
3. Subir: con Claude in Chrome, abrir el editor del proyecto, copiar el archivo al portapapeles
   (`Get-Content -Raw -Encoding UTF8 archivo | Set-Clipboard`), clic en el editor, Ctrl+A, Ctrl+V,
   Ctrl+S. Verificar con una suma de control del modelo Monaco
   (`monaco.editor.getModels()`, hash `h=(h*31+codePoint)>>>0` sobre el texto con `\n`) contra la local.
4. Publicar: Implementar → Gestionar implementaciones → ✏ Editar → Versión: **Versión nueva** →
   Implementar. Así el enlace `/exec` se mantiene. Nunca "Nueva implementación" (cambia el enlace).
5. Si cambian los scopes, el dueño debe volver a autorizar (pulsar "Permitir" lo hace él, no el agente).
6. Diagnóstico: en el editor ejecutar la función `comprobar` y leer el registro.

## Pendiente / ideas

- Curso 27-28: cambiar las URLs de `CONFIG.GROUPS` por las hojas nuevas (las fotos se mantienen).
- Orden de los niños (ahora el de la hoja): se cambiaría en `toAsk()` de `Index.html`.
- Si un nombre se escribe distinto entre meses, la foto no se encuentra (se vuelve a hacer).

## App Android (`android/`)

App nativa (Kotlin + Compose, paquete `com.pasarlista.app`) que hace lo mismo que la web y además abre
Excel del móvil y crea listas desde cero. La web sigue funcionando y no depende de ella.

- `logic/`: traducción de la lógica de `Code.gs` + `NewList.kt` (listas nuevas) y `Roster.kt` (editar niños). Kotlin puro, con tests.
- `ListSource` / `EditableSource`: de dónde salen las celdas. `google/SheetsSource` (API de Sheets) y `excel/ExcelSource`
  (edita el XML del `.xlsx`; antes de guardar hace copia y luego comprueba).
- `google/GoogleAuth` + `Account.kt`: conexión con Google. La pantalla de Google solo sale si el usuario toca algo;
  al abrir se comprueba en silencio. «Desconectar» es local (no revoca el permiso, afectaría a otros móviles).
- `google/Sharing.kt` + `ui/ShareScreen.kt`: quién tiene acceso a una hoja (API de Drive). Solo personas concretas, nunca
  «cualquiera con el enlace», y siempre con confirmación. **Las fotos no se comparten** (decisión del dueño).
- `logic/Records.kt` + `ui/PeopleScreens.kt`: ficha de cada niño, **en cualquier lista, también las del club**. Cinturón y su `FECHA`
  solo en el mes actual (es la marca de cuándo cambió; las fórmulas del club lo llevan a los siguientes). Lo demás, peso incluido,
  también en los meses siguientes si la celda está vacía o tenía el valor antiguo. Nunca sobre fórmulas que calculan.
  Para probar cambios aquí: ejecutarlo contra copias en memoria de los `.xlsx` reales y comprobar que no cambia ninguna otra celda.
- `photos/` + `google/DrivePhotos`: fotos en Drive con copia local. `store/`: listas añadidas y borrador.
- `ui/`: `AppViewModel` (pasar lista), `ListEditor` (crear y editar), pantallas.
- `SavedList.course != null` ⇒ lista creada con la app: solo en esas se editan niños. Se reconoce por la marca
  `PASAR LISTA <año>` en `CINTURONES!D1`. En las del club no se añaden ni dan de baja niños.

**Compilar y probar** (desde `android/`, JDK 17). El antivirus intercepta HTTPS, así que antes de cada `gradlew`:
`export JAVA_TOOL_OPTIONS="-Djavax.net.ssl.trustStoreType=WINDOWS-ROOT"; unset SSLKEYLOGFILE`
- `./gradlew testDebugUnitTest` · `./gradlew installDebug` (emulador `Pixel_API_35`; al arrancar va justo de memoria y puede cerrar la app).
- Tests y emulador: siempre con nombres inventados.

**Publicar una versión**: subir `versionCode` y `versionName` en `app/build.gradle.kts`, `./gradlew assembleRelease` y pasar
`app/build/outputs/apk/release/app-release.apk`. Se instala encima sin perder las listas.

**Firma**: la clave (`.jks`) va fuera del repositorio; la ruta y la contraseña están en `android/keystore.properties` (no se sube;
no abrirlo ni mostrarlo). Si se pierde la clave no se puede actualizar la app.

**Google Cloud**: proyecto propio, en modo prueba (máx. 100 usuarios; el permiso caduca cada ~7 días).
Para dar acceso a alguien: añadir su correo en Google Auth Platform → Público → Usuarios de prueba, y compartirle
las hojas y la carpeta de fotos como editor.
