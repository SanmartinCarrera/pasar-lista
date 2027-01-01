# Pasar lista (Google Sheets + Apps Script)

App web para el móvil. Va niño por niño: **foto grande** (o un círculo con sus iniciales),
el **nombre debajo** y dos **botones redondos**: ✕ *No está* / ✓ *Está*.
Marca las casillas en tu hoja al momento.

- **Tocar el círculo abre la cámara.** La foto se recorta, se reduce y se guarda en tu Drive,
  en la carpeta privada `Pasar lista - fotos`. La próxima vez ya sale.
- El **aro** de alrededor tiene los colores de su **cinturón** (pestaña CINTURONES).
- Solo pregunta por los niños a los que **les toca ese día**, según su HORARIO
  (`L-X`, `SOLO V`, `SOLO MARTES`…; en Grupo C, el "solo jueves" escrito en el nombre).
  Si no se entiende el horario (p. ej. "PREGUNTAR PADRES"), pregunta siempre.
- Al acabar: **¿Has acabado?** *No* → repite solo los que faltan. *Sí* → resumen con
  "Ha llegado" junto a cada ausente, y una lista desplegable "No les toca hoy" por si viene alguno a recuperar.
- **↶ Deshacer** vuelve al niño anterior y restaura su casilla.
- Si la reabres el mismo día, sigue solo con los que faltan.

## Instalación hecha (20/11/2026)

- Proyecto de Apps Script: **"Pasar lista"** en script.google.com (Mis proyectos).
- Enlace de la app (para el móvil):
  https://script.google.com/macros/s/ID_DE_LA_APP/exec
- Implementación: *Ejecutar como el usuario que accede* · *Acceso: cualquier usuario con cuenta
  de Google* (desde el 20/11/2026; solo funciona a quien tenga compartidas las hojas).
- Para que alguien la use: compartirle como editor las 3 hojas **y** la carpeta de fotos.
- Diseño: tema "Azul eléctrico" (versión 3, 20/11/2026).
- Si algo falla: en el editor elige la función **`comprobar`** → ▶ Ejecutar, y mira el registro.

### Para compartirla con alguien
1. Comparte con esa persona (como editor) las 3 hojas y la carpeta **Pasar lista - fotos** de tu Drive.
2. En el editor: *Implementar → Gestionar implementaciones → ✏ → Quién tiene acceso:
   "Cualquier usuario con cuenta de Google"* → Implementar. El enlace no cambia.
3. Pásale el enlace; la primera vez tendrá que pulsar "Permitir".

## Funciona con tus hojas tal cual

No hace falta cambiar nada (tampoco Grupo C). La app:
- abre la pestaña del **mes actual** (NOVIEMBRE, DICIEMBRE…);
- busca sola la fila donde pone **NOMBRE** (fila 1 en Grupo A y B, fila 4 en Grupo C);
- reconoce las columnas de días por su forma: `L 5`, `X 7`, `V 20`…;
- usa APELLIDOS si existe, o separa "APELLIDOS, NOMBRE";
- antes de guardar comprueba que esa fila sigue siendo ese niño (si alguien mueve filas
  en el ordenador mientras pasas lista, avisa en vez de marcar al equivocado).

## Instalación (10 minutos, una sola vez)

1. Entra en <https://script.google.com> → **Nuevo proyecto**. Llámalo "Pasar lista".
2. En `Código.gs`, borra lo que haya y pega **`Code.gs`**.
3. **+ → HTML**, nombre exacto **`Index`**, pega **`Index.html`**.
4. ⚙ Configuración del proyecto → marca *"Mostrar el archivo de manifiesto appsscript.json"*,
   vuelve al editor y pega **`appsscript.json`** en ese archivo.
5. Revisa `CONFIG.GROUPS` al principio de `Code.gs`: el campo `file` debe ser el **nombre exacto**
   de cada hoja en tu Drive (`Grupo A 26-27`, `Grupo B 26-27`, `Grupo C 26-27`).
   Si prefieres, pon `url: 'https://docs.google.com/spreadsheets/d/...'` en vez de `file`.
6. Selecciona la función `getGroups` y pulsa **▶ Ejecutar** para autorizar
   (aviso de "app no verificada" → *Configuración avanzada → Ir a Pasar lista*; es tu propio script).
7. **Implementar → Nueva implementación → Aplicación web**
   - Ejecutar como: **Yo** · Quién tiene acceso: **Solo yo**
8. Copia la URL `/exec`, ábrela en el móvil y **Añadir a pantalla de inicio**.

> Si cambias el código: *Implementar → Gestionar implementaciones → ✏ → Versión: nueva*
> (así la URL del móvil no cambia).
>
> Curso nuevo: cambia `26-27` por `27-28` en `CONFIG.GROUPS`. Las fotos se mantienen.

## A tener en cuenta

- La foto va unida al **nombre** del niño. Si en un mes lo escribís distinto
  (p. ej. "PEREZ GIL, ANA" en octubre y "perez ana" en noviembre), saldrá sin foto
  y habrá que hacerla otra vez. Con escribirlo igual en todos los meses basta.
- Los días que salen son las columnas del mes actual. Si un día no tiene columna, añádela
  en la hoja con el mismo formato (`V 20`).

## Probar sin Google

`python -m http.server` en esta carpeta y abre `http://localhost:8000/Index.html`:
funciona con datos inventados (cámara incluida).
Tests: `node tests/logica.test.js`.

## La app para Android

**Instalar o actualizar:** abre en el móvil el archivo `app-release.apk`. Si ya tenías la app, se actualiza sin perder tus listas.

**Tu cuenta de Google:** la primera vez, la app te ofrece conectarla. En la pantalla de inicio ves siempre si estás
conectado y con qué correo. Si pone que *ha caducado* (cada 7 días más o menos), tócalo antes de clase. Tocando tu cuenta
puedes cambiarla o desconectarte. Con listas de Excel no hace falta conectar nada.

**Crear una lista desde cero:** ＋ Añadir lista → *Crear desde cero*.
1. Nombre, días de clase y dónde guardarla (hoja de Google o Excel del móvil).
2. Curso y meses.
3. Los niños, uno a uno. Solo hacen falta nombre y apellidos. Para la foto, toca el círculo del niño ya añadido.

Si sales a medias, al volver a entrar sigues donde estabas.

**Entra o sale un niño durante el curso:** toca *niños* debajo de la lista y luego *Añadir o dar de baja*. Vale desde el mes actual. Al dar de
baja a un niño no se borra su asistencia, y puedes volver a darlo de alta. Solo aparece en las listas creadas con la app;
en las hojas del club, los niños se cambian en la propia hoja.

**Ficha de un niño:** toca *niños* debajo de la lista y elige uno. Ves lo que tenga esa hoja (teléfono, nacimiento, peso,
cinturón…), puedes llamar y cambiar los datos. Nada se guarda hasta que pulsas *Guardar* y confirmas.
- *Cinturón:* se apunta en el mes actual, con la fecha de hoy. Puedes corregirla.
- *Lo demás:* cambia en este mes y los siguientes. Los meses pasados no se tocan, así que el peso guarda su historial.

**Compartir una lista:** toca *compartir* debajo de la lista.
- *Hoja de Google:* escribe el correo de la persona, elige si puede pasar lista o solo ver, y mándale el enlace. Ahí mismo
  ves quién tiene acceso y puedes quitárselo. Para que pueda usar la app, su correo tiene que estar también en Google Cloud
  (Google Auth Platform → Público → Usuarios de prueba).
- *Excel:* se envía una copia. Lo que marque la otra persona no te llega.
- Las fotos nunca se comparten desde la app.

**Aviso en rojo:** esa marca no se ha guardado (casi siempre por falta de cobertura). Repítela cuando tengas conexión.

**Curso nuevo:** añade las listas nuevas y borra las viejas manteniéndolas pulsadas. Borrar solo las quita de la app.
