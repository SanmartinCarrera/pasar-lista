// Tests de la lógica pura de Code.gs (datos inventados). Ejecutar: node tests/logica.test.js
const assert = require('assert');
const path = require('path');
const fs = require('fs');
const Module = require('module');

const file = path.join(__dirname, '..', 'Code.gs');
const m = new Module(file);
m._compile(fs.readFileSync(file, 'utf8'), file);
const { detectLayout, splitName, nameKey, parseSchedule, readStudents } = m.exports;
let n = 0; const t = (name, fn) => { fn(); n++; };

t('horarios', () => {
  assert.deepStrictEqual(parseSchedule('L-X 13:40'), ['L', 'X']);
  assert.deepStrictEqual(parseSchedule('L-X-V 13:40'), ['L', 'X', 'V']);
  assert.deepStrictEqual(parseSchedule('SOLO V'), ['V']);
  assert.deepStrictEqual(parseSchedule('SOLO MARTES'), ['M']);
  assert.deepStrictEqual(parseSchedule('SOLO MARTES(OCT.)+ JUEVES SIGUIENTES'), ['M', 'J']);
  assert.deepStrictEqual(parseSchedule('PREGUNTAR PADRES'), []);
  assert.deepStrictEqual(parseSchedule(''), []);
  assert.deepStrictEqual(parseSchedule(null), []);
});

t('nombres', () => {
  assert.deepStrictEqual(splitName('PEREZ GIL, ANA ', ''), { first: 'Ana', last: 'Perez Gil' });
  assert.deepStrictEqual(splitName('LUCÍA', 'RUIZ SANZ'), { first: 'Lucía', last: 'Ruiz Sanz' });
  assert.strictEqual(splitName('', 'X'), null);
  // misma clave con distinto formato / mayúsculas / tildes
  assert.strictEqual(nameKey('Lucía Ruiz Sanz'), nameKey('RUIZ SANZ LUCIA'));
});

const tabla = [
  ['', '', ''],
  ['', 'CLUB', ''],
  ['NOMBRE', 'APELLIDOS', 'HORARIO', 'L 2', 'X 4', 'V 6', 'CINT.'],
  ['ANA', 'PEREZ', 'L-X', true, false, false, 'blanco'],
  ['', '', '', '', '', '', ''],                       // hueco
  ['LUIS', 'GIL', 'SOLO V', false, false, true, ''],
  ['', '', '', 1, 0, 1, ''],                          // fila de totales
];

t('cabecera en cualquier fila y días', () => {
  const L = detectLayout(tabla);
  assert.strictEqual(L.headerRow, 2);
  assert.strictEqual(L.nameCol, 0);
  assert.strictEqual(L.scheduleCol, 2);
  assert.strictEqual(L.beltCol, 6);
  assert.deepStrictEqual(L.days.map(d => [d.col, d.letter, d.day]), [[4, 'L', 2], [5, 'X', 4], [6, 'V', 6]]);
});

t('alumnos, presencia y a quién le toca', () => {
  const L = detectLayout(tabla);
  const lunes = readStudents(tabla, L, L.days[0]);
  assert.strictEqual(lunes.length, 2);
  assert.deepStrictEqual(lunes.map(s => [s.row, s.first, s.present, s.scheduled]),
    [[4, 'Ana', true, true], [6, 'Luis', false, false]]);
  const viernes = readStudents(tabla, L, L.days[2]);
  assert.deepStrictEqual(viernes.map(s => s.scheduled), [false, true]);
});

t('horario escrito dentro del nombre (sin columna HORARIO)', () => {
  const v = [['N', 'NOMBRE', 'M 3', 'J 5'],
    [1, 'PEREZ GIL, ANA      SOLO JUEVES', false, false],
    [2, 'ruiz luis solo martes ', false, false],
    [3, 'SANZ, EVA', false, false]];
  const L = detectLayout(v);
  const martes = readStudents(v, L, L.days[0]);
  assert.deepStrictEqual(martes.map(s => [s.first, s.last, s.scheduled]),
    [['Ana', 'Perez Gil', false], ['Ruiz Luis', '', true], ['Eva', 'Sanz', true]]);
});

t('sin cabecera NOMBRE da error claro', () => {
  assert.throws(() => detectLayout([['a', 'b']]), /NOMBRE/);
});

console.log('OK: ' + n + ' grupos de pruebas');
