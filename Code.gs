/**
 * Pasar lista — Web app de Google Apps Script (proyecto independiente).
 *
 * Funciona con las hojas tal como están:
 *  - Un archivo de Google Sheets por grupo.
 *  - Una pestaña por mes (OCTUBRE, NOVIEMBRE, ...), y una pestaña CINTURONES.
 *  - Una fila de cabecera con "NOMBRE" (en la fila que sea) y columnas de días tipo "L 5", "X 7".
 *  - Opcionales: APELLIDOS, HORARIO ("L-X", "SOLO V", "SOLO MARTES"...), CINT.
 *  - Si no hay APELLIDOS, el NOMBRE puede ser "APELLIDOS, NOMBRE".
 *
 * Las fotos se guardan en tu Google Drive, en la carpeta PHOTOS_FOLDER (privada).
 */
const CONFIG = {
  // URL de cada hoja (o `file: 'nombre exacto en Drive'`). Cada curso nuevo: pon las hojas nuevas.
  GROUPS: [
    { name: 'Grupo A', url: 'https://docs.google.com/spreadsheets/d/PON_AQUI_EL_ID_DE_LA_HOJA_1/edit' },
    { name: 'Grupo B', url: 'https://docs.google.com/spreadsheets/d/PON_AQUI_EL_ID_DE_LA_HOJA_2/edit' },
    { name: 'Grupo C', url: 'https://docs.google.com/spreadsheets/d/PON_AQUI_EL_ID_DE_LA_HOJA_3/edit' },
  ],
  PHOTOS_FOLDER: 'Pasar lista - fotos',
  BELTS_SHEET: 'CINTURONES',
};

const MONTHS = ['ENERO', 'FEBRERO', 'MARZO', 'ABRIL', 'MAYO', 'JUNIO', 'JULIO',
  'AGOSTO', 'SEPTIEMBRE', 'OCTUBRE', 'NOVIEMBRE', 'DICIEMBRE'];

function doGet() {
  return HtmlService.createHtmlOutputFromFile('Index')
    .setTitle('Pasar lista')
    .addMetaTag('viewport', 'width=device-width, initial-scale=1, maximum-scale=1')
    .setXFrameOptionsMode(HtmlService.XFrameOptionsMode.ALLOWALL);
}

// ───────────────────────────── API para la web ─────────────────────────────

/** Grupos y si hoy tienen clase. */
function getGroups() {
  const today = todayParts_();
  return CONFIG.GROUPS.map((g, id) => {
    try {
      const { sheet, layout } = openMonth_(id, today.m);
      const day = layout.days.find(d => d.day === today.d) || null;
      return { id, name: g.name, month: sheet.getName(), today: day ? day.label : null };
    } catch (e) {
      return { id, name: g.name, error: e.message };
    }
  });
}

/** Días (columnas) del mes actual de un grupo, para elegir otro día. */
function getDays(groupId) {
  const { layout } = openMonth_(groupId, todayParts_().m);
  return layout.days.map(d => ({ col: d.col, label: d.label, day: d.day }));
}

/**
 * Sesión para pasar lista en un grupo y una columna-día (por defecto, hoy).
 * students: [{row, first, last, key, present, scheduled, belt:{a,b}|null, photoId|null}]
 */
function getSession(groupId, col) {
  const today = todayParts_();
  const { ss, sheet, values, layout } = openMonth_(groupId, today.m);
  const day = col
    ? layout.days.find(d => d.col === col)
    : layout.days.find(d => d.day === today.d);
  if (!day) {
    return { groupId, group: CONFIG.GROUPS[groupId].name, sheet: sheet.getName(), day: null,
      days: layout.days.map(d => ({ col: d.col, label: d.label })) };
  }
  const belts = readBelts_(ss);
  // Sin acceso a la carpeta de fotos se puede pasar lista igual, solo que sin fotos.
  let photos = {}, photoWarning = null;
  try { photos = photoIndex_(); } catch (e) { photoWarning = e.message; }
  const students = readStudents(values, layout, day).map(s => {
    s.belt = s.beltName ? belts[normalize(s.beltName)] || null : null;
    s.photoId = photos[s.key] || null;
    delete s.beltName;
    return s;
  });
  return {
    groupId, group: CONFIG.GROUPS[groupId].name, sheet: sheet.getName(),
    day: { col: day.col, label: day.label, isToday: day.day === today.d },
    students,
    photoWarning,
  };
}

/**
 * Marca o desmarca la casilla. Antes comprueba que la fila sigue siendo ese niño
 * y la columna sigue siendo ese día (por si alguien ha movido la hoja mientras tanto).
 */
function setAttendance(groupId, sheetName, row, col, present, expectedKey, expectedLabel) {
  const sheet = openSpreadsheet_(groupId).getSheetByName(sheetName);
  if (!sheet) throw new Error('No encuentro la pestaña ' + sheetName);
  const values = sheet.getDataRange().getValues();
  const layout = detectLayout(values);
  const header = String(values[layout.headerRow][col - 1] || '').trim();
  const day = layout.days.find(d => d.col === col);
  const student = day ? readStudents(values, layout, day).find(s => s.row === row) : null;
  if (header !== expectedLabel || !student || student.key !== expectedKey) {
    throw new Error('La hoja ha cambiado mientras pasabas lista. Vuelve a abrir el grupo.');
  }
  sheet.getRange(row, col).setValue(present === true);
  return true;
}

/** Guarda la foto (dataURL JPEG ya reducida en el móvil). Devuelve el id del archivo. */
function savePhoto(key, dataUrl) {
  const m = /^data:(image\/\w+);base64,(.+)$/.exec(dataUrl || '');
  if (!m || !key) throw new Error('Foto no válida');
  const folder = photosFolder_();
  const name = key + '.jpg';
  const old = folder.getFilesByName(name);
  while (old.hasNext()) old.next().setTrashed(true);
  const file = folder.createFile(Utilities.newBlob(Utilities.base64Decode(m[2]), m[1], name));
  CacheService.getUserCache().remove('photoIndex');
  return file.getId();
}

/** Devuelve {id: dataURL} para varias fotos. */
function getPhotos(ids) {
  const out = {};
  (ids || []).forEach(id => {
    try {
      const blob = DriveApp.getFileById(id).getBlob();
      out[id] = 'data:' + blob.getContentType() + ';base64,' + Utilities.base64Encode(blob.getBytes());
    } catch (e) { out[id] = null; }
  });
  return out;
}

/**
 * Diagnóstico: ejecútala desde el editor (▶ Ejecutar) y mira el registro.
 * Dice qué encuentra en cada hoja y si tienes permiso para marcar casillas.
 */
function comprobar() {
  const today = todayParts_();
  const me = DriveApp.getRootFolder().getOwner().getEmail();
  console.log('Hoy: ' + today.d + '/' + today.m + '/' + today.y + ' · usuario: ' + (me || '(desconocido)'));
  CONFIG.GROUPS.forEach((g, id) => {
    try {
      const { ss, sheet, values, layout } = openMonth_(id, today.m);
      const sample = layout.days[0];
      const n = sample ? readStudents(values, layout, sample).length : 0;
      const day = layout.days.find(d => d.day === today.d);
      let canEdit = '?';
      try {
        const f = DriveApp.getFileById(ss.getId());
        canEdit = f.getOwner() && f.getOwner().getEmail() === me ||
          f.getEditors().some(u => u.getEmail() === me) ? 'SÍ' : 'NO';
      } catch (e) { canEdit = 'NO (solo lectura)'; }
      console.log(g.name + ' → pestaña ' + sheet.getName() + ', cabecera fila ' + (layout.headerRow + 1) +
        ', ' + n + ' niños, días: ' + layout.days.map(d => d.label).join(' ') +
        ' · hoy: ' + (day ? day.label : 'no hay clase') + ' · puedes editar: ' + canEdit);
    } catch (e) {
      console.log(g.name + ' → ERROR: ' + e.message);
    }
  });
  console.log('Carpeta de fotos: ' + photosFolder_().getUrl());
}

// ───────────────────────────── acceso a Google ─────────────────────────────

function todayParts_() {
  const s = Utilities.formatDate(new Date(), Session.getScriptTimeZone(), 'yyyy-M-d').split('-');
  return { y: +s[0], m: +s[1], d: +s[2] };
}

function openSpreadsheet_(groupId) {
  const g = CONFIG.GROUPS[groupId];
  if (!g) throw new Error('Grupo desconocido');
  if (g.url) {
    try { return SpreadsheetApp.openByUrl(g.url); } catch (e) {
      throw new Error('No tienes acceso a la hoja "' + g.name + '". Pide que te la compartan.');
    }
  }

  const props = PropertiesService.getScriptProperties();
  const cacheKey = 'fileId:' + g.file;
  const cached = props.getProperty(cacheKey);
  if (cached) {
    try { return SpreadsheetApp.openById(cached); } catch (e) { props.deleteProperty(cacheKey); }
  }
  const it = DriveApp.getFilesByName(g.file);
  while (it.hasNext()) {
    const f = it.next();
    if (f.getMimeType() === MimeType.GOOGLE_SHEETS && !f.isTrashed()) {
      props.setProperty(cacheKey, f.getId());
      return SpreadsheetApp.openById(f.getId());
    }
  }
  throw new Error('No encuentro el archivo "' + g.file + '" en tu Drive');
}

function openMonth_(groupId, month) {
  const ss = openSpreadsheet_(groupId);
  const wanted = MONTHS[month - 1];
  const sheet = ss.getSheets().find(s => normalize(s.getName()) === wanted);
  if (!sheet) throw new Error('No hay pestaña ' + wanted);
  const values = sheet.getDataRange().getValues();
  return { ss, sheet, values, layout: detectLayout(values) };
}

function readBelts_(ss) {
  const sh = ss.getSheetByName(CONFIG.BELTS_SHEET);
  if (!sh) return {};
  const v = sh.getDataRange().getValues();
  const h = v[0].map(normalize);
  const iName = h.indexOf('CINTURON'), iA = h.indexOf('FONDO'), iB = h.indexOf('TEXTO');
  const out = {};
  if (iName < 0 || iA < 0) return out;
  for (let r = 1; r < v.length; r++) {
    if (!v[r][iName]) continue;
    const a = String(v[r][iA] || '').trim();
    out[normalize(v[r][iName])] = { a, b: iB >= 0 ? String(v[r][iB] || a).trim() : a };
  }
  return out;
}

function photosFolder_() {
  const props = PropertiesService.getScriptProperties();
  const id = props.getProperty('photosFolderId');
  if (id) {
    let f = null;
    try { f = DriveApp.getFolderById(id); } catch (e) {
      // La carpeta existe pero esta persona no tiene acceso: no crear otra (rompería la del dueño).
      throw new Error('No tienes acceso a la carpeta "' + CONFIG.PHOTOS_FOLDER + '". Pide que te la compartan.');
    }
    if (!f.isTrashed()) return f;
  }
  const it = DriveApp.getFoldersByName(CONFIG.PHOTOS_FOLDER);
  const folder = it.hasNext() ? it.next() : DriveApp.createFolder(CONFIG.PHOTOS_FOLDER);
  props.setProperty('photosFolderId', folder.getId());
  return folder;
}

/** {clave del niño: id de la foto}. Se cachea 10 min para que abrir un grupo sea rápido. */
function photoIndex_() {
  const cache = CacheService.getUserCache();
  const hit = cache.get('photoIndex');
  if (hit) return JSON.parse(hit);
  const out = {};
  const it = photosFolder_().getFiles();
  while (it.hasNext()) {
    const f = it.next();
    const n = f.getName();
    if (n.slice(-4) === '.jpg') out[n.slice(0, -4)] = f.getId();
  }
  cache.put('photoIndex', JSON.stringify(out), 600);
  return out;
}

// ────────────── lógica pura (sin APIs de Google; se prueba en tests/) ──────────────

/** Mayúsculas, sin tildes, espacios simples. */
function normalize(s) {
  return String(s == null ? '' : s)
    .normalize('NFD').replace(/[̀-ͯ]/g, '')
    .toUpperCase().replace(/\s+/g, ' ').trim();
}

const DAY_HEADER_RE = /^([LMXJVSD])\s*\.?\s*(\d{1,2})$/;

/**
 * Encuentra la fila de cabecera (la que contiene "NOMBRE") y las columnas importantes.
 * Columnas devueltas en base 0 salvo days[].col, que va en base 1 (como en Sheets).
 */
function detectLayout(values) {
  for (let r = 0; r < Math.min(values.length, 15); r++) {
    const h = values[r].map(normalize);
    const nameCol = h.indexOf('NOMBRE');
    if (nameCol < 0) continue;
    const days = [];
    h.forEach((cell, c) => {
      const m = DAY_HEADER_RE.exec(cell);
      if (m) days.push({ col: c + 1, letter: m[1], day: +m[2], label: String(values[r][c]).trim() });
    });
    return {
      headerRow: r,
      nameCol,
      surnameCol: h.indexOf('APELLIDOS'),
      scheduleCol: h.indexOf('HORARIO'),
      beltCol: h.findIndex(x => x === 'CINT.' || x === 'CINT'),
      days,
    };
  }
  throw new Error('No encuentro la fila con "NOMBRE"');
}

/** Separa nombre y apellidos. Acepta "NOMBRE" + "APELLIDOS" o "APELLIDOS, NOMBRE". */
function splitName(nameCell, surnameCell) {
  const name = String(nameCell == null ? '' : nameCell).replace(/\s+/g, ' ').trim();
  const surname = String(surnameCell == null ? '' : surnameCell).replace(/\s+/g, ' ').trim();
  if (!name) return null;
  if (!surname && name.indexOf(',') >= 0) {
    const i = name.indexOf(',');
    return { first: titleCase(name.slice(i + 1).trim()), last: titleCase(name.slice(0, i).trim()) };
  }
  return { first: titleCase(name), last: titleCase(surname) };
}

function titleCase(s) {
  return String(s).toLowerCase().replace(/(^|[\s\-'])(\S)/g, (m, sep, ch) => sep + ch.toUpperCase());
}

/** Clave estable para la foto: palabras del nombre completo, sin tildes, ordenadas. */
function nameKey(full) {
  return normalize(full).replace(/[^A-Z ]/g, ' ').split(' ').filter(Boolean).sort().join('_');
}

/**
 * Días de la semana del HORARIO: "L-X 13:40" → [L,X]; "SOLO MARTES" → [M].
 * Devuelve [] si no se entiende (p. ej. "PREGUNTAR PADRES"): entonces se pregunta siempre.
 */
function parseSchedule(text) {
  const words = { LUNES: 'L', MARTES: 'M', MIERCOLES: 'X', JUEVES: 'J', VIERNES: 'V' };
  const out = [];
  normalize(text).split(/[^A-Z]+/).forEach(w => {
    const d = words[w] || (/^[LMXJV]$/.test(w) ? w : null);
    if (d && out.indexOf(d) < 0) out.push(d);
  });
  return out;
}

/** Lee los niños de la tabla para una columna-día concreta. */
function readStudents(values, layout, day) {
  const out = [];
  for (let r = layout.headerRow + 1; r < values.length; r++) {
    const row = values[r];
    const raw = row[layout.nameCol];
    if (raw === '' || raw == null || typeof raw !== 'string' && typeof raw !== 'number') continue;
    // En algunas hojas el horario va dentro del nombre: "PEREZ, ANA  solo martes"
    const note = /\s+solo\s+(.*)$/i.exec(String(raw));
    const name = splitName(note ? String(raw).slice(0, note.index) : raw,
      layout.surnameCol >= 0 ? row[layout.surnameCol] : '');
    if (!name) continue;
    let sched = layout.scheduleCol >= 0 ? parseSchedule(row[layout.scheduleCol]) : [];
    if (sched.length === 0 && note) sched = parseSchedule(note[1]);
    const mark = row[day.col - 1];
    out.push({
      row: r + 1,
      first: name.first,
      last: name.last,
      key: nameKey(name.first + ' ' + name.last),
      present: mark === true || String(mark).toUpperCase() === 'TRUE',
      scheduled: sched.length === 0 || sched.indexOf(day.letter) >= 0,
      beltName: layout.beltCol >= 0 ? String(row[layout.beltCol] || '').trim() : '',
    });
  }
  return out;
}

// Permite cargar este archivo desde Node para los tests.
if (typeof module !== 'undefined') {
  module.exports = { normalize, detectLayout, splitName, nameKey, parseSchedule, readStudents, titleCase };
}
