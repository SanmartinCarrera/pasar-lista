# Pasar lista

Aplicación para pasar lista en clases deportivas desde el móvil. Nació para las clases de judo infantil de un club: en
vez de marcar casillas en una hoja de cálculo diminuta, la app enseña a cada niño con su **foto y su cinturón** y basta
con tocar ✓ *Está* o ✕ *No está*. La asistencia se guarda al momento en la hoja de Google Sheets del grupo.

Tiene dos versiones que comparten las mismas hojas:

| | Web (Google Apps Script) | App Android |
|---|---|---|
| **Tecnología** | Apps Script (JavaScript V8), HTML/CSS/JS | Kotlin, Jetpack Compose, Material 3, corrutinas |
| **Datos** | Google Sheets + Google Drive | Google Sheets y Drive por su API REST, o un Excel (`.xlsx`) del propio móvil |
| **Código** | [`Code.gs`](Code.gs), [`Index.html`](Index.html) | [`android/`](android/) |

📄 Página de la app y política de privacidad: <https://sanmartincarrera.github.io/pasar-lista/>

## Qué hace

- **Pasar lista niño a niño**, con foto grande (o sus iniciales) y un aro con los colores de su cinturón.
- **Solo pregunta por quien tiene clase ese día**: interpreta el horario escrito en la hoja (`L-X`, `SOLO V`,
  `SOLO MARTES`…) y, si no lo entiende, pregunta siempre.
- **Deshacer** la última marca y **retomar** una lista empezada el mismo día.
- **Fotos con la cámara**: se recortan, se reducen y se guardan en una carpeta privada de Drive.
- **Fichas de alumno** (app Android): ver y editar teléfono, fecha de nacimiento, peso o cinturón, con historial por meses.
- **Crear listas desde cero** y **compartirlas** con otra persona, con control de quién puede editar o solo ver.
- **Funciona con hojas ya existentes**: detecta la pestaña del mes, la fila de cabecera y las columnas de días
  (`L 5`, `X 7`…) sin cambiar el formato que ya usaba el club.

## Detalles técnicos

- **Escrituras seguras**: antes de marcar, comprueba que la fila sigue siendo la de ese niño. Si alguien ha movido filas
  en la hoja mientras se pasa lista, avisa en vez de marcar a otra persona.
- **Sin conexión**: si una marca no se puede guardar (por ejemplo, sin cobertura), la app lo señala en rojo para repetirla.
- **Autenticación con Google** (OAuth) con permisos mínimos: Hojas de cálculo y Drive. Las listas en Excel no necesitan cuenta.
- **Tests**: la lógica de la versión web (lectura de hojas, horarios, nombres) se prueba con Node
  (`node tests/logica.test.js`), y la app Android incluye 122 tests unitarios con JUnit en
  [`android/app/src/test`](android/app/src/test).
- **Sin datos reales en el repositorio**: las hojas del club se configuran en `CONFIG.GROUPS` y aquí solo hay marcadores;
  los tests usan datos inventados.
- **Desarrollado con ayuda de [Claude Code](https://claude.com/claude-code)**, un asistente de programación con IA.
  Las instrucciones que le daba para trabajar en el proyecto están en [`CLAUDE.md`](CLAUDE.md) y [`AGENTS.md`](AGENTS.md).

## Probarlo

**Versión web sin cuenta de Google** (usa datos de ejemplo):

```bash
python -m http.server
# y abre http://localhost:8000/Index.html
```

**Versión web con tus hojas**: instrucciones paso a paso en [LEEME.md](LEEME.md#instalación-10-minutos-una-sola-vez).

**App Android**: abre la carpeta `android/` en Android Studio (JDK 17, `minSdk` 26) y ejecuta en un móvil o emulador.
El manual de uso está en [LEEME.md](LEEME.md#la-app-para-android).

## Por qué lo hice

Para pasar lista más rápido y gestionar mejor los grupos de judo de los colegios. También, para que la secretaria
del club tuviera la asistencia registrada al momento, sin depender de que yo le llevase la hoja de papel rellenada.

## Autor

Alex Sanmartín · estudiante de Desarrollo de Aplicaciones Web (DAW)
